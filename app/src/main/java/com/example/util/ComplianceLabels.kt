package com.example.util

object ComplianceLabels {
    val supportedCategories = listOf(
        "Gastronomy (HACCP)",
        "Construction Safety",
        "GDPR / IT Security",
        "Real Estate Inspection",
        "General Operations"
    )

    fun categoryLabel(raw: String): String = when (raw) {
        "Alle" -> "Alle"
        "Gastronomy (HACCP)" -> "Gastronomie (HACCP)"
        "Construction Safety" -> "Baustellensicherheit"
        "GDPR / IT Security" -> "DSGVO / IT-Sicherheit"
        "Real Estate Inspection" -> "Immobilienprüfung"
        "General Operations" -> "Allgemeiner Betrieb"
        "KI-Inspektion" -> "KI-Inspektion"
        else -> raw
    }

    fun auditStatusLabel(raw: String): String = when (raw) {
        "In Progress" -> "In Bearbeitung"
        "Completed", "Abgeschlossen" -> "Abgeschlossen"
        "Archived" -> "Archiviert"
        else -> raw
    }

    fun itemStatusLabel(raw: String): String = when (raw) {
        "Passed" -> "Bestanden"
        "Failed" -> "Mangel"
        "N/A" -> "N/V"
        "Pending" -> "Offen"
        else -> raw
    }

    fun severityLabel(raw: String): String = when (raw) {
        "Critical" -> "Kritisch"
        "High" -> "Hoch"
        "Medium" -> "Mittel"
        "Low" -> "Niedrig"
        else -> raw
    }

    fun escapeHtml(value: String): String = buildString(value.length) {
        value.forEach { ch ->
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
