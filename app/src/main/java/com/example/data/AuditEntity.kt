package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "audits")
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val category: String, // "Gastronomy (HACCP)", "Construction Safety", "GDPR / IT Security", "Real Estate Inspection", "General Operations"
    val inspectorName: String,
    val companyName: String,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "In Progress", // "In Progress", "Abgeschlossen", "Archived"
    val complianceScore: Int = UNASSESSED_SCORE, // -1 = not yet assessed, 0..100 = percentage
    val summaryNotes: String = "",
    val locationAddress: String = "",
    val executiveReport: String = "",
    val inspectorSignature: String = "",
    val managerSignature: String = "",
    val signedAt: Long = 0L,
    val reportHash: String = ""
) {
    fun isLocked(): Boolean = status == "Abgeschlossen"
    fun hasAssessedScore(): Boolean = complianceScore >= 0

    companion object {
        const val UNASSESSED_SCORE = -1
    }
}
