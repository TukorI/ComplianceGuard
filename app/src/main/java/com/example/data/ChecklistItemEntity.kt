package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "checklist_items",
    foreignKeys = [
        ForeignKey(
            entity = AuditEntity::class,
            parentColumns = ["id"],
            childColumns = ["auditId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["auditId"])]
)
data class ChecklistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val auditId: Long,
    val question: String,
    val category: String,
    val status: String = "Pending", // "Passed", "Failed", "N/A", "Pending"
    val notes: String = "",
    val severity: String = "Low", // "Low", "Medium", "High", "Critical"
    val deadlineDays: Int = 14, // Remediation deadline in days
    val photoUri: String = "", // Local evidence photo per item
    val createdAt: Long = 0L // 0L falls back to parent audit.createdAt for legacy items
)
