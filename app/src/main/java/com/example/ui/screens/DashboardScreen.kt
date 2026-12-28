package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AuditEntity
import com.example.ui.theme.StatusFailed
import com.example.ui.theme.StatusPassed
import com.example.ui.theme.StatusWarning
import com.example.util.ComplianceLabels
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    audits: List<AuditEntity>,
    openDefectsCount: Int = 0,
    isDarkTheme: Boolean,
    onToggleDarkTheme: () -> Unit,
    onNewAuditClick: () -> Unit,
    onAuditClick: (Long) -> Unit,
    onFollowUpClick: (Long) -> Unit,
    onDeleteAudit: (AuditEntity) -> Unit = {},
    onOpenDefects: () -> Unit = {},
    onExportBackup: () -> Unit,
    onImportBackup: (String) -> Unit,
    onExportZipBackup: (Uri, String) -> Unit = { _, _ -> },
    onImportZipBackup: (Uri, String, onPasswordRequired: (Uri) -> Unit) -> Unit = { _, _, _ -> },
    onOpenBusinessSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf("Alle") }
    var selectedStatusFilter by remember { mutableStateOf("Alle") }
    var showAnalytics by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var auditToDelete by remember { mutableStateOf<AuditEntity?>(null) }
    var importJsonText by remember { mutableStateOf("") }
    var exportPassword by remember { mutableStateOf("") }
    var pendingEncryptedImportUri by remember { mutableStateOf<Uri?>(null) }
    var importPassword by remember { mutableStateOf("") }

    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            onExportZipBackup(uri, exportPassword)
            exportPassword = ""
        }
    }

    val zipImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportZipBackup(uri, "") { encryptedUri ->
                importPassword = ""
                pendingEncryptedImportUri = encryptedUri
            }
        }
    }

    val categories = remember { listOf("Alle") + ComplianceLabels.supportedCategories }
    val statusFilters = remember { listOf("Alle", "Offen", "Abgeschlossen", "Mit Mängeln") }

    val filteredAudits = remember(audits, searchQuery, selectedCategoryFilter, selectedStatusFilter) {
        audits.filter { audit ->
            val matchesSearch = audit.title.contains(searchQuery, ignoreCase = true) ||
                audit.companyName.contains(searchQuery, ignoreCase = true) ||
                audit.inspectorName.contains(searchQuery, ignoreCase = true)
            val matchesCategory = selectedCategoryFilter == "Alle" || audit.category == selectedCategoryFilter
            val matchesStatus = when (selectedStatusFilter) {
                "Offen" -> !audit.isLocked()
                "Abgeschlossen" -> audit.isLocked()
                "Mit Mängeln" -> audit.complianceScore < 100
                else -> true
            }
            matchesSearch && matchesCategory && matchesStatus
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.app_subtitle), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                actions = {
                    IconButton(onClick = onToggleDarkTheme) {
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = stringResource(R.string.action_toggle_theme)
                        )
                    }
                    IconButton(onClick = { showBackupDialog = true }) {
                        Icon(Icons.Default.Backup, contentDescription = stringResource(R.string.action_backup))
                    }
                    IconButton(onClick = { showAnalytics = true }) {
                        Icon(Icons.Default.BarChart, contentDescription = stringResource(R.string.action_statistics))
                    }
                    IconButton(
                        onClick = onOpenBusinessSettings,
                        modifier = Modifier.testTag("dashboard_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.action_settings)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewAuditClick,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.action_new_audit)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
                    ) {
                        Text(
                            stringResource(R.string.dashboard_hero_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.dashboard_hero_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StatBadge(label = "Audits", value = "${audits.size}")
                            val avgScore = if (audits.isNotEmpty()) audits.map { it.complianceScore }.average().toInt() else 100
                            StatBadge(label = "Ø Score", value = "$avgScore %")
                            val lockedCount = audits.count { it.isLocked() }
                            StatBadge(label = "Abgeschlossen", value = "$lockedCount")
                        }
                    }
                }
            }

            if (openDefectsCount > 0) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenDefects)
                            .testTag("dashboard_open_defects_card"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "$openDefectsCount offene Mängel prüfen",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = "Nach Frist sortiert anzeigen",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Text(
                                text = "Ansehen",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.dashboard_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(statusFilters) { status ->
                            FilterChip(
                                selected = selectedStatusFilter == status,
                                onClick = { selectedStatusFilter = status },
                                label = { Text(status) }
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories) { cat ->
                            FilterChip(
                                selected = selectedCategoryFilter == cat,
                                onClick = { selectedCategoryFilter = cat },
                                label = { Text(ComplianceLabels.categoryLabel(cat)) }
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Audits (${filteredAudits.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showAnalytics = true }) {
                        Text("Statistik")
                    }
                }
            }

            if (filteredAudits.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Assessment,
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                if (audits.isEmpty()) stringResource(R.string.dashboard_empty_title) else stringResource(R.string.dashboard_empty_filtered),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.outline
                            )
                            if (audits.isEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = onNewAuditClick) {
                                    Text(stringResource(R.string.dashboard_start_first))
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredAudits, key = { it.id }) { audit ->
                    AuditCard(
                        audit = audit,
                        onClick = { onAuditClick(audit.id) },
                        onFollowUp = { onFollowUpClick(audit.id) },
                        onDelete = { auditToDelete = audit }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(84.dp))
            }
        }
    }

    if (showAnalytics) {
        val allCompanies = remember(audits) {
            listOf("Alle") + audits.map { it.companyName.trim() }
                .filter { it.isNotBlank() && it != "Nicht angegeben" }
                .distinctBy { it.lowercase() }
        }
        var selectedCompany by remember { mutableStateOf("Alle") }
        val scopedAudits = remember(audits, selectedCompany) {
            val filtered = if (selectedCompany == "Alle") {
                audits
            } else {
                audits.filter { it.companyName.trim().equals(selectedCompany, ignoreCase = true) }
            }
            filtered.sortedBy { it.createdAt }
        }
        val total = scopedAudits.size
        val avgScore = if (total > 0) scopedAudits.map { it.complianceScore }.average().toInt() else 100
        val criticalCount = scopedAudits.count { it.complianceScore < 60 }
        val goodCount = scopedAudits.count { it.complianceScore >= 85 }
        val lockedCount = scopedAudits.count { it.isLocked() }
        val trendDelta = if (scopedAudits.size >= 2) {
            scopedAudits.last().complianceScore - scopedAudits.first().complianceScore
        } else {
            null
        }

        AlertDialog(
            onDismissRequest = { showAnalytics = false },
            title = { Text(stringResource(R.string.analytics_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (allCompanies.size > 1) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(allCompanies) { comp ->
                                FilterChip(
                                    selected = selectedCompany == comp,
                                    onClick = { selectedCompany = comp },
                                    label = {
                                        Text(
                                            if (comp == "Alle") stringResource(R.string.analytics_all_objects) else comp,
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.analytics_trend_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (trendDelta != null) {
                            val deltaColor = when {
                                trendDelta > 0 -> StatusPassed
                                trendDelta < 0 -> StatusFailed
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                text = if (trendDelta >= 0) "+$trendDelta %" else "$trendDelta %",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = deltaColor
                            )
                        }
                    }

                    if (scopedAudits.size >= 2) {
                        ScoreTrendChart(
                            scores = scopedAudits.map { it.complianceScore },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.analytics_trend_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Text("Audits: $total  •  Abgeschlossen: $lockedCount", fontWeight = FontWeight.Bold)
                    Text("Durchschnittlicher Score: $avgScore %")
                    Text("Gut (≥ 85 %): $goodCount  •  Kritisch (< 60 %): $criticalCount")
                    LinearProgressIndicator(
                        progress = { avgScore / 100f },
                        modifier = Modifier.fillMaxWidth().height(8.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showAnalytics = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (auditToDelete != null) {
        val target = auditToDelete!!
        AlertDialog(
            onDismissRequest = { auditToDelete = null },
            title = { Text("Audit löschen?") },
            text = {
                Text("Möchten Sie „${target.title}“ inklusive aller Prüfpunkte dauerhaft löschen?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAudit(target)
                        auditToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { auditToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (pendingEncryptedImportUri != null) {
        val encryptedUri = pendingEncryptedImportUri!!
        AlertDialog(
            onDismissRequest = {
                pendingEncryptedImportUri = null
                importPassword = ""
            },
            title = { Text(stringResource(R.string.backup_decrypt_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.backup_decrypt_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = importPassword,
                        onValueChange = { importPassword = it },
                        label = { Text("Passwort") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_decrypt_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pwd = importPassword
                        pendingEncryptedImportUri = null
                        importPassword = ""
                        onImportZipBackup(encryptedUri, pwd) { retryUri ->
                            pendingEncryptedImportUri = retryUri
                        }
                    },
                    enabled = importPassword.isNotBlank()
                ) {
                    Text(stringResource(R.string.backup_decrypt_action))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingEncryptedImportUri = null
                    importPassword = ""
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(stringResource(R.string.action_backup)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Das ZIP-Backup sichert alle Audits, Checklisten, Signaturen, Beweisfotos sowie Ihr Firmen-Branding. Optional mit AES-256-Passwortschutz.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = exportPassword,
                        onValueChange = { exportPassword = it },
                        label = { Text(stringResource(R.string.backup_password_label)) },
                        placeholder = { Text(stringResource(R.string.backup_password_placeholder)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_export_password_input")
                    )
                    Button(
                        onClick = {
                            try {
                                val fileName = if (exportPassword.isNotBlank()) {
                                    "ComplianceGuard_Backup_Encrypted.zip"
                                } else {
                                    "ComplianceGuard_Backup.zip"
                                }
                                zipExportLauncher.launch(fileName)
                                showBackupDialog = false
                            } catch (_: Exception) {
                                Toast.makeText(context, "Speicherdialog konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("backup_export_zip_button")
                    ) {
                        Icon(
                            if (exportPassword.isNotBlank()) Icons.Default.Lock else Icons.Default.FolderZip,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (exportPassword.isNotBlank()) {
                                "Verschlüsseltes Backup speichern"
                            } else {
                                "ZIP-Backup speichern (inkl. Fotos)"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            try {
                                zipImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                showBackupDialog = false
                            } catch (_: Exception) {
                                Toast.makeText(context, "Dateidialog konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("backup_import_zip_button")
                    ) {
                        Icon(Icons.Default.FolderZip, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ZIP-Backup wiederherstellen")
                    }
                    HorizontalDivider()
                    TextButton(
                        onClick = {
                            onExportBackup()
                            showBackupDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nur Textdaten als JSON teilen")
                    }
                    Text("JSON direkt einfügen (optional):", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = importJsonText,
                        onValueChange = { importJsonText = it },
                        placeholder = { Text("JSON-Inhalt hier einfügen…") },
                        modifier = Modifier.fillMaxWidth().height(84.dp),
                        maxLines = 4
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (importJsonText.isNotBlank()) {
                            onImportBackup(importJsonText)
                            importJsonText = ""
                            showBackupDialog = false
                        }
                    },
                    enabled = importJsonText.isNotBlank()
                ) {
                    Text("JSON importieren")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun ScoreTrendChart(
    scores: List<Int>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            if (scores.size < 2 || size.width <= 0f || size.height <= 0f) return@Canvas
            val w = size.width
            val h = size.height

            // Reference guide lines at 85% and 60%
            val y85 = h * (1f - 0.85f)
            val y60 = h * (1f - 0.60f)
            drawLine(color = gridColor, start = Offset(0f, y85), end = Offset(w, y85), strokeWidth = 1.dp.toPx())
            drawLine(color = gridColor, start = Offset(0f, y60), end = Offset(w, y60), strokeWidth = 1.dp.toPx())

            val stepX = w / (scores.size - 1).coerceAtLeast(1)
            val points = scores.mapIndexed { idx, raw ->
                val clamped = raw.coerceIn(0, 100) / 100f
                Offset(x = idx * stepX, y = h * (1f - clamped))
            }

            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    lineTo(points[i].x, points[i].y)
                }
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            points.forEachIndexed { idx, pt ->
                val score = scores[idx]
                val dotColor = when {
                    score >= 85 -> StatusPassed
                    score >= 60 -> StatusWarning
                    else -> StatusFailed
                }
                drawCircle(color = dotColor, radius = 4.dp.toPx(), center = pt)
            }
        }
    }
}

@Composable
fun StatBadge(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.primary)
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AuditCard(
    audit: AuditEntity,
    onClick: () -> Unit,
    onFollowUp: () -> Unit,
    onDelete: () -> Unit = {}
) {
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }
    val dateStr = dateFormat.format(Date(audit.createdAt))

    val scoreColor = when {
        audit.complianceScore >= 85 -> StatusPassed
        audit.complianceScore >= 60 -> StatusWarning
        else -> StatusFailed
    }

    val isLocked = audit.isLocked()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = ComplianceLabels.categoryLabel(audit.category),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isLocked) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = "Gesperrt",
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    "Gesperrt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = scoreColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${audit.complianceScore} %",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = scoreColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = audit.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Business,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = audit.companyName.ifBlank { "Unternehmensprüfung" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Prüfer: ${audit.inspectorName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (audit.locationAddress.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = audit.locationAddress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$dateStr  •  ${ComplianceLabels.auditStatusLabel(audit.status)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onFollowUp) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Folgeprüfung", fontSize = 12.sp)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Audit löschen",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
