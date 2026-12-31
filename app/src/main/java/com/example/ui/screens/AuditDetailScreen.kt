package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity
import com.example.ui.components.PhotoPreviewDialog
import com.example.ui.theme.StatusFailed
import com.example.ui.theme.StatusNeutral
import com.example.ui.theme.StatusPassed
import com.example.ui.theme.StatusWarning
import com.example.util.ComplianceLabels
import com.example.util.EvidencePhotoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

enum class ChecklistFilter { ALL, PENDING, FAILED }

internal fun filterChecklistItems(
    items: List<ChecklistItemEntity>,
    filter: ChecklistFilter
): List<ChecklistItemEntity> = when (filter) {
    ChecklistFilter.ALL -> items
    ChecklistFilter.PENDING -> items.filter { it.status == "Pending" }
    ChecklistFilter.FAILED -> items.filter { it.status == "Failed" }
}

fun escapeCsv(value: String): String {
    val safeValue = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) {
        "'$value"
    } else {
        value
    }
    return "\"${safeValue.replace("\"", "\"\"")}\""
}

internal fun writeCsvReportFile(
    context: Context,
    audit: AuditEntity?,
    items: List<ChecklistItemEntity>,
    headerRow: String = "Frage;Kategorie;Status;Schweregrad;Frist;Notiz",
    daysLabel: (Int) -> String = { "$it Tage" }
): File {
    val csvBuilder = StringBuilder()
    csvBuilder.append('\uFEFF') // UTF-8 BOM for clean Excel / LibreOffice import
    csvBuilder.append(headerRow).append('\n')
    items.forEach { item ->
        csvBuilder.append(
            "${escapeCsv(item.question)};" +
                "${escapeCsv(ComplianceLabels.categoryLabel(item.category))};" +
                "${escapeCsv(ComplianceLabels.itemStatusLabel(item.status))};" +
                "${escapeCsv(ComplianceLabels.severityLabel(item.severity))};" +
                "${escapeCsv(daysLabel(item.deadlineDays))};" +
                "${escapeCsv(item.notes)}\n"
        )
    }
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safeTitle = audit?.title.orEmpty()
        .replace(Regex("[^A-Za-z0-9_-]"), "_")
        .trim('_')
        .ifBlank { "Audit" }
        .take(40)
    val outFile = File(exportDir, "ComplianceGuard_${safeTitle}_${audit?.id ?: 0L}.csv")
    outFile.writeText(csvBuilder.toString(), StandardCharsets.UTF_8)
    return outFile
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditDetailScreen(
    audit: AuditEntity?,
    items: List<ChecklistItemEntity>,
    onBack: () -> Unit,
    onUpdateStatus: (ChecklistItemEntity, String, String) -> Unit,
    onUpdateItemDetails: (
        item: ChecklistItemEntity,
        question: String,
        category: String,
        severity: String,
        deadlineDays: Int
    ) -> Unit = { _, _, _, _, _ -> },
    onAddItem: (question: String, category: String, severity: String, deadlineDays: Int) -> Unit,
    onDeleteItem: (ChecklistItemEntity) -> Unit = {},
    onSaveTemplate: (name: String, category: String, items: List<ChecklistItemEntity>) -> Unit = { _, _, _ -> },
    onOpenAiScan: () -> Unit,
    onOpenReport: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showSaveTemplateDialog by rememberSaveable { mutableStateOf(false) }
    var templateName by rememberSaveable { mutableStateOf("") }
    var selectedFilterName by rememberSaveable { mutableStateOf(ChecklistFilter.ALL.name) }
    val selectedFilter = ChecklistFilter.valueOf(selectedFilterName)
    var previewPhotoItem by remember { mutableStateOf<ChecklistItemEntity?>(null) }
    val isLocked = audit?.isLocked() == true

    val checkedCount = remember(items) { items.count { it.status != "Pending" } }
    val pendingCount = remember(items) { items.count { it.status == "Pending" } }
    val failedCount = remember(items) { items.count { it.status == "Failed" } }
    val filteredItems = remember(items, selectedFilter) { filterChecklistItems(items, selectedFilter) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                audit?.title ?: stringResource(R.string.detail_title_fallback),
                                fontWeight = FontWeight.Bold
                            )
                            if (isLocked) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = stringResource(R.string.detail_locked_icon),
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            ComplianceLabels.categoryLabel(audit?.category.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        IconButton(onClick = {
                            templateName = audit?.title.orEmpty().take(40)
                            showSaveTemplateDialog = true
                        }) {
                            Icon(
                                Icons.Default.BookmarkAdd,
                                contentDescription = stringResource(R.string.detail_save_as_template)
                            )
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            try {
                                val csvHeader = context.getString(R.string.detail_csv_header)
                                val csvFile = withContext(Dispatchers.IO) {
                                    writeCsvReportFile(
                                        context = context,
                                        audit = audit,
                                        items = items,
                                        headerRow = csvHeader,
                                        daysLabel = { days -> context.getString(R.string.detail_csv_days, days) }
                                    )
                                }
                                val csvUri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    csvFile
                                )
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "ComplianceGuard CSV-Export: ${audit?.title.orEmpty()}"
                                    )
                                    putExtra(Intent.EXTRA_STREAM, csvUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(
                                        sendIntent,
                                        context.getString(R.string.detail_csv_share_title)
                                    )
                                )
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.detail_csv_share_error),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = stringResource(R.string.detail_csv_export)
                        )
                    }
                    IconButton(onClick = onOpenReport) {
                        Icon(
                            Icons.Default.Description,
                            contentDescription = stringResource(R.string.detail_report)
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenAiScan,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        enabled = !isLocked
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.detail_photo_markup))
                    }

                    Button(
                        onClick = onOpenReport,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.detail_report))
                    }
                }
            }
        },
        floatingActionButton = {
            if (!isLocked) {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.detail_add_item))
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            if (isLocked) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.detail_locked_banner),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                stringResource(R.string.detail_score_title),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                if (audit?.hasAssessedScore() == true) {
                                    stringResource(R.string.detail_score_suffix, audit.complianceScore)
                                } else {
                                    stringResource(R.string.detail_score_unassessed)
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (audit?.hasAssessedScore() == true) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                audit?.companyName.orEmpty().ifBlank { "—" },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (!audit?.locationAddress.isNullOrBlank()) {
                                Text(
                                    audit?.locationAddress.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (items.isNotEmpty()) {
                        val progressFraction = checkedCount.toFloat() / items.size.toFloat()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.detail_progress_label, checkedCount, items.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("checklist_progress_label")
                            )
                            LinearProgressIndicator(
                                progress = { progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }

            Text(
                stringResource(R.string.detail_checklist_header, items.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            if (items.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFilter == ChecklistFilter.ALL,
                        onClick = { selectedFilterName = ChecklistFilter.ALL.name },
                        label = { Text(stringResource(R.string.detail_filter_all, items.size)) },
                        modifier = Modifier.testTag("checklist_filter_all")
                    )
                    FilterChip(
                        selected = selectedFilter == ChecklistFilter.PENDING,
                        onClick = { selectedFilterName = ChecklistFilter.PENDING.name },
                        label = { Text(stringResource(R.string.detail_filter_pending, pendingCount)) },
                        modifier = Modifier.testTag("checklist_filter_pending")
                    )
                    FilterChip(
                        selected = selectedFilter == ChecklistFilter.FAILED,
                        onClick = { selectedFilterName = ChecklistFilter.FAILED.name },
                        label = { Text(stringResource(R.string.detail_filter_failed, failedCount)) },
                        modifier = Modifier.testTag("checklist_filter_failed")
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(R.string.detail_empty_items), color = MaterialTheme.colorScheme.outline)
                }
            } else if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(R.string.detail_empty_filtered), color = MaterialTheme.colorScheme.outline)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        ChecklistItemCard(
                            item = item,
                            isLocked = isLocked,
                            onUpdateStatus = onUpdateStatus,
                            onUpdateItemDetails = onUpdateItemDetails,
                            onDeleteItem = onDeleteItem,
                            onOpenPhotoPreview = { previewPhotoItem = it }
                        )
                    }
                }
            }
        }
    }

    previewPhotoItem?.let { item ->
        if (item.photoUri.isNotBlank()) {
            PhotoPreviewDialog(
                photoUri = item.photoUri,
                title = item.question,
                canRemove = !isLocked,
                onRemove = {
                    val updated = item.copy(photoUri = "")
                    onUpdateStatus(updated, updated.status, updated.notes)
                    previewPhotoItem = null
                    Toast.makeText(
                        context,
                        context.getString(R.string.photo_removed_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onDismiss = { previewPhotoItem = null }
            )
        }
    }

    if (showAddDialog) {
        AddChecklistItemDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { q, cat, sev, deadlineDays ->
                onAddItem(q, cat, sev, deadlineDays)
                showAddDialog = false
            }
        )
    }

    if (showSaveTemplateDialog && audit != null) {
        AlertDialog(
            onDismissRequest = { showSaveTemplateDialog = false },
            title = { Text(stringResource(R.string.detail_save_as_template)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.detail_template_dialog_hint, items.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = templateName,
                        onValueChange = { templateName = it.take(60) },
                        label = { Text(stringResource(R.string.detail_template_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (templateName.isNotBlank()) {
                            onSaveTemplate(templateName, audit.category, items)
                            Toast.makeText(
                                context,
                                context.getString(R.string.detail_template_saved),
                                Toast.LENGTH_SHORT
                            ).show()
                            showSaveTemplateDialog = false
                        }
                    },
                    enabled = templateName.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTemplateDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
fun ChecklistItemCard(
    item: ChecklistItemEntity,
    isLocked: Boolean,
    onUpdateStatus: (ChecklistItemEntity, String, String) -> Unit,
    onUpdateItemDetails: (
        item: ChecklistItemEntity,
        question: String,
        category: String,
        severity: String,
        deadlineDays: Int
    ) -> Unit = { _, _, _, _, _ -> },
    onDeleteItem: (ChecklistItemEntity) -> Unit = {},
    onOpenPhotoPreview: (ChecklistItemEntity) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showEditNotes by rememberSaveable(item.id) { mutableStateOf(false) }
    var showEditDetails by rememberSaveable(item.id) { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable(item.id) { mutableStateOf(false) }
    var notesText by rememberSaveable(item.id, item.notes) { mutableStateOf(item.notes) }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!matches.isNullOrEmpty()) {
                notesText = if (notesText.isBlank()) matches[0] else "$notesText ${matches[0]}"
            }
        }
    }

    val quickDictateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                val updatedNotes = if (item.notes.isBlank()) spoken else "${item.notes} $spoken"
                notesText = updatedNotes
                onUpdateStatus(item, item.status, updatedNotes)
                Toast.makeText(
                    context,
                    context.getString(R.string.detail_speech_saved),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val storedUri = withContext(Dispatchers.IO) {
                    EvidencePhotoStorage.persistPhoto(context, item.id, uri)
                }
                if (storedUri != null) {
                    val updated = item.copy(photoUri = storedUri)
                    onUpdateStatus(updated, updated.status, updated.notes)
                    Toast.makeText(
                        context,
                        context.getString(R.string.detail_photo_saved),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.detail_photo_save_error),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    var pendingCameraPath by rememberSaveable(item.id) { mutableStateOf("") }
    var pendingCameraUriStr by rememberSaveable(item.id) { mutableStateOf("") }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = pendingCameraUriStr.takeIf { it.isNotBlank() }?.let(Uri::parse)
        val tempFile = pendingCameraPath.takeIf { it.isNotBlank() }?.let(::File)
        if (success && capturedUri != null) {
            scope.launch {
                val storedUri = withContext(Dispatchers.IO) {
                    val saved = EvidencePhotoStorage.persistPhoto(context, item.id, capturedUri)
                    runCatching { tempFile?.delete() }
                    saved
                }
                if (storedUri != null) {
                    val updated = item.copy(photoUri = storedUri)
                    onUpdateStatus(updated, updated.status, updated.notes)
                    Toast.makeText(
                        context,
                        context.getString(R.string.detail_camera_saved),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.detail_photo_save_error),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        } else {
            runCatching { tempFile?.delete() }
        }
        pendingCameraPath = ""
        pendingCameraUriStr = ""
    }

    fun launchCameraCapture() {
        try {
            val (file, uri) = EvidencePhotoStorage.createTempCameraUri(context)
            pendingCameraPath = file.absolutePath
            pendingCameraUriStr = uri.toString()
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.detail_camera_start_error),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.detail_camera_permission_needed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val statusColor = when (item.status) {
        "Passed" -> StatusPassed
        "Failed" -> StatusFailed
        "N/A" -> StatusNeutral
        else -> StatusWarning
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = ComplianceLabels.categoryLabel(item.category),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = ComplianceLabels.itemStatusLabel(item.status),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.question,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )

            if (item.notes.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.detail_note_prefix, item.notes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (item.status == "Failed") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.detail_deadline_severity,
                        item.deadlineDays,
                        ComplianceLabels.severityLabel(item.severity)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = StatusFailed
                )
            }

            if (item.photoUri.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Image(
                    painter = rememberAsyncImagePainter(model = Uri.parse(item.photoUri)),
                    contentDescription = stringResource(R.string.photo_evidence_desc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenPhotoPreview(item) }
                        .testTag("checklist_item_photo_${item.id}")
                )
            }

            if (!isLocked) {
                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = item.status == "Passed",
                            onClick = {
                                val next = if (item.status == "Passed") "Pending" else "Passed"
                                onUpdateStatus(item, next, item.notes)
                            },
                            label = { Text(stringResource(R.string.detail_chip_ok)) }
                        )
                        FilterChip(
                            selected = item.status == "Failed",
                            onClick = {
                                val next = if (item.status == "Failed") "Pending" else "Failed"
                                onUpdateStatus(item, next, item.notes)
                            },
                            label = { Text(stringResource(R.string.detail_chip_failed)) }
                        )
                        FilterChip(
                            selected = item.status == "N/A",
                            onClick = {
                                val next = if (item.status == "N/A") "Pending" else "N/A"
                                onUpdateStatus(item, next, item.notes)
                            },
                            label = { Text(stringResource(R.string.detail_chip_na)) }
                        )
                        if (item.status != "Pending") {
                            FilterChip(
                                selected = false,
                                onClick = { onUpdateStatus(item, "Pending", item.notes) },
                                label = { Text(stringResource(R.string.detail_chip_reset)) },
                                modifier = Modifier.testTag("checklist_reset_status_${item.id}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                val hasPermission = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPermission) {
                                    launchCameraCapture()
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            }) {
                                Icon(
                                    Icons.Default.AddAPhoto,
                                    contentDescription = stringResource(R.string.detail_btn_camera),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }) {
                                Icon(
                                    Icons.Default.PhotoLibrary,
                                    contentDescription = stringResource(R.string.detail_btn_gallery),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.detail_quick_dictate_prompt))
                                }
                                try {
                                    quickDictateLauncher.launch(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.detail_speech_unsupported),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = stringResource(R.string.detail_btn_dictate),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { showEditDetails = true },
                                modifier = Modifier.testTag("checklist_edit_item_${item.id}")
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = stringResource(R.string.detail_edit_item),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { showDeleteConfirm = true }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.detail_btn_delete_item),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        TextButton(onClick = {
                            notesText = item.notes
                            showEditNotes = true
                        }) {
                            Text(stringResource(R.string.detail_btn_note))
                        }
                    }
                }
            }
        }
    }

    if (showEditDetails) {
        ChecklistItemDetailsDialog(
            dialogTitle = stringResource(R.string.detail_edit_dialog_title),
            confirmLabel = stringResource(R.string.action_save),
            initialQuestion = item.question,
            initialCategory = item.category,
            initialSeverity = item.severity,
            initialDeadlineDays = item.deadlineDays,
            onDismiss = { showEditDetails = false },
            onConfirm = { q, cat, sev, deadlineDays ->
                onUpdateItemDetails(item, q, cat, sev, deadlineDays)
                showEditDetails = false
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.detail_delete_item_title)) },
            text = { Text(stringResource(R.string.detail_delete_item_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItem(item)
                        showDeleteConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showEditNotes) {
        AlertDialog(
            onDismissRequest = {
                notesText = item.notes
                showEditNotes = false
            },
            title = { Text(stringResource(R.string.detail_note_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        label = { Text(stringResource(R.string.detail_note_dialog_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.detail_note_dictate_prompt))
                            }
                            try {
                                speechLauncher.launch(intent)
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.detail_speech_unsupported),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.detail_note_dictate_btn))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateStatus(item, item.status, notesText)
                    showEditNotes = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    notesText = item.notes
                    showEditNotes = false
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
fun AddChecklistItemDialog(
    onDismiss: () -> Unit,
    onAdd: (question: String, category: String, severity: String, deadlineDays: Int) -> Unit
) {
    val defaultCategory = stringResource(R.string.detail_add_category_default)
    ChecklistItemDetailsDialog(
        dialogTitle = stringResource(R.string.detail_add_dialog_title),
        confirmLabel = stringResource(R.string.action_add),
        initialQuestion = "",
        initialCategory = defaultCategory,
        initialSeverity = "Medium",
        initialDeadlineDays = 14,
        onDismiss = onDismiss,
        onConfirm = onAdd
    )
}

@Composable
private fun ChecklistItemDetailsDialog(
    dialogTitle: String,
    confirmLabel: String,
    initialQuestion: String,
    initialCategory: String,
    initialSeverity: String,
    initialDeadlineDays: Int,
    onDismiss: () -> Unit,
    onConfirm: (question: String, category: String, severity: String, deadlineDays: Int) -> Unit
) {
    val context = LocalContext.current
    var question by rememberSaveable { mutableStateOf(initialQuestion) }
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var severity by rememberSaveable { mutableStateOf(initialSeverity) }
    var deadlineDays by rememberSaveable { mutableIntStateOf(initialDeadlineDays.coerceAtLeast(1)) }

    val questionSpeechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                question = if (question.isBlank()) spoken else "$question $spoken"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text(stringResource(R.string.detail_add_question_label)) },
                    trailingIcon = {
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.detail_add_question_prompt))
                            }
                            try {
                                questionSpeechLauncher.launch(intent)
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.detail_speech_unsupported),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) {
                            Icon(
                                Icons.Default.Mic,
                                contentDescription = stringResource(R.string.detail_add_question_dictate)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text(stringResource(R.string.detail_add_category_label)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.markup_severity),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Low", "Medium", "High", "Critical").forEach { sev ->
                            FilterChip(
                                selected = severity == sev,
                                onClick = { severity = sev },
                                label = { Text(ComplianceLabels.severityLabel(sev)) }
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.markup_deadline),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(1, 3, 7, 14, 30).forEach { days ->
                            FilterChip(
                                selected = deadlineDays == days,
                                onClick = { deadlineDays = days },
                                label = { Text(stringResource(R.string.markup_days_short, days)) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (question.isNotBlank()) {
                        onConfirm(question, category, severity, deadlineDays)
                    }
                },
                enabled = question.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
