package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TemplateItem(
    val question: String,
    val category: String,
    val severity: String = "Medium",
    val deadlineDays: Int = 14
)

data class CustomChecklistTemplate(
    val id: String,
    val name: String,
    val category: String,
    val items: List<TemplateItem>,
    val createdAt: Long = System.currentTimeMillis()
)

class ChecklistTemplateStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadTemplates(): List<CustomChecklistTemplate> {
        val raw = prefs.getString(KEY_TEMPLATES, "").orEmpty()
        return parseTemplatesJson(raw)
    }

    fun saveTemplate(
        name: String,
        category: String,
        items: List<ChecklistItemEntity>
    ): CustomChecklistTemplate? {
        val cleanName = name.trim().take(60)
        if (cleanName.isBlank() || items.isEmpty()) return null
        val newTemplate = CustomChecklistTemplate(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            category = category,
            items = items.map {
                TemplateItem(
                    question = it.question,
                    category = it.category,
                    severity = it.severity,
                    deadlineDays = it.deadlineDays
                )
            }
        )
        val updated = listOf(newTemplate) + loadTemplates()
        persist(updated)
        return newTemplate
    }

    fun deleteTemplate(templateId: String): List<CustomChecklistTemplate> {
        val updated = loadTemplates().filterNot { it.id == templateId }
        persist(updated)
        return updated
    }

    fun exportTemplatesJson(): String {
        val templates = loadTemplates()
        val root = JSONObject()
            .put("format", "complianceguard-templates")
            .put("version", 1)
            .put("templates", JSONArray(encodeTemplatesJson(templates)))
        return root.toString(2)
    }

    fun importTemplatesJson(rawJson: String): Int {
        if (rawJson.isBlank()) return 0
        val parsed = try {
            val trimmed = rawJson.trim()
            val arrayJson = if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optJSONArray("templates")?.toString().orEmpty()
            } else {
                trimmed
            }
            parseTemplatesJson(arrayJson)
        } catch (_: Exception) {
            emptyList()
        }
        if (parsed.isEmpty()) return 0

        val existing = loadTemplates()
        val existingIds = existing.map { it.id }.toMutableSet()
        val existingSignatures = existing.map { templateSignature(it) }.toMutableSet()
        val mergedNew = buildList {
            parsed.forEach { template ->
                val sig = templateSignature(template)
                if (sig in existingSignatures) {
                    return@forEach
                }
                val uniqueTemplate = if (template.id in existingIds) {
                    template.copy(id = UUID.randomUUID().toString())
                } else {
                    template
                }
                existingIds.add(uniqueTemplate.id)
                existingSignatures.add(sig)
                add(uniqueTemplate)
            }
        }
        if (mergedNew.isNotEmpty()) {
            persist(mergedNew + existing)
        }
        return mergedNew.size
    }

    private fun templateSignature(template: CustomChecklistTemplate): String = buildString {
        append(template.name.trim().lowercase())
        append('|')
        append(template.category.trim().lowercase())
        append('|')
        template.items.forEach { item ->
            append(item.question.trim().lowercase()).append(';')
        }
    }

    private fun persist(templates: List<CustomChecklistTemplate>) {
        prefs.edit().putString(KEY_TEMPLATES, encodeTemplatesJson(templates)).apply()
    }

    companion object {
        private const val PREFS_NAME = "compliance_guard_templates"
        private const val KEY_TEMPLATES = "custom_templates_json"

        internal fun encodeTemplatesJson(templates: List<CustomChecklistTemplate>): String {
            val array = JSONArray()
            templates.forEach { template ->
                val itemsArray = JSONArray()
                template.items.forEach { item ->
                    itemsArray.put(
                        JSONObject()
                            .put("question", item.question)
                            .put("category", item.category)
                            .put("severity", item.severity)
                            .put("deadlineDays", item.deadlineDays)
                    )
                }
                array.put(
                    JSONObject()
                        .put("id", template.id)
                        .put("name", template.name)
                        .put("category", template.category)
                        .put("createdAt", template.createdAt)
                        .put("items", itemsArray)
                )
            }
            return array.toString()
        }

        internal fun parseTemplatesJson(raw: String): List<CustomChecklistTemplate> {
            if (raw.isBlank()) return emptyList()
            return try {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val itemsArray = obj.optJSONArray("items") ?: JSONArray()
                        val items = buildList {
                            for (j in 0 until itemsArray.length()) {
                                val itemObj = itemsArray.optJSONObject(j) ?: continue
                                val q = itemObj.optString("question", "").trim()
                                if (q.isNotBlank()) {
                                    add(
                                        TemplateItem(
                                            question = q,
                                            category = itemObj.optString("category", "Allgemein"),
                                            severity = itemObj.optString("severity", "Medium"),
                                            deadlineDays = itemObj.optInt("deadlineDays", 14)
                                        )
                                    )
                                }
                            }
                        }
                        val id = obj.optString("id", "").trim()
                        val name = obj.optString("name", "").trim()
                        if (id.isNotBlank() && name.isNotBlank() && items.isNotEmpty()) {
                            add(
                                CustomChecklistTemplate(
                                    id = id,
                                    name = name,
                                    category = obj.optString("category", "General Operations"),
                                    items = items,
                                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
