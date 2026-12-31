package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AuditDao {
    @Query("SELECT * FROM audits ORDER BY createdAt DESC")
    fun getAllAudits(): Flow<List<AuditEntity>>

    @Query("SELECT * FROM audits ORDER BY createdAt DESC")
    suspend fun getAllAuditsSync(): List<AuditEntity>

    @Query("SELECT * FROM audits WHERE id = :auditId")
    suspend fun getAuditById(auditId: Long): AuditEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAudit(audit: AuditEntity): Long

    @Update
    suspend fun updateAudit(audit: AuditEntity)

    @Query("UPDATE audits SET complianceScore = :complianceScore WHERE id = :auditId AND status != 'Abgeschlossen'")
    suspend fun updateComplianceScoreIfUnlocked(auditId: Long, complianceScore: Int): Int

    @Query("UPDATE audits SET executiveReport = :executiveReport WHERE id = :auditId AND status != 'Abgeschlossen'")
    suspend fun updateExecutiveReportIfUnlocked(auditId: Long, executiveReport: String): Int

    @Query("UPDATE audits SET status = :status, inspectorSignature = :inspectorSignature, managerSignature = :managerSignature, signedAt = :signedAt, reportHash = :reportHash WHERE id = :auditId AND status != 'Abgeschlossen'")
    suspend fun lockAudit(
        auditId: Long,
        status: String,
        inspectorSignature: String,
        managerSignature: String,
        signedAt: Long,
        reportHash: String
    ): Int

    @Delete
    suspend fun deleteAudit(audit: AuditEntity)

    @Query("SELECT * FROM checklist_items WHERE auditId = :auditId")
    fun getItemsForAudit(auditId: Long): Flow<List<ChecklistItemEntity>>

    @Query("SELECT * FROM checklist_items WHERE status = 'Failed'")
    fun getAllFailedItems(): Flow<List<ChecklistItemEntity>>

    @Query("DELETE FROM checklist_items WHERE auditId = :auditId")
    suspend fun deleteItemsForAudit(auditId: Long)

    @Query("SELECT * FROM checklist_items WHERE auditId = :auditId")
    suspend fun getItemsForAuditSync(auditId: Long): List<ChecklistItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: ChecklistItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ChecklistItemEntity>)

    @Update
    suspend fun updateItem(item: ChecklistItemEntity)

    @Query(
        "UPDATE checklist_items SET status = :status, notes = :notes, photoUri = :photoUri, createdAt = :createdAt " +
            "WHERE id = :itemId AND auditId IN (SELECT id FROM audits WHERE status != 'Abgeschlossen')"
    )
    suspend fun updateItemIfUnlocked(
        itemId: Long,
        status: String,
        notes: String,
        photoUri: String,
        createdAt: Long
    ): Int

    @Query(
        "UPDATE checklist_items SET question = :question, category = :category, severity = :severity, deadlineDays = :deadlineDays " +
            "WHERE id = :itemId AND auditId IN (SELECT id FROM audits WHERE status != 'Abgeschlossen')"
    )
    suspend fun updateItemDetailsIfUnlocked(
        itemId: Long,
        question: String,
        category: String,
        severity: String,
        deadlineDays: Int
    ): Int

    @Query("SELECT photoUri FROM checklist_items WHERE photoUri != ''")
    suspend fun getAllReferencedPhotoUris(): List<String>

    @Delete
    suspend fun deleteItem(item: ChecklistItemEntity)
}
