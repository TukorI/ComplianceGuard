package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AuditEntity
import com.example.data.AuditRepository
import com.example.data.BrandingConfig
import com.example.data.BrandingPreferences
import com.example.data.ChecklistItemEntity
import com.example.data.ChecklistTemplateStore
import com.example.data.CustomChecklistTemplate
import com.example.monetization.EntitlementProvider
import com.example.monetization.OpenPreviewEntitlementProvider
import com.example.util.AppLockHelper
import com.example.util.ComplianceLabels
import com.example.util.DeadlineReminderHelper
import com.example.util.EvidencePhotoStorage
import com.example.util.LocalReportBuilder
import com.example.util.ZipBackupManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class AuditViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: AuditRepository
    private val brandingPreferences = BrandingPreferences(application)
    private val templateStore = ChecklistTemplateStore(application)
    val entitlementProvider: EntitlementProvider = OpenPreviewEntitlementProvider()
    val allAudits: Flow<List<AuditEntity>>
    val allFailedItems: Flow<List<ChecklistItemEntity>>

    private val uiPrefs = application.getSharedPreferences("compliance_guard_ui", Context.MODE_PRIVATE)
    private val _isDarkTheme = MutableStateFlow(uiPrefs.getBoolean("dark_theme", false))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _brandingConfig = MutableStateFlow(brandingPreferences.loadConfig())
    val brandingConfig: StateFlow<BrandingConfig> = _brandingConfig.asStateFlow()

    private val _customTemplates = MutableStateFlow(templateStore.loadTemplates())
    val customTemplates: StateFlow<List<CustomChecklistTemplate>> = _customTemplates.asStateFlow()

    private val _biometricLockEnabled = MutableStateFlow(AppLockHelper.isBiometricLockEnabled(application))
    val biometricLockEnabled: StateFlow<Boolean> = _biometricLockEnabled.asStateFlow()

    private val _isSessionUnlocked = MutableStateFlow(!_biometricLockEnabled.value)
    val isSessionUnlocked: StateFlow<Boolean> = _isSessionUnlocked.asStateFlow()

    private val _deadlineRemindersEnabled = MutableStateFlow(DeadlineReminderHelper.isEnabled(application))
    val deadlineRemindersEnabled: StateFlow<Boolean> = _deadlineRemindersEnabled.asStateFlow()

    init {
        val auditDao = AppDatabase.getDatabase(application).auditDao()
        repository = AuditRepository(auditDao)
        allAudits = repository.allAudits
        allFailedItems = repository.allFailedItems
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        AppLockHelper.setBiometricLockEnabled(getApplication(), enabled)
        _biometricLockEnabled.value = enabled
        if (!enabled) {
            _isSessionUnlocked.value = true
        }
    }

    fun setDeadlineRemindersEnabled(enabled: Boolean) {
        DeadlineReminderHelper.setEnabled(getApplication(), enabled)
        _deadlineRemindersEnabled.value = enabled
    }

    fun unlockSession() {
        _isSessionUnlocked.value = true
    }

    fun lockSession() {
        if (_biometricLockEnabled.value) {
            _isSessionUnlocked.value = false
        }
    }

    fun toggleDarkTheme() {
        val next = !_isDarkTheme.value
        _isDarkTheme.value = next
        uiPrefs.edit().putBoolean("dark_theme", next).apply()
    }

    fun saveBrandingText(companyDisplayName: String, reportFooterText: String) {
        _brandingConfig.value = brandingPreferences.saveTextConfig(companyDisplayName, reportFooterText)
    }

    fun saveBrandingLogo(uri: Uri, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                brandingPreferences.saveLogoFromUri(uri)
            }
            if (updated != null) {
                _brandingConfig.value = updated
                onComplete(true)
            } else {
                onComplete(false)
            }
        }
    }

    fun clearBrandingLogo() {
        _brandingConfig.value = brandingPreferences.clearLogo()
    }

    fun saveCustomTemplate(name: String, category: String, items: List<ChecklistItemEntity>) {
        if (templateStore.saveTemplate(name, category, items) != null) {
            _customTemplates.value = templateStore.loadTemplates()
        }
    }

    fun deleteCustomTemplate(templateId: String) {
        _customTemplates.value = templateStore.deleteTemplate(templateId)
    }

    fun exportTemplatesToUri(targetUri: Uri, onComplete: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val count = _customTemplates.value.size
                    val json = templateStore.exportTemplatesJson()
                    val out = getApplication<Application>().contentResolver.openOutputStream(targetUri)
                        ?: throw IllegalStateException("Datei konnte nicht geschrieben werden.")
                    out.use { it.write(json.toByteArray(StandardCharsets.UTF_8)) }
                    count
                }
            }
            onComplete(result)
        }
    }

    fun importTemplatesFromUri(sourceUri: Uri, onComplete: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = getApplication<Application>().contentResolver.openInputStream(sourceUri)
                        ?.bufferedReader(StandardCharsets.UTF_8)
                        ?.use { it.readText() }
                        ?: throw IllegalStateException("Datei konnte nicht gelesen werden.")
                    val imported = templateStore.importTemplatesJson(raw)
                    if (imported <= 0) {
                        throw IllegalStateException("Keine gültigen Vorlagen in der Datei gefunden.")
                    }
                    imported
                }
            }
            if (result.isSuccess) {
                _customTemplates.value = templateStore.loadTemplates()
            }
            onComplete(result)
        }
    }

    fun deleteAudit(audit: AuditEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.deleteAuditWithItems(audit)
                val referenced = repository.getAllReferencedPhotoUris()
                EvidencePhotoStorage.cleanupUnreferencedPhotos(getApplication(), referenced)
            }
        }
    }

    fun exportZipBackup(targetUri: Uri, password: String = "", onComplete: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = exportFullBackup()
                    ZipBackupManager.writeZipBackup(
                        context = getApplication(),
                        targetUri = targetUri,
                        backupJson = json,
                        branding = _brandingConfig.value,
                        password = password
                    )
                }
            }
            onComplete(result)
        }
    }

    fun importZipBackup(sourceUri: Uri, password: String = "", onComplete: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val imported = ZipBackupManager.readZipBackup(getApplication(), sourceUri, password)
                    val inserted = restoreFullBackupSync(imported.backupJson)
                    if (!inserted) {
                        throw IllegalStateException("Auditdaten im Backup konnten nicht importiert werden.")
                    }
                    _brandingConfig.value = brandingPreferences.restoreFromBackup(
                        companyName = imported.restoredCompanyName,
                        footerText = imported.restoredFooterText,
                        logoPath = imported.restoredLogoPath
                    )
                    imported.restoredPhotosCount
                }
            }
            onComplete(result)
        }
    }

    fun getItemsForAudit(auditId: Long): Flow<List<ChecklistItemEntity>> {
        return repository.getItemsForAudit(auditId)
    }

    suspend fun getAuditById(auditId: Long): AuditEntity? {
        return repository.getAuditById(auditId)
    }

    fun createAudit(
        title: String,
        category: String,
        inspectorName: String,
        companyName: String,
        locationAddress: String = "",
        templateId: String? = null,
        onCreated: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val audit = AuditEntity(
                title = title.trim(),
                category = category,
                inspectorName = inspectorName.trim(),
                companyName = companyName.trim(),
                locationAddress = locationAddress.trim(),
                complianceScore = 100
            )
            val auditId = repository.insertAudit(audit)

            val customTemplate = templateId?.let { id ->
                _customTemplates.value.firstOrNull { it.id == id }
            }
            val defaultItems = if (customTemplate != null) {
                customTemplate.items.map {
                    ChecklistItemEntity(
                        auditId = auditId,
                        question = it.question,
                        category = it.category,
                        severity = it.severity,
                        deadlineDays = it.deadlineDays,
                        status = "Pending"
                    )
                }
            } else {
                getDefaultItemsForCategory(auditId, category)
            }
            repository.insertItems(defaultItems)

            onCreated(auditId)
        }
    }

    fun lockAudit(
        auditId: Long,
        inspectorSignature: String,
        managerSignature: String,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val audit = repository.getAuditById(auditId)
            if (audit == null || audit.isLocked()) {
                onComplete(false)
                return@launch
            }
            if (inspectorSignature.isBlank() || managerSignature.isBlank()) {
                onComplete(false)
                return@launch
            }

            val items = repository.getItemsForAuditSync(auditId)
            val canonicalContent = buildCanonicalAuditContent(
                audit = audit,
                items = items,
                inspectorSignature = inspectorSignature,
                managerSignature = managerSignature
            )
            val reportHash = MessageDigest.getInstance("SHA-256")
                .digest(canonicalContent.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val signedAt = System.currentTimeMillis()
            val locked = repository.lockAudit(
                auditId,
                "Abgeschlossen",
                inspectorSignature,
                managerSignature,
                signedAt,
                reportHash
            )
            onComplete(locked)
        }
    }

    fun duplicateAsFollowUp(auditId: Long, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val parentAudit = repository.getAuditById(auditId) ?: return@launch
            val parentItems = repository.getItemsForAuditSync(auditId)

            val newAudit = AuditEntity(
                title = "Folgeprüfung: ${parentAudit.title}",
                category = parentAudit.category,
                inspectorName = parentAudit.inspectorName,
                companyName = parentAudit.companyName,
                complianceScore = 100,
                status = "In Progress",
                locationAddress = parentAudit.locationAddress
            )
            val newAuditId = repository.insertAudit(newAudit)

            val failedItems = parentItems.filter { it.status == "Failed" }
            val itemsToInsert = if (failedItems.isNotEmpty()) {
                failedItems.map {
                    ChecklistItemEntity(
                        auditId = newAuditId,
                        question = "[Nachprüfung] ${it.question}",
                        category = it.category,
                        severity = it.severity,
                        status = "Pending",
                        notes = if (it.notes.isNotBlank()) "Vorheriger Befund: ${it.notes}" else "",
                        deadlineDays = it.deadlineDays,
                        photoUri = it.photoUri
                    )
                }
            } else {
                parentItems.map {
                    ChecklistItemEntity(
                        auditId = newAuditId,
                        question = it.question,
                        category = it.category,
                        severity = it.severity,
                        status = "Pending",
                        notes = "",
                        deadlineDays = it.deadlineDays
                    )
                }
            }

            repository.insertItems(itemsToInsert)
            recalculateScore(newAuditId)
            onCreated(newAuditId)
        }
    }

    suspend fun exportFullBackup(): String = withContext(Dispatchers.IO) {
        val audits = repository.getAllAuditsSync()
        val root = JSONObject()
        root.put("exportDate", System.currentTimeMillis())
        root.put("version", "2.0")

        val auditsArray = JSONArray()
        for (audit in audits) {
            val auditObj = JSONObject()
            auditObj.put("title", audit.title)
            auditObj.put("category", audit.category)
            auditObj.put("inspectorName", audit.inspectorName)
            auditObj.put("companyName", audit.companyName)
            auditObj.put("createdAt", audit.createdAt)
            auditObj.put("status", audit.status)
            auditObj.put("complianceScore", audit.complianceScore)
            auditObj.put("summaryNotes", audit.summaryNotes)
            auditObj.put("locationAddress", audit.locationAddress)
            auditObj.put("executiveReport", audit.executiveReport)
            auditObj.put("inspectorSignature", audit.inspectorSignature)
            auditObj.put("managerSignature", audit.managerSignature)
            auditObj.put("signedAt", audit.signedAt)
            auditObj.put("reportHash", audit.reportHash)

            val items = repository.getItemsForAuditSync(audit.id)
            val itemsArray = JSONArray()
            for (item in items) {
                val itemObj = JSONObject()
                itemObj.put("question", item.question)
                itemObj.put("category", item.category)
                itemObj.put("status", item.status)
                itemObj.put("notes", item.notes)
                itemObj.put("severity", item.severity)
                itemObj.put("aiRecommendation", item.aiRecommendation)
                itemObj.put("deadlineDays", item.deadlineDays)
                itemObj.put("photoUri", item.photoUri)
                itemsArray.put(itemObj)
            }
            auditObj.put("items", itemsArray)
            auditsArray.put(auditObj)
        }
        root.put("audits", auditsArray)
        root.toString(2)
    }

    fun restoreFullBackup(jsonString: String, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                restoreFullBackupSync(jsonString)
            }
            onComplete(success)
        }
    }

    private suspend fun restoreFullBackupSync(jsonString: String): Boolean {
        return try {
            val root = JSONObject(jsonString)
            val auditsArray = root.getJSONArray("audits")
            for (i in 0 until auditsArray.length()) {
                val aObj = auditsArray.getJSONObject(i)
                val audit = AuditEntity(
                    title = aObj.optString("title", "Importiertes Audit"),
                    category = aObj.optString("category", "General Operations"),
                    inspectorName = aObj.optString("inspectorName", "Prüfer"),
                    companyName = aObj.optString("companyName", "Unternehmen"),
                    createdAt = aObj.optLong("createdAt", System.currentTimeMillis()),
                    status = aObj.optString("status", "In Progress"),
                    complianceScore = aObj.optInt("complianceScore", 100),
                    summaryNotes = aObj.optString("summaryNotes", ""),
                    locationAddress = aObj.optString("locationAddress", ""),
                    executiveReport = aObj.optString("executiveReport", ""),
                    inspectorSignature = aObj.optString("inspectorSignature", ""),
                    managerSignature = aObj.optString("managerSignature", ""),
                    signedAt = aObj.optLong("signedAt", 0L),
                    reportHash = aObj.optString("reportHash", "")
                )
                val newAuditId = repository.insertAudit(audit)

                if (aObj.has("items")) {
                    val itemsArray = aObj.getJSONArray("items")
                    val itemsList = mutableListOf<ChecklistItemEntity>()
                    for (j in 0 until itemsArray.length()) {
                        val iObj = itemsArray.getJSONObject(j)
                        itemsList.add(
                            ChecklistItemEntity(
                                auditId = newAuditId,
                                question = iObj.optString("question", ""),
                                category = iObj.optString("category", "Allgemein"),
                                status = iObj.optString("status", "Pending"),
                                notes = iObj.optString("notes", ""),
                                severity = iObj.optString("severity", "Low"),
                                aiRecommendation = iObj.optString("aiRecommendation", ""),
                                deadlineDays = iObj.optInt("deadlineDays", 14),
                                photoUri = iObj.optString("photoUri", "")
                            )
                        )
                    }
                    repository.insertItems(itemsList)
                    recalculateScore(newAuditId)
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun getDefaultItemsForCategory(auditId: Long, category: String): List<ChecklistItemEntity> {
        return when (category) {
            "Gastronomy (HACCP)" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Kühlkettentemperaturen im korrekten Bereich (≤ 4°C)", category = "HACCP", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Hygiene und Händewaschstationen voll funktionsfähig", category = "Hygiene", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Rückverfolgbarkeit von Lebensmitteln und Kennzeichnung", category = "Dokumentation", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Schädlingsprävention und Kontrollnachweise aktuell", category = "Sicherheit", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Oberflächen und Arbeitsgeräte sauber und desinfiziert", category = "Hygiene", severity = "High")
            )
            "Construction Safety" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Persönliche Schutzausrüstung (PSA) wird getragen", category = "Arbeitsschutz", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Gerüste und Absturzsicherungen ordnungsgemäß abgenommen", category = "Baustelle", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Elektrische Leitungen und Verteiler fehlerfrei und geschützt", category = "Elektrik", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Fluchtwege und Notausgänge auf der Baustelle frei", category = "Brandschutz", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Gefahrstoffe vorschriftsmäßig gelagert und gekennzeichnet", category = "Gefahrgut", severity = "High")
            )
            "GDPR / IT Security" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Physischer Serverraum ist gegen unbefugten Zutritt gesichert", category = "Physische Sicherheit", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Clean-Desk-Policy wird von allen Mitarbeitern eingehalten", category = "Datenschutz", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Aktuelles Verzeichnis von Verarbeitungstätigkeiten (Art. 30 DSGVO)", category = "Dokumentation", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Zugriffsrechte und Berechtigungen nach Least-Privilege", category = "IT-Sicherheit", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Notfall- und Backup-Wiederherstellungstests protokolliert", category = "Betriebskontinuität", severity = "Critical")
            )
            "Real Estate Inspection" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Zustand von Wänden, Böden, Decken und Türen geprüft", category = "Substanz", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Sanitäranlagen, Heizung und Wasserzähler abgelesen", category = "Haustechnik", severity = "High"),
                ChecklistItemEntity(auditId = auditId, question = "Rauchmelder und Elektroinstallation sichtgeprüft", category = "Sicherheit", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Fenster, Dichtungen und Schließanlage funktionsfähig", category = "Substanz", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Schlüsselbestand und Zählerstände dokumentiert", category = "Dokumentation", severity = "High")
            )
            else -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Allgemeine Betriebssicherheit und Brandschutz geprüft", category = "Sicherheit", severity = "Critical"),
                ChecklistItemEntity(auditId = auditId, question = "Dokumentation und Zertifikate auf aktuellem Stand", category = "Dokumentation", severity = "Medium"),
                ChecklistItemEntity(auditId = auditId, question = "Arbeitsplätze ergonomisch und unfallfrei eingerichtet", category = "Arbeitsschutz", severity = "Low")
            )
        }
    }

    fun updateItemStatus(item: ChecklistItemEntity, newStatus: String, newNotes: String) {
        viewModelScope.launch {
            val audit = repository.getAuditById(item.auditId)
            if (audit?.isLocked() == true) return@launch
            val existingItems = repository.getItemsForAuditSync(item.auditId)
            val previousPhotoUri = existingItems.firstOrNull { it.id == item.id }?.photoUri.orEmpty()
            repository.updateItemIfUnlocked(item.copy(status = newStatus, notes = newNotes))
            if (previousPhotoUri.isNotBlank() && previousPhotoUri != item.photoUri) {
                withContext(Dispatchers.IO) {
                    val referenced = repository.getAllReferencedPhotoUris()
                    if (!referenced.contains(previousPhotoUri)) {
                        EvidencePhotoStorage.deletePhotoIfOwned(getApplication(), previousPhotoUri)
                    }
                }
            }
            recalculateScore(item.auditId)
        }
    }

    fun addItem(auditId: Long, question: String, category: String, severity: String) {
        viewModelScope.launch {
            if (repository.getAuditById(auditId)?.isLocked() == true) return@launch
            repository.insertItem(
                ChecklistItemEntity(
                    auditId = auditId,
                    question = question.trim(),
                    category = category.trim().ifBlank { "Allgemein" },
                    severity = severity,
                    status = "Pending"
                )
            )
            recalculateScore(auditId)
        }
    }

    fun deleteItem(item: ChecklistItemEntity) {
        viewModelScope.launch {
            val auditId = item.auditId
            if (repository.getAuditById(auditId)?.isLocked() == true) return@launch
            repository.deleteItem(item)
            if (item.photoUri.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    val referenced = repository.getAllReferencedPhotoUris()
                    if (!referenced.contains(item.photoUri)) {
                        EvidencePhotoStorage.deletePhotoIfOwned(getApplication(), item.photoUri)
                    }
                }
            }
            recalculateScore(auditId)
        }
    }

    private suspend fun recalculateScore(auditId: Long) {
        val audit = repository.getAuditById(auditId) ?: return
        if (audit.isLocked()) return
        val items = repository.getItemsForAuditSync(auditId)
        val scoredItems = items.filter { it.status != "N/A" && it.status != "Pending" }
        val score = if (scoredItems.isEmpty()) {
            100
        } else {
            val passedCount = scoredItems.count { it.status == "Passed" }
            (passedCount * 100) / scoredItems.size
        }
        repository.updateComplianceScoreIfUnlocked(auditId, score)
    }

    fun saveAnnotatedFinding(
        auditId: Long,
        annotatedBitmap: Bitmap,
        title: String,
        notes: String,
        severity: String,
        deadlineDays: Int,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val audit = repository.getAuditById(auditId)
            if (audit == null || audit.isLocked() || title.isBlank()) {
                onComplete(false)
                return@launch
            }
            val savedPhotoUri = withContext(Dispatchers.IO) {
                EvidencePhotoStorage.persistBitmap(
                    context = getApplication(),
                    prefix = "markup_${auditId}",
                    bitmap = annotatedBitmap
                )
            }
            if (savedPhotoUri == null) {
                onComplete(false)
                return@launch
            }
            repository.insertItem(
                ChecklistItemEntity(
                    auditId = auditId,
                    question = title.trim(),
                    category = "Foto-Befund",
                    status = "Failed",
                    notes = notes.trim(),
                    severity = severity,
                    deadlineDays = deadlineDays.coerceAtLeast(1),
                    photoUri = savedPhotoUri
                )
            )
            recalculateScore(auditId)
            onComplete(true)
        }
    }

    fun generateLocalReport(auditId: Long) {
        viewModelScope.launch {
            val audit = repository.getAuditById(auditId) ?: return@launch
            if (audit.isLocked()) return@launch
            val items = repository.getItemsForAuditSync(auditId)
            val summary = LocalReportBuilder.buildExecutiveSummary(audit, items)
            repository.updateExecutiveReportIfUnlocked(auditId, summary)
        }
    }

    fun saveExecutiveReport(auditId: Long, reportText: String) {
        viewModelScope.launch {
            val audit = repository.getAuditById(auditId) ?: return@launch
            if (audit.isLocked()) return@launch
            repository.updateExecutiveReportIfUnlocked(auditId, reportText)
        }
    }
}

internal fun buildCanonicalAuditContent(
    audit: AuditEntity,
    items: List<ChecklistItemEntity>,
    inspectorSignature: String,
    managerSignature: String
): String = buildString {
    append(audit.id).append('|')
    append(audit.title).append('|')
    append(audit.category).append('|')
    append(audit.inspectorName).append('|')
    append(audit.companyName).append('|')
    append(audit.createdAt).append('|')
    append(audit.complianceScore).append('|')
    append(audit.summaryNotes).append('|')
    append(audit.locationAddress).append('|')
    append(audit.executiveReport).append('|')
    append(inspectorSignature).append('|')
    append(managerSignature).append('|')
    items.sortedBy { it.id }.forEach { item ->
        append(item.id).append(':')
            .append(item.question).append(':')
            .append(item.category).append(':')
            .append(item.status).append(':')
            .append(item.notes).append(':')
            .append(item.severity).append(':')
            .append(item.deadlineDays).append(':')
            .append(item.photoUri).append(';')
    }
}
