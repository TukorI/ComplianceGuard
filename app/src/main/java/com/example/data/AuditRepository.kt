package com.example.data

import kotlinx.coroutines.flow.Flow

class AuditRepository(private val auditDao: AuditDao) {
    val allAudits: Flow<List<AuditEntity>> = auditDao.getAllAudits()

    suspend fun getAllAuditsSync(): List<AuditEntity> = auditDao.getAllAuditsSync()

    suspend fun getAuditById(auditId: Long): AuditEntity? = auditDao.getAuditById(auditId)

    suspend fun insertAudit(audit: AuditEntity): Long = auditDao.insertAudit(audit)

    suspend fun updateAudit(audit: AuditEntity) = auditDao.updateAudit(audit)

    suspend fun updateComplianceScoreIfUnlocked(auditId: Long, complianceScore: Int): Int =
        auditDao.updateComplianceScoreIfUnlocked(auditId, complianceScore)

    suspend fun updateExecutiveReportIfUnlocked(auditId: Long, executiveReport: String): Boolean =
        auditDao.updateExecutiveReportIfUnlocked(auditId, executiveReport) == 1

    suspend fun lockAudit(
        auditId: Long,
        status: String,
        inspectorSignature: String,
        managerSignature: String,
        signedAt: Long,
        reportHash: String
    ): Boolean = auditDao.lockAudit(
        auditId,
        status,
        inspectorSignature,
        managerSignature,
        signedAt,
        reportHash
    ) == 1

    suspend fun deleteAudit(audit: AuditEntity) = auditDao.deleteAudit(audit)

    suspend fun deleteAuditWithItems(audit: AuditEntity) {
        auditDao.deleteItemsForAudit(audit.id)
        auditDao.deleteAudit(audit)
    }

    val allFailedItems: Flow<List<ChecklistItemEntity>> = auditDao.getAllFailedItems()

    fun getItemsForAudit(auditId: Long): Flow<List<ChecklistItemEntity>> = auditDao.getItemsForAudit(auditId)

    suspend fun getItemsForAuditSync(auditId: Long): List<ChecklistItemEntity> = auditDao.getItemsForAuditSync(auditId)

    suspend fun insertItem(item: ChecklistItemEntity): Long = auditDao.insertItem(item)

    suspend fun insertItems(items: List<ChecklistItemEntity>) = auditDao.insertItems(items)

    suspend fun updateItem(item: ChecklistItemEntity) = auditDao.updateItem(item)

    suspend fun updateItemIfUnlocked(item: ChecklistItemEntity): Boolean =
        auditDao.updateItemIfUnlocked(item.id, item.status, item.notes, item.photoUri, item.createdAt) == 1

    suspend fun updateItemDetailsIfUnlocked(
        itemId: Long,
        question: String,
        category: String,
        severity: String,
        deadlineDays: Int
    ): Boolean = auditDao.updateItemDetailsIfUnlocked(itemId, question, category, severity, deadlineDays) == 1

    suspend fun getAllReferencedPhotoUris(): Set<String> = auditDao.getAllReferencedPhotoUris().toSet()

    suspend fun deleteItem(item: ChecklistItemEntity) = auditDao.deleteItem(item)
}
