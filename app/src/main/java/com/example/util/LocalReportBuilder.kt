package com.example.util

import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates a structured local inspection summary from audit data
 * without cloud services or external APIs.
 */
object LocalReportBuilder {
    fun buildExecutiveSummary(
        audit: AuditEntity,
        items: List<ChecklistItemEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        val german = locale.language.equals("de", ignoreCase = true)
        val dateFormat = SimpleDateFormat(if (german) "dd.MM.yyyy" else "yyyy-MM-dd", locale)
        val metrics = PdfReportGenerator.buildSummaryMetrics(items)
        val failedItems = items.filter { it.status == "Failed" }
        val sortedFailed = failedItems.sortedWith(
            compareByDescending<ChecklistItemEntity> { severityRank(it.severity) }
                .thenBy { it.deadlineDays }
        )
        val scoreText = if (audit.hasAssessedScore()) "${audit.complianceScore} %" else "—"

        if (!german) {
            val assessment = when {
                metrics.passed == 0 && metrics.failed == 0 ->
                    "No checklist items have been evaluated yet (${metrics.pending} open)."
                metrics.failed == 0 && metrics.pending == 0 ->
                    "All evaluated checklist items passed. There are currently no open defects."
                metrics.highOrCriticalFailed > 0 ->
                    "${metrics.highOrCriticalFailed} high or critical defects were identified. Prompt remediation and follow-up verification are recommended."
                metrics.failed > 0 ->
                    "${metrics.failed} defects were documented and should be resolved within the assigned deadlines."
                else ->
                    "The inspection is still in progress (${metrics.pending} open items)."
            }

            return buildString {
                appendLine("Inspection Summary (${dateFormat.format(Date(nowMillis))})")
                appendLine("Company / Site: ${audit.companyName.ifBlank { "—" }}")
                appendLine("Category: ${ComplianceLabels.categoryLabel(audit.category, locale)}  •  Compliance Score: $scoreText")
                appendLine("Result: ${metrics.passed} passed, ${metrics.failed} defects, ${metrics.pending} open, ${metrics.notApplicable} N/A (total ${metrics.total}).")
                appendLine()
                appendLine("Overall Assessment:")
                appendLine(assessment)

                if (sortedFailed.isNotEmpty()) {
                    appendLine()
                    appendLine("Recorded Defects (by priority):")
                    sortedFailed.forEachIndexed { idx, item ->
                        val sev = ComplianceLabels.severityLabel(item.severity, locale)
                        val noteSuffix = if (item.notes.isNotBlank()) " — ${item.notes.trim()}" else ""
                        appendLine("${idx + 1}. [$sev, deadline ${item.deadlineDays} d.] ${item.question}$noteSuffix")
                    }
                }
            }.trim()
        }

        val assessment = when {
            metrics.passed == 0 && metrics.failed == 0 ->
                "Es wurden noch keine Prüfpunkte bewertet (${metrics.pending} offen)."
            metrics.failed == 0 && metrics.pending == 0 ->
                "Alle bewerteten Prüfpunkte wurden bestanden. Es bestehen aktuell keine offenen Mängel."
            metrics.highOrCriticalFailed > 0 ->
                "Es wurden ${metrics.highOrCriticalFailed} kritische bzw. hoch priorisierte Mängel festgestellt. Eine kurzfristige Behebung und Nachprüfung wird empfohlen."
            metrics.failed > 0 ->
                "Es wurden ${metrics.failed} Mängel dokumentiert, die innerhalb der festgelegten Fristen behoben werden sollten."
            else ->
                "Die Prüfung ist noch in Bearbeitung (${metrics.pending} offene Prüfpunkte)."
        }

        return buildString {
            appendLine("Prüfzusammenfassung (${dateFormat.format(Date(nowMillis))})")
            appendLine("Objekt / Unternehmen: ${audit.companyName.ifBlank { "—" }}")
            appendLine("Kategorie: ${ComplianceLabels.categoryLabel(audit.category, locale)}  •  Compliance-Score: $scoreText")
            appendLine("Ergebnis: ${metrics.passed} bestanden, ${metrics.failed} Mängel, ${metrics.pending} offen, ${metrics.notApplicable} N/V (gesamt ${metrics.total}).")
            appendLine()
            appendLine("Gesamtbewertung:")
            appendLine(assessment)

            if (sortedFailed.isNotEmpty()) {
                appendLine()
                appendLine("Festgestellte Mängel (nach Priorität):")
                sortedFailed.forEachIndexed { idx, item ->
                    val sev = ComplianceLabels.severityLabel(item.severity, locale)
                    val noteSuffix = if (item.notes.isNotBlank()) " — ${item.notes.trim()}" else ""
                    appendLine("${idx + 1}. [$sev, Frist ${item.deadlineDays} Tg.] ${item.question}$noteSuffix")
                }
            }
        }.trim()
    }

    private fun severityRank(severity: String): Int = when (severity) {
        "Critical" -> 4
        "High" -> 3
        "Medium" -> 2
        "Low" -> 1
        else -> 0
    }
}
