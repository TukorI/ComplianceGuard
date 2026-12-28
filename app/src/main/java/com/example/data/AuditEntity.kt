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
    val status: String = "In Progress", // "In Progress", "Completed", "Archived"
    val complianceScore: Int = 100, // percentage 0-100
    val summaryNotes: String = "",
    val locationAddress: String = "GPS-Standort: 52.5200° N, 13.4050° E (Verifiziert)",
    val inspectorSignature: String = "",
    val managerSignature: String = "",
    val signedAt: Long = 0L,
    val reportHash: String = ""
) {
    fun isLocked(): Boolean = status == "Abgeschlossen"
}
