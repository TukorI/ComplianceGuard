package com.example.util

import java.util.Locale

object ComplianceLabels {
    val supportedCategories = listOf(
        "Gastronomy (HACCP)",
        "Construction Safety",
        "GDPR / IT Security",
        "Real Estate Inspection",
        "General Operations"
    )

    private fun isGerman(locale: Locale = Locale.getDefault()): Boolean =
        locale.language.equals("de", ignoreCase = true)

    fun categoryLabel(raw: String, locale: Locale = Locale.getDefault()): String {
        if (isGerman(locale)) {
            return when (raw) {
                "Alle", "All" -> "Alle"
                "Gastronomy (HACCP)" -> "Gastronomie (HACCP)"
                "Construction Safety" -> "Baustellensicherheit"
                "GDPR / IT Security" -> "DSGVO / IT-Sicherheit"
                "Real Estate Inspection" -> "Immobilienprüfung"
                "General Operations" -> "Allgemeiner Betrieb"
                "Photo Finding", "Foto-Befund" -> "Foto-Befund"
                "General", "Allgemein" -> "Allgemein"
                else -> raw
            }
        }
        return when (raw) {
            "Alle", "All" -> "All"
            "Gastronomy (HACCP)" -> "Gastronomy (HACCP)"
            "Construction Safety" -> "Construction Safety"
            "GDPR / IT Security" -> "GDPR / IT Security"
            "Real Estate Inspection" -> "Real Estate Inspection"
            "General Operations" -> "General Operations"
            "Photo Finding", "Foto-Befund" -> "Photo Finding"
            "General", "Allgemein" -> "General"
            else -> raw
        }
    }

    fun auditStatusLabel(raw: String, locale: Locale = Locale.getDefault()): String {
        if (isGerman(locale)) {
            return when (raw) {
                "In Progress" -> "In Bearbeitung"
                "Completed", "Abgeschlossen" -> "Abgeschlossen"
                "Archived" -> "Archiviert"
                else -> raw
            }
        }
        return when (raw) {
            "In Progress" -> "In Progress"
            "Completed", "Abgeschlossen" -> "Completed"
            "Archived" -> "Archived"
            else -> raw
        }
    }

    fun itemStatusLabel(raw: String, locale: Locale = Locale.getDefault()): String {
        if (isGerman(locale)) {
            return when (raw) {
                "Passed" -> "Bestanden"
                "Failed" -> "Mangel"
                "N/A" -> "N/V"
                "Pending" -> "Offen"
                else -> raw
            }
        }
        return when (raw) {
            "Passed" -> "Passed"
            "Failed" -> "Defect"
            "N/A" -> "N/A"
            "Pending" -> "Open"
            else -> raw
        }
    }

    fun severityLabel(raw: String, locale: Locale = Locale.getDefault()): String {
        if (isGerman(locale)) {
            return when (raw) {
                "Critical" -> "Kritisch"
                "High" -> "Hoch"
                "Medium" -> "Mittel"
                "Low" -> "Niedrig"
                else -> raw
            }
        }
        return when (raw) {
            "Critical" -> "Critical"
            "High" -> "High"
            "Medium" -> "Medium"
            "Low" -> "Low"
            else -> raw
        }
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
