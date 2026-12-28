package com.example.data

import kotlinx.coroutines.flow.Flow

class AuditRepository(private val auditDao: AuditDao) {
    val allAudits: Flow<List<AuditEntity>> = auditDao.getAllAudits()

    suspend fun getAllAuditsSync(): List<AuditEntity> = auditDao.getAllAuditsSync()

    suspend fun getAuditById(auditId: Long): AuditEntity? = auditDao.getAuditById(auditId)

    suspend fun insertAudit(audit: AuditEntity): Long = auditDao.insertAudit(audit)

    suspend fun updateAudit(audit: AuditEntity) = auditDao.updateAudit(audit)

    suspend fun deleteAudit(audit: AuditEntity) = auditDao.deleteAudit(audit)

    fun getItemsForAudit(auditId: Long): Flow<List<ChecklistItemEntity>> = auditDao.getItemsForAudit(auditId)

    suspend fun getItemsForAuditSync(auditId: Long): List<ChecklistItemEntity> = auditDao.getItemsForAuditSync(auditId)

    suspend fun insertItem(item: ChecklistItemEntity): Long = auditDao.insertItem(item)

    suspend fun insertItems(items: List<ChecklistItemEntity>) = auditDao.insertItems(items)

    suspend fun updateItem(item: ChecklistItemEntity) = auditDao.updateItem(item)

    suspend fun deleteItem(item: ChecklistItemEntity) = auditDao.deleteItem(item)
}
