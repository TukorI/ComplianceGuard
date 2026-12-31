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
import com.example.util.AppLockHelper
import com.example.util.DeadlineReminderHelper
import com.example.util.EvidencePhotoStorage
import com.example.util.LocalReportBuilder
import com.example.util.ZipBackupManager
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
import java.util.Locale

data class BackupRestoreSummary(
    val importedAudits: Int,
    val skippedDuplicates: Int,
    val restoredPhotos: Int,
    val importedTemplates: Int
)

class AuditViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: AuditRepository
    private val brandingPreferences = BrandingPreferences(application)
    private val templateStore = ChecklistTemplateStore(application)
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
        viewModelScope.launch(Dispatchers.IO) {
            EvidencePhotoStorage.cleanupOldExportCaches(application)
        }
    }

    private fun isGerman(): Boolean = Locale.getDefault().language.equals("de", ignoreCase = true)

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
                        ?: throw IllegalStateException(
                            if (isGerman()) "Datei konnte nicht geschrieben werden." else "Could not write file."
                        )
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
                        ?: throw IllegalStateException(
                            if (isGerman()) "Datei konnte nicht gelesen werden." else "Could not read file."
                        )
                    templateStore.importTemplatesJson(raw)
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
                    val templatesJson = templateStore.exportTemplatesJson()
                    ZipBackupManager.writeZipBackup(
                        context = getApplication(),
                        targetUri = targetUri,
                        backupJson = json,
                        branding = _brandingConfig.value,
                        password = password,
                        templatesJson = templatesJson
                    )
                }
            }
            onComplete(result)
        }
    }

    fun importZipBackup(
        sourceUri: Uri,
        password: String = "",
        onComplete: (Result<BackupRestoreSummary>) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val imported = ZipBackupManager.readZipBackup(getApplication(), sourceUri, password)
                    val restoreResult = restoreFullBackupSync(imported.backupJson)
                    val importedTemplates = imported.restoredTemplatesJson?.let {
                        templateStore.importTemplatesJson(it)
                    } ?: 0
                    if (importedTemplates > 0) {
                        _customTemplates.value = templateStore.loadTemplates()
                    }
                    if (imported.hasBrandingMetadata || imported.restoredLogoPath != null) {
                        _brandingConfig.value = brandingPreferences.restoreFromBackup(
                            companyName = imported.restoredCompanyName,
                            footerText = imported.restoredFooterText,
                            logoPath = imported.restoredLogoPath,
                            clearMissingLogo = imported.hasBrandingMetadata && imported.restoredLogoPath == null
                        )
                    }
                    BackupRestoreSummary(
                        importedAudits = restoreResult.first,
                        skippedDuplicates = restoreResult.second,
                        restoredPhotos = imported.restoredPhotosCount,
                        importedTemplates = importedTemplates
                    )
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
            val now = System.currentTimeMillis()
            val audit = AuditEntity(
                title = title.trim(),
                category = category,
                inspectorName = inspectorName.trim(),
                companyName = companyName.trim(),
                locationAddress = locationAddress.trim(),
                createdAt = now,
                complianceScore = AuditEntity.UNASSESSED_SCORE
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
                        status = "Pending",
                        createdAt = now
                    )
                }
            } else {
                getDefaultItemsForCategory(auditId, category, now)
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
            val locked = withContext(Dispatchers.IO) {
                val audit = repository.getAuditById(auditId)
                if (audit == null || audit.isLocked()) return@withContext false
                if (inspectorSignature.isBlank() || managerSignature.isBlank()) return@withContext false

                val items = repository.getItemsForAuditSync(auditId)
                val signedAt = System.currentTimeMillis()
                val photoHashes = items.associate { it.id to EvidencePhotoStorage.sha256OfLocalFile(it.photoUri) }
                val reportHash = computeAuditHashV2(
                    audit = audit,
                    items = items,
                    inspectorSignature = inspectorSignature,
                    managerSignature = managerSignature,
                    signedAt = signedAt,
                    photoHashes = photoHashes
                )
                repository.lockAudit(
                    auditId,
                    "Abgeschlossen",
                    inspectorSignature,
                    managerSignature,
                    signedAt,
                    reportHash
                )
            }
            onComplete(locked)
        }
    }

    fun verifyAuditIntegrity(
        audit: AuditEntity,
        items: List<ChecklistItemEntity>,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val valid = withContext(Dispatchers.IO) {
                if (audit.reportHash.isBlank()) return@withContext false
                val photoHashes = items.associate { it.id to EvidencePhotoStorage.sha256OfLocalFile(it.photoUri) }
                verifyAuditHash(audit = audit, items = items, photoHashes = photoHashes)
            }
            onResult(valid)
        }
    }

    fun duplicateAsFollowUp(auditId: Long, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val parentAudit = repository.getAuditById(auditId) ?: return@launch
            val parentItems = repository.getItemsForAuditSync(auditId)
            val now = System.currentTimeMillis()
            val german = isGerman()

            val followUpPrefix = if (german) "Folgeprüfung: " else "Follow-up: "
            val recheckPrefix = if (german) "[Nachprüfung] " else "[Follow-up] "
            val prevNotePrefix = if (german) "Vorheriger Befund: " else "Previous finding: "

            val newAudit = AuditEntity(
                title = "$followUpPrefix${parentAudit.title}",
                category = parentAudit.category,
                inspectorName = parentAudit.inspectorName,
                companyName = parentAudit.companyName,
                createdAt = now,
                complianceScore = AuditEntity.UNASSESSED_SCORE,
                status = "In Progress",
                locationAddress = parentAudit.locationAddress
            )
            val newAuditId = repository.insertAudit(newAudit)

            val failedItems = parentItems.filter { it.status == "Failed" }
            val itemsToInsert = if (failedItems.isNotEmpty()) {
                failedItems.map {
                    ChecklistItemEntity(
                        auditId = newAuditId,
                        question = "$recheckPrefix${it.question}",
                        category = it.category,
                        severity = it.severity,
                        status = "Pending",
                        notes = if (it.notes.isNotBlank()) "$prevNotePrefix${it.notes}" else "",
                        deadlineDays = it.deadlineDays,
                        photoUri = it.photoUri,
                        createdAt = now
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
                        deadlineDays = it.deadlineDays,
                        createdAt = now
                    )
                }
            }

            repository.insertItems(itemsToInsert)
            onCreated(newAuditId)
        }
    }

    suspend fun exportFullBackup(): String = withContext(Dispatchers.IO) {
        val audits = repository.getAllAuditsSync()
        val root = JSONObject()
        root.put("exportDate", System.currentTimeMillis())
        root.put("version", "2.1")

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
                itemObj.put("deadlineDays", item.deadlineDays)
                itemObj.put("photoUri", item.photoUri)
                itemObj.put("createdAt", item.createdAt)
                itemsArray.put(itemObj)
            }
            auditObj.put("items", itemsArray)
            auditsArray.put(auditObj)
        }
        root.put("audits", auditsArray)
        root.toString(2)
    }

    fun restoreFullBackup(jsonString: String, onComplete: (Result<Pair<Int, Int>>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { restoreFullBackupSync(jsonString) }
            }
            onComplete(result)
        }
    }

    private suspend fun restoreFullBackupSync(jsonString: String): Pair<Int, Int> {
        val root = JSONObject(jsonString)
        val auditsArray = root.getJSONArray("audits")
        val existingAudits = repository.getAllAuditsSync()
        val existingKeys = existingAudits.map { auditDedupeKey(it) }.toMutableSet()
        val existingHashes = existingAudits.mapNotNull { it.reportHash.takeIf { h -> h.isNotBlank() } }.toMutableSet()

        var importedCount = 0
        var skippedCount = 0
        for (i in 0 until auditsArray.length()) {
            val aObj = auditsArray.getJSONObject(i)
            val audit = AuditEntity(
                title = aObj.optString("title", if (isGerman()) "Importiertes Audit" else "Imported Audit"),
                category = aObj.optString("category", "General Operations"),
                inspectorName = aObj.optString("inspectorName", ""),
                companyName = aObj.optString("companyName", ""),
                createdAt = aObj.optLong("createdAt", System.currentTimeMillis()),
                status = aObj.optString("status", "In Progress"),
                complianceScore = aObj.optInt("complianceScore", AuditEntity.UNASSESSED_SCORE),
                summaryNotes = aObj.optString("summaryNotes", ""),
                locationAddress = aObj.optString("locationAddress", ""),
                executiveReport = aObj.optString("executiveReport", ""),
                inspectorSignature = aObj.optString("inspectorSignature", ""),
                managerSignature = aObj.optString("managerSignature", ""),
                signedAt = aObj.optLong("signedAt", 0L),
                reportHash = aObj.optString("reportHash", "")
            )
            val key = auditDedupeKey(audit)
            if (key in existingKeys || (audit.reportHash.isNotBlank() && audit.reportHash in existingHashes)) {
                skippedCount++
                continue
            }
            existingKeys.add(key)
            if (audit.reportHash.isNotBlank()) existingHashes.add(audit.reportHash)

            val newAuditId = repository.insertAudit(audit)
            importedCount++

            if (aObj.has("items")) {
                val itemsArray = aObj.getJSONArray("items")
                val itemsList = mutableListOf<ChecklistItemEntity>()
                for (j in 0 until itemsArray.length()) {
                    val iObj = itemsArray.getJSONObject(j)
                    itemsList.add(
                        ChecklistItemEntity(
                            auditId = newAuditId,
                            question = iObj.optString("question", ""),
                            category = iObj.optString("category", if (isGerman()) "Allgemein" else "General"),
                            status = iObj.optString("status", "Pending"),
                            notes = iObj.optString("notes", ""),
                            severity = iObj.optString("severity", "Low"),
                            deadlineDays = iObj.optInt("deadlineDays", 14).coerceAtLeast(1),
                            photoUri = iObj.optString("photoUri", ""),
                            createdAt = iObj.optLong("createdAt", audit.createdAt)
                        )
                    )
                }
                repository.insertItems(itemsList)
                if (!audit.isLocked()) {
                    recalculateScore(newAuditId)
                }
            }
        }
        return importedCount to skippedCount
    }

    private fun auditDedupeKey(audit: AuditEntity): String =
        "${audit.title.trim().lowercase()}|${audit.companyName.trim().lowercase()}|${audit.createdAt}"

    private fun getDefaultItemsForCategory(
        auditId: Long,
        category: String,
        createdAt: Long
    ): List<ChecklistItemEntity> {
        if (!isGerman()) {
            return when (category) {
                "Gastronomy (HACCP)" -> listOf(
                    ChecklistItemEntity(auditId = auditId, question = "Cold-chain temperatures within target range (≤ 4°C)", category = "HACCP", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Hygiene and handwashing stations fully operational", category = "Hygiene", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Food traceability and labeling up to date", category = "Documentation", severity = "Medium", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Pest prevention and inspection logs current", category = "Safety", severity = "High", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Work surfaces and equipment cleaned and sanitized", category = "Hygiene", severity = "High", createdAt = createdAt)
                )
                "Construction Safety" -> listOf(
                    ChecklistItemEntity(auditId = auditId, question = "Personal protective equipment (PPE) worn on site", category = "Work Safety", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Scaffolding and fall protection inspected and signed off", category = "Site Safety", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Electrical cables and distribution panels intact and protected", category = "Electrical", severity = "High", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Escape routes and emergency exits clear", category = "Fire Safety", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Hazardous substances properly stored and labeled", category = "Hazmat", severity = "High", createdAt = createdAt)
                )
                "GDPR / IT Security" -> listOf(
                    ChecklistItemEntity(auditId = auditId, question = "Physical server room protected against unauthorized access", category = "Physical Security", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Clean-desk policy followed by all staff", category = "Privacy", severity = "Medium", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Record of processing activities (Art. 30 GDPR) up to date", category = "Documentation", severity = "High", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Access rights enforced using least-privilege principle", category = "IT Security", severity = "High", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Disaster recovery and backup restore tests documented", category = "Continuity", severity = "Critical", createdAt = createdAt)
                )
                "Real Estate Inspection" -> listOf(
                    ChecklistItemEntity(auditId = auditId, question = "Condition of walls, floors, ceilings, and doors inspected", category = "Structure", severity = "Medium", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Plumbing, heating, and utility meters checked", category = "Building Systems", severity = "High", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Smoke detectors and electrical installations visually inspected", category = "Safety", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Windows, seals, and locks functioning properly", category = "Structure", severity = "Medium", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Key inventory and meter readings documented", category = "Documentation", severity = "High", createdAt = createdAt)
                )
                else -> listOf(
                    ChecklistItemEntity(auditId = auditId, question = "General operational safety and fire protection verified", category = "Safety", severity = "Critical", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Documentation and certificates up to date", category = "Documentation", severity = "Medium", createdAt = createdAt),
                    ChecklistItemEntity(auditId = auditId, question = "Workstations ergonomic and free of hazards", category = "Work Safety", severity = "Low", createdAt = createdAt)
                )
            }
        }
        return when (category) {
            "Gastronomy (HACCP)" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Kühlkettentemperaturen im korrekten Bereich (≤ 4°C)", category = "HACCP", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Hygiene und Händewaschstationen voll funktionsfähig", category = "Hygiene", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Rückverfolgbarkeit von Lebensmitteln und Kennzeichnung", category = "Dokumentation", severity = "Medium", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Schädlingsprävention und Kontrollnachweise aktuell", category = "Sicherheit", severity = "High", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Oberflächen und Arbeitsgeräte sauber und desinfiziert", category = "Hygiene", severity = "High", createdAt = createdAt)
            )
            "Construction Safety" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Persönliche Schutzausrüstung (PSA) wird getragen", category = "Arbeitsschutz", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Gerüste und Absturzsicherungen ordnungsgemäß abgenommen", category = "Baustelle", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Elektrische Leitungen und Verteiler fehlerfrei und geschützt", category = "Elektrik", severity = "High", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Fluchtwege und Notausgänge auf der Baustelle frei", category = "Brandschutz", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Gefahrstoffe vorschriftsmäßig gelagert und gekennzeichnet", category = "Gefahrgut", severity = "High", createdAt = createdAt)
            )
            "GDPR / IT Security" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Physischer Serverraum ist gegen unbefugten Zutritt gesichert", category = "Physische Sicherheit", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Clean-Desk-Policy wird von allen Mitarbeitern eingehalten", category = "Datenschutz", severity = "Medium", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Aktuelles Verzeichnis von Verarbeitungstätigkeiten (Art. 30 DSGVO)", category = "Dokumentation", severity = "High", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Zugriffsrechte und Berechtigungen nach Least-Privilege", category = "IT-Sicherheit", severity = "High", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Notfall- und Backup-Wiederherstellungstests protokolliert", category = "Betriebskontinuität", severity = "Critical", createdAt = createdAt)
            )
            "Real Estate Inspection" -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Zustand von Wänden, Böden, Decken und Türen geprüft", category = "Substanz", severity = "Medium", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Sanitäranlagen, Heizung und Wasserzähler abgelesen", category = "Haustechnik", severity = "High", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Rauchmelder und Elektroinstallation sichtgeprüft", category = "Sicherheit", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Fenster, Dichtungen und Schließanlage funktionsfähig", category = "Substanz", severity = "Medium", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Schlüsselbestand und Zählerstände dokumentiert", category = "Dokumentation", severity = "High", createdAt = createdAt)
            )
            else -> listOf(
                ChecklistItemEntity(auditId = auditId, question = "Allgemeine Betriebssicherheit und Brandschutz geprüft", category = "Sicherheit", severity = "Critical", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Dokumentation und Zertifikate auf aktuellem Stand", category = "Dokumentation", severity = "Medium", createdAt = createdAt),
                ChecklistItemEntity(auditId = auditId, question = "Arbeitsplätze ergonomisch und unfallfrei eingerichtet", category = "Arbeitsschutz", severity = "Low", createdAt = createdAt)
            )
        }
    }

    fun updateItemStatus(item: ChecklistItemEntity, newStatus: String, newNotes: String) {
        viewModelScope.launch {
            val audit = repository.getAuditById(item.auditId)
            if (audit?.isLocked() == true) return@launch
            val existingItems = repository.getItemsForAuditSync(item.auditId)
            val existing = existingItems.firstOrNull { it.id == item.id }
            val previousPhotoUri = existing?.photoUri.orEmpty()
            val updatedCreatedAt = if (newStatus == "Failed" && existing?.status != "Failed") {
                System.currentTimeMillis()
            } else {
                existing?.createdAt ?: item.createdAt
            }
            repository.updateItemIfUnlocked(
                item.copy(status = newStatus, notes = newNotes, createdAt = updatedCreatedAt)
            )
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

    fun updateItemDetails(
        item: ChecklistItemEntity,
        question: String,
        category: String,
        severity: String,
        deadlineDays: Int
    ) {
        viewModelScope.launch {
            if (repository.getAuditById(item.auditId)?.isLocked() == true) return@launch
            val cleanQuestion = question.trim()
            if (cleanQuestion.isBlank()) return@launch
            repository.updateItemDetailsIfUnlocked(
                itemId = item.id,
                question = cleanQuestion,
                category = category.trim().ifBlank { if (isGerman()) "Allgemein" else "General" },
                severity = severity,
                deadlineDays = deadlineDays.coerceAtLeast(1)
            )
        }
    }

    fun addItem(
        auditId: Long,
        question: String,
        category: String,
        severity: String,
        deadlineDays: Int = 14
    ) {
        viewModelScope.launch {
            if (repository.getAuditById(auditId)?.isLocked() == true) return@launch
            repository.insertItem(
                ChecklistItemEntity(
                    auditId = auditId,
                    question = question.trim(),
                    category = category.trim().ifBlank { if (isGerman()) "Allgemein" else "General" },
                    severity = severity,
                    deadlineDays = deadlineDays.coerceAtLeast(1),
                    status = "Pending",
                    createdAt = System.currentTimeMillis()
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
        val score = computeComplianceScore(items)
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
                    category = if (isGerman()) "Foto-Befund" else "Photo Finding",
                    status = "Failed",
                    notes = notes.trim(),
                    severity = severity,
                    deadlineDays = deadlineDays.coerceAtLeast(1),
                    photoUri = savedPhotoUri,
                    createdAt = System.currentTimeMillis()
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

internal fun computeComplianceScore(items: List<ChecklistItemEntity>): Int {
    val scoredItems = items.filter { it.status == "Passed" || it.status == "Failed" }
    if (scoredItems.isEmpty()) return AuditEntity.UNASSESSED_SCORE
    val passedCount = scoredItems.count { it.status == "Passed" }
    return (passedCount * 100) / scoredItems.size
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

internal fun computeAuditHashV2(
    audit: AuditEntity,
    items: List<ChecklistItemEntity>,
    inspectorSignature: String,
    managerSignature: String,
    signedAt: Long,
    photoHashes: Map<Long, String>
): String {
    val canonical = buildString {
        append("v2|")
        append(signedAt).append('|')
        append(buildCanonicalAuditContent(audit, items, inspectorSignature, managerSignature))
        append("|photos:")
        items.sortedBy { it.id }.forEach { item ->
            append(item.id).append('=').append(photoHashes[item.id].orEmpty()).append(';')
        }
    }
    return sha256Hex(canonical)
}

internal fun verifyAuditHash(
    audit: AuditEntity,
    items: List<ChecklistItemEntity>,
    photoHashes: Map<Long, String>
): Boolean {
    if (audit.reportHash.isBlank()) return false
    val expectedV2 = computeAuditHashV2(
        audit = audit,
        items = items,
        inspectorSignature = audit.inspectorSignature,
        managerSignature = audit.managerSignature,
        signedAt = audit.signedAt,
        photoHashes = photoHashes
    )
    if (audit.reportHash.equals(expectedV2, ignoreCase = true)) return true
    // Legacy v1 compatibility for audits locked before signedAt/photo hashing
    val expectedV1 = sha256Hex(
        buildCanonicalAuditContent(
            audit = audit,
            items = items,
            inspectorSignature = audit.inspectorSignature,
            managerSignature = audit.managerSignature
        )
    )
    return audit.reportHash.equals(expectedV1, ignoreCase = true)
}

private fun sha256Hex(input: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
