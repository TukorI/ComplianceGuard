package com.example.util

import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Erstellt eine sachliche, strukturierte Prüf-Zusammenfassung rein lokal aus den Audit-Daten
 * (ohne Cloud-Dienste oder externe APIs).
 */
object LocalReportBuilder {
    fun buildExecutiveSummary(
        audit: AuditEntity,
        items: List<ChecklistItemEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
        val metrics = PdfReportGenerator.buildSummaryMetrics(items)
        val failedItems = items.filter { it.status == "Failed" }
        val sortedFailed = failedItems.sortedWith(
            compareByDescending<ChecklistItemEntity> { severityRank(it.severity) }
                .thenBy { it.deadlineDays }
        )

        val assessment = when {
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
            appendLine("Kategorie: ${ComplianceLabels.categoryLabel(audit.category)}  •  Compliance-Score: ${audit.complianceScore} %")
            appendLine("Ergebnis: ${metrics.passed} bestanden, ${metrics.failed} Mängel, ${metrics.pending} offen, ${metrics.notApplicable} N/V (gesamt ${metrics.total}).")
            appendLine()
            appendLine("Gesamtbewertung:")
            appendLine(assessment)

            if (sortedFailed.isNotEmpty()) {
                appendLine()
                appendLine("Festgestellte Mängel (nach Priorität):")
                sortedFailed.forEachIndexed { idx, item ->
                    val sev = ComplianceLabels.severityLabel(item.severity)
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
