package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity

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
    onOpenAiScan: () -> Unit,
    onOpenReport: () -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    val isLocked = audit?.status == "Abgeschlossen"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(audit?.title ?: "Audit Details", fontWeight = FontWeight.Bold)
                            if (isLocked) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(Icons.Default.Lock, contentDescription = "Gesperrt", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Text(audit?.category.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val csvBuilder = StringBuilder()
                        csvBuilder.append("Frage;Kategorie;Status;Schwere;Frist;Notiz\n")
                        items.forEach { it ->
                            csvBuilder.append(
                                "${escapeCsv(it.question)};${escapeCsv(it.category)};${escapeCsv(it.status)};" +
                                    "${escapeCsv(it.severity)};${escapeCsv("${it.deadlineDays} Tage")};${escapeCsv(it.notes)}\n"
                            )
                        }
                        val sendIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_SUBJECT, "ComplianceGuard AI CSV Export: ${audit?.title}")
                            putExtra(Intent.EXTRA_TEXT, csvBuilder.toString())
                            type = "text/csv"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "CSV / Excel exportieren"))
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "CSV Export")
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
                        Text("KI-Sichtprüfung")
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
                    Icon(Icons.Default.Add, contentDescription = "Punkt hinzufügen")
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
                            "Revisionssicher abgeschlossen: Dieses Audit ist final signiert und schreibgeschützt.",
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
                        Text("Compliance Status", style = MaterialTheme.typography.bodyMedium)
                        Text("${audit?.complianceScore ?: 100}% Erfüllung", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("Objekt: ${audit?.companyName.orEmpty()}", style = MaterialTheme.typography.bodySmall)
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        ChecklistItemCard(
                            item = item,
                            isLocked = isLocked,
                            onUpdateStatus = onUpdateStatus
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
}

@Composable
fun ChecklistItemCard(
    item: ChecklistItemEntity,
    isLocked: Boolean,
    onUpdateStatus: (ChecklistItemEntity, String, String) -> Unit
) {
    val context = LocalContext.current
    var showEditNotes by remember { mutableStateOf(false) }
    var notesText by remember { mutableStateOf(item.notes) }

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

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val updated = item.copy(photoUri = uri.toString())
            onUpdateStatus(updated, updated.status, updated.notes)
        }
    }

    val statusColor = when (item.status) {
        "Passed" -> Color(0xFF2E7D32)
        "Failed" -> Color(0xFFC62828)
        "N/A" -> Color(0xFF757575)
        else -> Color(0xFFF57C00)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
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
                        text = item.category,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusColor.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = item.status,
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
                    text = "Behebungsfrist: ${item.deadlineDays} Tage",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFC62828)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            label = { Text("N/A") }
                        )
                    }

                    Row {
                        IconButton(onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }) {
                            Icon(Icons.Default.AddAPhoto, contentDescription = "Foto anhängen", tint = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = { showEditNotes = true }) {
                            Text("Notiz")
                        }
                    }
                }
            }
        }
    }

    if (showEditNotes) {
        AlertDialog(
            onDismissRequest = { showEditNotes = false },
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
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Sprechen Sie Ihre Notiz ein...")
                            }
                            try {
                                speechLauncher.launch(intent)
                            } catch (e: Exception) {
                                // fallback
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
                TextButton(onClick = { showEditNotes = false }) {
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
    var question by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Allgemein") }
    var severity by remember { mutableStateOf("Medium") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neuen Prüfpunkt hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Frage / Anforderung") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Kategorie") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (question.isNotBlank()) {
                        onAdd(question, category, severity)
                    }
                }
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
