package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiInspectorService
import com.example.data.AppDatabase
import com.example.data.AuditEntity
import com.example.data.AuditRepository
import com.example.data.ChecklistItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AiState {
    data object Idle : AiState
    data object Loading : AiState
    data class Success(val resultText: String) : AiState
    data class Error(val message: String) : AiState
}

class AuditViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: AuditRepository
    val allAudits: Flow<List<AuditEntity>>

    private val aiService = AiInspectorService()

    private val _aiState = MutableStateFlow<AiState>(AiState.Idle)
    val aiState: StateFlow<AiState> = _aiState.asStateFlow()

    private val _executiveReport = MutableStateFlow<String>("")
    val executiveReport: StateFlow<String> = _executiveReport.asStateFlow()

    init {
        val auditDao = AppDatabase.getDatabase(application).auditDao()
        repository = AuditRepository(auditDao)
        allAudits = repository.allAudits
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
        onCreated: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val audit = AuditEntity(
                title = title,
                category = category,
                inspectorName = inspectorName,
                companyName = companyName,
                complianceScore = 100
            )
            val auditId = repository.insertAudit(audit)

            // Prepopulate standard checklist items based on category
            val defaultItems = getDefaultItemsForCategory(auditId, category)
            repository.insertItems(defaultItems)

            onCreated(auditId)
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
                ChecklistItemEntity(auditId = auditId, question = "Notfall- und Backup-Wiederherstellungstests protokolliert", category = "Business Continuity", severity = "Critical")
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
            repository.updateItem(item.copy(status = newStatus, notes = newNotes))
            recalculateScore(item.auditId)
        }
    }

    fun addItem(auditId: Long, question: String, category: String, severity: String) {
        viewModelScope.launch {
            repository.insertItem(
                ChecklistItemEntity(
                    auditId = auditId,
                    question = question,
                    category = category,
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
            repository.deleteItem(item)
            recalculateScore(auditId)
        }
    }

    private suspend fun recalculateScore(auditId: Long) {
        val items = repository.getItemsForAuditSync(auditId)
        if (items.isEmpty()) return
        val scoredItems = items.filter { it.status != "N/A" && it.status != "Pending" }
        if (scoredItems.isEmpty()) return
        val passedCount = scoredItems.count { it.status == "Passed" }
        val score = (passedCount * 100) / scoredItems.size
        val audit = repository.getAuditById(auditId)
        if (audit != null) {
            repository.updateAudit(audit.copy(complianceScore = score))
        }
    }

    fun runAiVisionInspection(bitmap: Bitmap, prompt: String, auditId: Long) {
        viewModelScope.launch {
            _aiState.value = AiState.Loading
            try {
                val analysis = aiService.inspectImage(bitmap, prompt)
                _aiState.value = AiState.Success(analysis)

                repository.insertItem(
                    ChecklistItemEntity(
                        auditId = auditId,
                        question = "KI-Sichtprüfung: ${prompt.take(40)}...",
                        category = "KI-Inspektion",
                        status = "Failed",
                        notes = analysis,
                        severity = "High",
                        aiRecommendation = analysis
                    )
                )
                recalculateScore(auditId)
            } catch (e: Exception) {
                _aiState.value = AiState.Error(e.localizedMessage ?: "KI-Analyse fehlgeschlagen.")
            }
        }
    }

    fun generateReport(auditId: Long) {
        viewModelScope.launch {
            _aiState.value = AiState.Loading
            try {
                val audit = repository.getAuditById(auditId)
                val items = repository.getItemsForAuditSync(auditId)
                val summary = items.joinToString("\n") { "- [${it.status}] ${it.question} (Schwere: ${it.severity}): ${it.notes}" }
                val report = aiService.generateAuditSummary(
                    auditTitle = audit?.title ?: "Audit",
                    category = audit?.category ?: "Allgemein",
                    checklistSummary = summary
                )
                _executiveReport.value = report
                _aiState.value = AiState.Success("Bericht erfolgreich generiert.")
            } catch (e: Exception) {
                _aiState.value = AiState.Error(e.localizedMessage ?: "Berichterstellung fehlgeschlagen.")
            }
        }
    }

    fun resetAiState() {
        _aiState.value = AiState.Idle
    }
}
