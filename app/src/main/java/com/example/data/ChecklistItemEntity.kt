package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "checklist_items")
data class ChecklistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val auditId: Long,
    val question: String,
    val category: String,
    val status: String = "Pending", // "Passed", "Failed", "N/A", "Pending"
    val notes: String = "",
    val severity: String = "Low", // "Low", "Medium", "Critical"
    val aiRecommendation: String = "",
    val deadlineDays: Int = 14, // Mängel-Behebungsfrist in Tagen
    val photoUri: String = "" // Beweisfoto pro Checklistenpunkt
)
