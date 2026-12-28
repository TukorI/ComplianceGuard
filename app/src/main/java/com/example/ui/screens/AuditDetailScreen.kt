package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.core.content.ContextCompat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity
import com.example.ui.theme.StatusFailed
import com.example.ui.theme.StatusNeutral
import com.example.ui.theme.StatusPassed
import com.example.ui.theme.StatusWarning
import com.example.util.ComplianceLabels
import com.example.util.EvidencePhotoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun escapeCsv(value: String): String {
    val safeValue = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) {
        "'$value"
    } else {
        value
    }
    return "\"${safeValue.replace("\"", "\"\"")}\""
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditDetailScreen(
    audit: AuditEntity?,
    items: List<ChecklistItemEntity>,
    onBack: () -> Unit,
    onUpdateStatus: (ChecklistItemEntity, String, String) -> Unit,
    onAddItem: (String, String, String) -> Unit,
    onDeleteItem: (ChecklistItemEntity) -> Unit = {},
    onSaveTemplate: (name: String, category: String, items: List<ChecklistItemEntity>) -> Unit = { _, _, _ -> },
    onOpenAiScan: () -> Unit,
    onOpenReport: () -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    val isLocked = audit?.isLocked() == true

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(audit?.title ?: "Audit-Details", fontWeight = FontWeight.Bold)
                            if (isLocked) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = "Gesperrt",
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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        IconButton(onClick = {
                            templateName = audit?.title.orEmpty().take(40)
                            showSaveTemplateDialog = true
                        }) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = "Als Vorlage speichern")
                        }
                    }
                    IconButton(onClick = {
                        val csvBuilder = StringBuilder()
                        csvBuilder.append("Frage;Kategorie;Status;Schweregrad;Frist;Notiz\n")
                        items.forEach { item ->
                            csvBuilder.append(
                                "${escapeCsv(item.question)};" +
                                    "${escapeCsv(ComplianceLabels.categoryLabel(item.category))};" +
                                    "${escapeCsv(ComplianceLabels.itemStatusLabel(item.status))};" +
                                    "${escapeCsv(ComplianceLabels.severityLabel(item.severity))};" +
                                    "${escapeCsv("${item.deadlineDays} Tage")};" +
                                    "${escapeCsv(item.notes)}\n"
                            )
                        }
                        val sendIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_SUBJECT, "ComplianceGuard CSV-Export: ${audit?.title.orEmpty()}")
                            putExtra(Intent.EXTRA_TEXT, csvBuilder.toString())
                            type = "text/csv"
                        }
                        try {
                            context.startActivity(Intent.createChooser(sendIntent, "CSV / Excel exportieren"))
                        } catch (_: Exception) {
                            Toast.makeText(context, "CSV konnte nicht geteilt werden", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "CSV-Export")
                    }
                    IconButton(onClick = onOpenReport) {
                        Icon(Icons.Default.Description, contentDescription = "Bericht")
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
                        modifier = Modifier.weight(1f),
                        enabled = !isLocked
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Foto-Markup")
                    }

                    Button(
                        onClick = onOpenReport,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Bericht")
                    }
                }
            }
        },
        floatingActionButton = {
            if (!isLocked) {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Prüfpunkt hinzufügen")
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
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Abgeschlossen & gesperrt: Dieses Audit ist signiert und schreibgeschützt.",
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Compliance-Score", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${audit?.complianceScore ?: 100} % Erfüllung",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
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
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text("Prüfpunkte & Checkliste (${items.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Keine Checklistenpunkte vorhanden.", color = MaterialTheme.colorScheme.outline)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        ChecklistItemCard(
                            item = item,
                            isLocked = isLocked,
                            onUpdateStatus = onUpdateStatus,
                            onDeleteItem = onDeleteItem
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddChecklistItemDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { q, cat, sev ->
                onAddItem(q, cat, sev)
                showAddDialog = false
            }
        )
    }

    if (showSaveTemplateDialog && audit != null) {
        AlertDialog(
            onDismissRequest = { showSaveTemplateDialog = false },
            title = { Text("Als Vorlage speichern") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Speichert die ${items.size} Prüfpunkte dieser Checkliste für zukünftige Audits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = templateName,
                        onValueChange = { templateName = it.take(60) },
                        label = { Text("Vorlagenname") },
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
                            Toast.makeText(context, "Vorlage gespeichert", Toast.LENGTH_SHORT).show()
                            showSaveTemplateDialog = false
                        }
                    },
                    enabled = templateName.isNotBlank()
                ) {
                    Text("Speichern")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTemplateDialog = false }) {
                    Text("Abbrechen")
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
    onDeleteItem: (ChecklistItemEntity) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showEditNotes by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var notesText by remember(item.id, item.notes) { mutableStateOf(item.notes) }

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
                Toast.makeText(context, "Sprachnotiz gespeichert", Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(context, "Beweisfoto gespeichert", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Foto konnte nicht gespeichert werden", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<java.io.File?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = pendingCameraUri
        val tempFile = pendingCameraFile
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
                    Toast.makeText(context, "Kamerafoto gespeichert", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Foto konnte nicht gespeichert werden", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            runCatching { tempFile?.delete() }
        }
        pendingCameraUri = null
        pendingCameraFile = null
    }

    fun launchCameraCapture() {
        try {
            val (file, uri) = EvidencePhotoStorage.createTempCameraUri(context)
            pendingCameraFile = file
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            Toast.makeText(context, "Kamera konnte nicht gestartet werden", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(context, "Kameraberechtigung wird für Direktaufnahmen benötigt", Toast.LENGTH_SHORT).show()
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
                    text = "Notiz: ${item.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (item.status == "Failed") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Behebungsfrist: ${item.deadlineDays} Tage  •  Schweregrad: ${ComplianceLabels.severityLabel(item.severity)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = StatusFailed
                )
            }

            if (item.photoUri.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Image(
                    painter = rememberAsyncImagePainter(model = Uri.parse(item.photoUri)),
                    contentDescription = "Beweisfoto",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            }

            if (!isLocked) {
                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = item.status == "Passed",
                            onClick = { onUpdateStatus(item, "Passed", item.notes) },
                            label = { Text("OK") }
                        )
                        FilterChip(
                            selected = item.status == "Failed",
                            onClick = { onUpdateStatus(item, "Failed", item.notes) },
                            label = { Text("Mangel") }
                        )
                        FilterChip(
                            selected = item.status == "N/A",
                            onClick = { onUpdateStatus(item, "N/A", item.notes) },
                            label = { Text("N/V") }
                        )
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
                                    contentDescription = "Foto mit Kamera aufnehmen",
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
                                    contentDescription = "Foto aus Galerie wählen",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Notiz direkt einsprechen…")
                                }
                                try {
                                    quickDictateLauncher.launch(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        "Spracherkennung wird auf diesem Gerät nicht unterstützt",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = "Notiz direkt diktieren",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { showDeleteConfirm = true }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Prüfpunkt löschen",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        TextButton(onClick = {
                            notesText = item.notes
                            showEditNotes = true
                        }) {
                            Text("Notiz")
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Prüfpunkt löschen?") },
            text = { Text("Möchten Sie diesen Prüfpunkt wirklich aus der Checkliste entfernen?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItem(item)
                        showDeleteConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Löschen")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Abbrechen")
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
            title = { Text("Prüfnotiz & Sprachdiktat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        label = { Text("Notizen / Mängelbeschreibung") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Sprechen Sie Ihre Notiz ein…")
                            }
                            try {
                                speechLauncher.launch(intent)
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    "Spracherkennung wird auf diesem Gerät nicht unterstützt",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sprachnotiz einsprechen")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateStatus(item, item.status, notesText)
                    showEditNotes = false
                }) {
                    Text("Speichern")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    notesText = item.notes
                    showEditNotes = false
                }) {
                    Text("Abbrechen")
                }
            }
        )
    }
}

@Composable
fun AddChecklistItemDialog(
    onDismiss: () -> Unit,
    onAdd: (question: String, category: String, severity: String) -> Unit
) {
    val context = LocalContext.current
    var question by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Allgemein") }
    var severity by remember { mutableStateOf("Medium") }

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
        title = { Text("Neuen Prüfpunkt hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Frage / Anforderung") },
                    trailingIcon = {
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Prüffrage einsprechen…")
                            }
                            try {
                                questionSpeechLauncher.launch(intent)
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    "Spracherkennung wird auf diesem Gerät nicht unterstützt",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }) {
                            Icon(Icons.Default.Mic, contentDescription = "Prüffrage diktieren")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Kategorie") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Low", "Medium", "Critical").forEach { sev ->
                        FilterChip(
                            selected = severity == sev,
                            onClick = { severity = sev },
                            label = { Text(ComplianceLabels.severityLabel(sev)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (question.isNotBlank()) {
                        onAdd(question, category, severity)
                    }
                },
                enabled = question.isNotBlank()
            ) {
                Text("Hinzufügen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Abbrechen")
            }
        }
    )
}
