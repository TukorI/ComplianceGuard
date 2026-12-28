package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiInspectorService
import com.example.data.AppDatabase
import com.example.data.AuditEntity
import com.example.data.AuditRepository
import com.example.data.ChecklistItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

sealed interface AiState {
    data object Idle : AiState
    data object Loading : AiState
    data class Success(val resultText: String) : AiState
    data class Error(val message: String) : AiState
}

class AuditViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: AuditRepository
    val allAudits: Flow<List<AuditEntity>>

    private val aiService = AiInspectorService()

    private val _aiState = MutableStateFlow<AiState>(AiState.Idle)
    val aiState: StateFlow<AiState> = _aiState.asStateFlow()

    private val _executiveReport = MutableStateFlow<String>("")
    val executiveReport: StateFlow<String> = _executiveReport.asStateFlow()

    private val _isDarkTheme = MutableStateFlow<Boolean>(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    init {
        val auditDao = AppDatabase.getDatabase(application).auditDao()
        repository = AuditRepository(auditDao)
        allAudits = repository.allAudits
    }

    fun toggleDarkTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    fun getItemsForAudit(auditId: Long): Flow<List<ChecklistItemEntity>> {
        return repository.getItemsForAudit(auditId)
    }

    suspend fun getAuditById(auditId: Long): AuditEntity? {
        return repository.getAuditById(auditId)
    }

    fun createAudit(
        title: String,
        category: String,
        inspectorName: String,
        companyName: String,
        onCreated: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val audit = AuditEntity(
                title = title,
                category = category,
                inspectorName = inspectorName,
                companyName = companyName,
                complianceScore = 100
            )
            val auditId = repository.insertAudit(audit)

            val defaultItems = getDefaultItemsForCategory(auditId, category)
            repository.insertItems(defaultItems)

            onCreated(auditId)
        }
    }

    fun lockAudit(
        auditId: Long,
        inspectorSignature: String,
        managerSignature: String,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val audit = repository.getAuditById(auditId)
            if (audit == null || audit.status == "Abgeschlossen") {
                onComplete(false)
                return@launch
            }
            if (inspectorSignature.isBlank() || managerSignature.isBlank()) {
                onComplete(false)
                return@launch
            }

            val items = repository.getItemsForAuditSync(auditId)
            val canonicalContent = buildString {
                append(audit.id).append('|')
                append(audit.title).append('|')
                append(audit.category).append('|')
                append(audit.inspectorName).append('|')
                append(audit.companyName).append('|')
                append(audit.createdAt).append('|')
                append(audit.complianceScore).append('|')
                append(audit.summaryNotes).append('|')
                append(audit.locationAddress).append('|')
                append(_executiveReport.value).append('|')
                append(inspectorSignature).append('|')
                append(managerSignature).append('|')
                items.forEach { item ->
                    append(item.id).append(':')
                        .append(item.question).append(':')
                        .append(item.category).append(':')
                        .append(item.status).append(':')
                        .append(item.notes).append(':')
                        .append(item.severity).append(':')
                        .append(item.deadlineDays).append(':')
                        .append(item.photoUri).append(';')
                }
            }
            val reportHash = MessageDigest.getInstance("SHA-256")
                .digest(canonicalContent.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val signedAt = System.currentTimeMillis()
            val locked = repository.lockAudit(
                auditId,
                "Abgeschlossen",
                inspectorSignature,
                managerSignature,
                signedAt,
                reportHash
            )
            onComplete(locked)
        }
    }

    fun duplicateAsFollowUp(auditId: Long, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val parentAudit = repository.getAuditById(auditId) ?: return@launch
            val parentItems = repository.getItemsForAuditSync(auditId)

            val newAudit = AuditEntity(
                title = "Folgeprüfung: ${parentAudit.title}",
                category = parentAudit.category,
                inspectorName = parentAudit.inspectorName,
                companyName = parentAudit.companyName,
                complianceScore = 100,
                status = "In Progress",
                locationAddress = parentAudit.locationAddress
            )
            val newAuditId = repository.insertAudit(newAudit)

            val failedItems = parentItems.filter { it.status == "Failed" }
            val itemsToInsert = if (failedItems.isNotEmpty()) {
                failedItems.map {
                    ChecklistItemEntity(
                        auditId = newAuditId,
                        question = "[Nachprüfung] ${it.question}",
                        category = it.category,
                        severity = it.severity,
                        status = "Pending",
                        notes = if (it.notes.isNotBlank()) "Vorheriger Befund: ${it.notes}" else "",
                        deadlineDays = it.deadlineDays,
                        photoUri = it.photoUri
                    )
                }
            } else {
                parentItems.map {
                    ChecklistItemEntity(
                        auditId = newAuditId,
                        question = it.question,
                        category = it.category,
                        severity = it.severity,
                        status = "Pending",
                        notes = "",
                        deadlineDays = it.deadlineDays
                    )
                }
            }

            repository.insertItems(itemsToInsert)
            recalculateScore(newAuditId)
            onCreated(newAuditId)
        }
    }

    suspend fun exportFullBackup(): String {
        val audits = repository.getAllAuditsSync()
        val root = JSONObject()
        root.put("exportDate", System.currentTimeMillis())
        root.put("version", "1.0")

        val auditsArray = JSONArray()
        for (audit in audits) {
            val auditObj = JSONObject()
            auditObj.put("title", audit.title)
            auditObj.put("category", audit.category)
            auditObj.put("inspectorName", audit.inspectorName)
            auditObj.put("companyName", audit.companyName)
            auditObj.put("createdAt", audit.createdAt)
            auditObj.put("status", audit.status)
            auditObj.put("complianceScore", audit.complianceScore)
            auditObj.put("summaryNotes", audit.summaryNotes)
            auditObj.put("locationAddress", audit.locationAddress)
            auditObj.put("inspectorSignature", audit.inspectorSignature)
            auditObj.put("managerSignature", audit.managerSignature)
            auditObj.put("signedAt", audit.signedAt)
            auditObj.put("reportHash", audit.reportHash)

            val items = repository.getItemsForAuditSync(audit.id)
            val itemsArray = JSONArray()
            for (item in items) {
                val itemObj = JSONObject()
                itemObj.put("question", item.question)
                itemObj.put("category", item.category)
                itemObj.put("status", item.status)
                itemObj.put("notes", item.notes)
                itemObj.put("severity", item.severity)
                itemObj.put("aiRecommendation", item.aiRecommendation)
                itemObj.put("deadlineDays", item.deadlineDays)
                itemObj.put("photoUri", item.photoUri)
                itemsArray.put(itemObj)
            }
            auditObj.put("items", itemsArray)
            auditsArray.put(auditObj)
        }
        root.put("audits", auditsArray)
        return root.toString(2)
    }

    fun restoreFullBackup(jsonString: String, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val root = JSONObject(jsonString)
                val auditsArray = root.getJSONArray("audits")
                for (i in 0 until auditsArray.length()) {
                    val aObj = auditsArray.getJSONObject(i)
                    val audit = AuditEntity(
                        title = aObj.optString("title", "Importiertes Audit"),
                        category = aObj.optString("category", "General Operations"),
                        inspectorName = aObj.optString("inspectorName", "Auditor"),
                        companyName = aObj.optString("companyName", "Unternehmen"),
                        createdAt = aObj.optLong("createdAt", System.currentTimeMillis()),
                        status = aObj.optString("status", "In Progress"),
                        complianceScore = aObj.optInt("complianceScore", 100),
                        summaryNotes = aObj.optString("summaryNotes", ""),
                        locationAddress = aObj.optString("locationAddress", ""),
                        inspectorSignature = aObj.optString("inspectorSignature", ""),
                        managerSignature = aObj.optString("managerSignature", ""),
                        signedAt = aObj.optLong("signedAt", 0L),
                        reportHash = aObj.optString("reportHash", "")
                    )
                    val newAuditId = repository.insertAudit(audit)

                    if (aObj.has("items")) {
                        val itemsArray = aObj.getJSONArray("items")
                        val itemsList = mutableListOf<ChecklistItemEntity>()
                        for (j in 0 until itemsArray.length()) {
                            val iObj = itemsArray.getJSONObject(j)
                            itemsList.add(
                                ChecklistItemEntity(
                                    auditId = newAuditId,
                                    question = iObj.optString("question", ""),
                                    category = iObj.optString("category", "Allgemein"),
                                    status = iObj.optString("status", "Pending"),
                                    notes = iObj.optString("notes", ""),
                                    severity = iObj.optString("severity", "Low"),
                                    aiRecommendation = iObj.optString("aiRecommendation", ""),
                                    deadlineDays = iObj.optInt("deadlineDays", 14),
                                    photoUri = iObj.optString("photoUri", "")
                                )
                            )
                        }
                        repository.insertItems(itemsList)
                        recalculateScore(newAuditId)
                    }
                }
                onComplete(true)
            } catch (e: Exception) {
                onComplete(false)
            }
        }
    }

    private fun getDefaultItemsForCategory(auditId: Long, category: String): List<ChecklistItemEntity> {
        return when (category) {
            "Gastronomy (HACCP)" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Kühlkettentemperaturen im korrekten Bereich (≤ 4°C)", category = "HACCP", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Hygiene und Händewaschstationen voll funktionsfähig", category = "Hygiene", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Rückverfolgbarkeit von Lebensmitteln und Kennzeichnung", category = "Dokumentation", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Schädlingsprävention und Kontrollnachweise aktuell", category = "Sicherheit", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Oberflächen und Arbeitsgeräte sauber und desinfiziert", category = "Hygiene", severity = "High")
            )
            "Construction Safety" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Persönliche Schutzausrüstung (PSA) wird getragen", category = "Arbeitsschutz", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Gerüste und Absturzsicherungen ordnungsgemäß abgenommen", category = "Baustelle", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Elektrische Leitungen und Verteiler fehlerfrei und geschützt", category = "Elektrik", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Fluchtwege und Notausgänge auf der Baustelle frei", category = "Brandschutz", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Gefahrstoffe vorschriftsmäßig gelagert und gekennzeichnet", category = "Gefahrgut", severity = "High")
            )
            "GDPR / IT Security" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Physischer Serverraum ist gegen unbefugten Zutritt gesichert", category = "Physische Sicherheit", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Clean-Desk-Policy wird von allen Mitarbeitern eingehalten", category = "Datenschutz", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Aktuelles Verzeichnis von Verarbeitungstätigkeiten (Art. 30 DSGVO)", category = "Dokumentation", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Zugriffsrechte und Berechtigungen nach Least-Privilege", category = "IT-Sicherheit", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Notfall- und Backup-Wiederherstellungstests protokolliert", category = "Business Continuity", severity = "Critical")
            )
            else -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Allgemeine Betriebssicherheit und Brandschutz geprüft", category = "Sicherheit", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Dokumentation und Zertifikate auf aktuellem Stand", category = "Dokumentation", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Arbeitsplätze ergonomisch und unfallfrei eingerichtet", category = "Arbeitsschutz", severity = "Low")
            )
        }
    }

    fun updateItemStatus(item: ChecklistItemEntity, newStatus: String, newNotes: String) {
        viewModelScope.launch {
            val audit = repository.getAuditById(item.auditId)
            if (audit?.status == "Abgeschlossen") return@launch
            repository.updateItemIfUnlocked(item.copy(status = newStatus, notes = newNotes))
            recalculateScore(item.auditId)
        }
    }

    fun addItem(auditId: Long, question: String, category: String, severity: String) {
        viewModelScope.launch {
            if (repository.getAuditById(auditId)?.status == "Abgeschlossen") return@launch
            repository.insertItem(
                ChecklistItemEntity(
                    auditId = auditId,
                    question = question,
                    category = category,
                    severity = severity,
                    status = "Pending"
                )
            )
            recalculateScore(auditId)
        }
    }

    fun deleteItem(item: ChecklistItemEntity) {
        viewModelScope.launch {
            val auditId = item.auditId
            if (repository.getAuditById(auditId)?.status == "Abgeschlossen") return@launch
            repository.deleteItem(item)
            recalculateScore(auditId)
        }
    }

    private suspend fun recalculateScore(auditId: Long) {
        val items = repository.getItemsForAuditSync(auditId)
        if (items.isEmpty()) return
        val scoredItems = items.filter { it.status != "N/A" && it.status != "Pending" }
        if (scoredItems.isEmpty()) return
        val passedCount = scoredItems.count { it.status == "Passed" }
        val score = (passedCount * 100) / scoredItems.size
        val audit = repository.getAuditById(auditId)
        if (audit != null && audit.status != "Abgeschlossen") {
            repository.updateComplianceScoreIfUnlocked(auditId, score)
        }
    }

    fun runAiVisionInspection(bitmap: Bitmap, prompt: String, auditId: Long) {
        viewModelScope.launch {
            if (repository.getAuditById(auditId)?.status == "Abgeschlossen") {
                _aiState.value = AiState.Error("Abgeschlossene Audits können nicht verändert werden.")
                return@launch
            }
            _aiState.value = AiState.Loading
            try {
                val analysis = aiService.inspectImage(bitmap, prompt)
                _aiState.value = AiState.Success(analysis)

                repository.insertItem(
                    ChecklistItemEntity(
                        auditId = auditId,
                        question = "KI-Sichtprüfung: ${prompt.take(40)}...",
                        category = "KI-Inspektion",
                        status = "Failed",
                        notes = analysis,
                        severity = "High",
                        aiRecommendation = analysis
                    )
                )
                recalculateScore(auditId)
            } catch (e: Exception) {
                _aiState.value = AiState.Error(e.localizedMessage ?: "KI-Analyse fehlgeschlagen.")
            }
        }
    }

    fun generateReport(auditId: Long) {
        viewModelScope.launch {
            _aiState.value = AiState.Loading
            try {
                val audit = repository.getAuditById(auditId)
                val items = repository.getItemsForAuditSync(auditId)
                val summary = items.joinToString("\n") { "- [${it.status}] ${it.question} (Schwere: ${it.severity}): ${it.notes}" }
                val report = aiService.generateAuditSummary(
                    auditTitle = audit?.title ?: "Audit",
                    category = audit?.category ?: "Allgemein",
                    checklistSummary = summary
                )
                _executiveReport.value = report
                _aiState.value = AiState.Success("Bericht erfolgreich generiert.")
            } catch (e: Exception) {
                _aiState.value = AiState.Error(e.localizedMessage ?: "Berichterstellung fehlgeschlagen.")
            }
        }
    }

    fun resetAiState() {
        _aiState.value = AiState.Idle
    }
}
