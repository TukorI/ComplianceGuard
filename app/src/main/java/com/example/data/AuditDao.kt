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

    @Delete
    suspend fun deleteAudit(audit: AuditEntity)

    @Query("SELECT * FROM checklist_items WHERE auditId = :auditId")
    fun getItemsForAudit(auditId: Long): Flow<List<ChecklistItemEntity>>

    @Query("SELECT * FROM checklist_items WHERE auditId = :auditId")
    suspend fun getItemsForAuditSync(auditId: Long): List<ChecklistItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: ChecklistItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ChecklistItemEntity>)

    @Update
    suspend fun updateItem(item: ChecklistItemEntity)

    @Delete
    suspend fun deleteItem(item: ChecklistItemEntity)
}
