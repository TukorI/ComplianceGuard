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
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.input.VisualTransformation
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

private const val STATUS_FILTER_ALL = "ALL"
private const val STATUS_FILTER_OPEN = "OPEN"
private const val STATUS_FILTER_COMPLETED = "COMPLETED"
private const val STATUS_FILTER_DEFECTS = "DEFECTS"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    audits: List<AuditEntity>,
    openDefectsCount: Int = 0,
    failedAuditIds: Set<Long> = emptySet(),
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
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryFilter by rememberSaveable { mutableStateOf("Alle") }
    var selectedStatusFilter by rememberSaveable { mutableStateOf(STATUS_FILTER_ALL) }
    var showAnalytics by rememberSaveable { mutableStateOf(false) }
    var showBackupDialog by rememberSaveable { mutableStateOf(false) }
    var auditToDelete by remember { mutableStateOf<AuditEntity?>(null) }
    var importJsonText by remember { mutableStateOf("") }
    var exportPassword by remember { mutableStateOf("") }
    var exportPasswordConfirm by remember { mutableStateOf("") }
    var showExportPassword by remember { mutableStateOf(false) }
    var pendingEncryptedImportUri by remember { mutableStateOf<Uri?>(null) }
    var importPassword by remember { mutableStateOf("") }
    var showImportPassword by remember { mutableStateOf(false) }

    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            onExportZipBackup(uri, "")
            exportPassword = ""
            exportPasswordConfirm = ""
        }
    }

    val encryptedExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            onExportZipBackup(uri, exportPassword)
            exportPassword = ""
            exportPasswordConfirm = ""
        }
    }

    val zipImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportZipBackup(uri, "") { encryptedUri ->
                importPassword = ""
                showImportPassword = false
                pendingEncryptedImportUri = encryptedUri
            }
        }
    }

    val categories = remember { listOf("Alle") + ComplianceLabels.supportedCategories }
    val statusFilters = remember {
        listOf(
            STATUS_FILTER_ALL to R.string.dashboard_filter_all,
            STATUS_FILTER_OPEN to R.string.dashboard_filter_open,
            STATUS_FILTER_COMPLETED to R.string.dashboard_filter_completed,
            STATUS_FILTER_DEFECTS to R.string.dashboard_filter_with_defects
        )
    }

    val filteredAudits = remember(audits, failedAuditIds, searchQuery, selectedCategoryFilter, selectedStatusFilter) {
        audits.filter { audit ->
            val matchesSearch = audit.title.contains(searchQuery, ignoreCase = true) ||
                audit.companyName.contains(searchQuery, ignoreCase = true) ||
                audit.inspectorName.contains(searchQuery, ignoreCase = true)
            val matchesCategory = selectedCategoryFilter == "Alle" || audit.category == selectedCategoryFilter
            val matchesStatus = when (selectedStatusFilter) {
                STATUS_FILTER_OPEN -> !audit.isLocked()
                STATUS_FILTER_COMPLETED -> audit.isLocked()
                STATUS_FILTER_DEFECTS -> audit.id in failedAuditIds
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
                        val assessedAudits = audits.filter { it.hasAssessedScore() }
                        val avgLabel = if (assessedAudits.isNotEmpty()) {
                            "${assessedAudits.map { it.complianceScore }.average().toInt()} %"
                        } else {
                            "—"
                        }
                        val lockedCount = audits.count { it.isLocked() }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StatBadge(
                                label = stringResource(R.string.dashboard_stat_audits),
                                value = "${audits.size}"
                            )
                            StatBadge(
                                label = stringResource(R.string.dashboard_stat_avg_score),
                                value = avgLabel
                            )
                            StatBadge(
                                label = stringResource(R.string.dashboard_stat_completed),
                                value = "$lockedCount"
                            )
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
                                        text = stringResource(R.string.dashboard_open_defects_title, openDefectsCount),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = stringResource(R.string.dashboard_open_defects_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.dashboard_open_defects_action),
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
                        items(statusFilters) { (key, labelRes) ->
                            FilterChip(
                                selected = selectedStatusFilter == key,
                                onClick = { selectedStatusFilter = key },
                                label = { Text(stringResource(labelRes)) }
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
                        stringResource(R.string.dashboard_section_count, filteredAudits.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showAnalytics = true }) {
                        Text(stringResource(R.string.action_statistics))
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
                                if (audits.isEmpty()) stringResource(R.string.dashboard_empty_title)
                                else stringResource(R.string.dashboard_empty_filtered),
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
        var selectedCompany by rememberSaveable { mutableStateOf("Alle") }
        val scopedAudits = remember(audits, selectedCompany) {
            val filtered = if (selectedCompany == "Alle") {
                audits
            } else {
                audits.filter { it.companyName.trim().equals(selectedCompany, ignoreCase = true) }
            }
            filtered.sortedBy { it.createdAt }
        }
        val assessedAudits = remember(scopedAudits) { scopedAudits.filter { it.hasAssessedScore() } }
        val total = scopedAudits.size
        val unassessedCount = total - assessedAudits.size
        val avgScore = if (assessedAudits.isNotEmpty()) {
            assessedAudits.map { it.complianceScore }.average().toInt()
        } else {
            null
        }
        val criticalCount = assessedAudits.count { it.complianceScore < 60 }
        val goodCount = assessedAudits.count { it.complianceScore >= 85 }
        val lockedCount = scopedAudits.count { it.isLocked() }
        val trendDelta = if (assessedAudits.size >= 2) {
            assessedAudits.last().complianceScore - assessedAudits.first().complianceScore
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

                    if (assessedAudits.size >= 2) {
                        ScoreTrendChart(
                            scores = assessedAudits.map { it.complianceScore },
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

                    Text(
                        stringResource(R.string.analytics_summary_counts, total, lockedCount),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(
                            R.string.analytics_avg_score,
                            avgScore?.let { "$it %" } ?: "—"
                        )
                    )
                    Text(stringResource(R.string.analytics_good_critical, goodCount, criticalCount))
                    if (unassessedCount > 0) {
                        Text(
                            stringResource(R.string.analytics_unassessed_count, unassessedCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (avgScore != null) {
                        LinearProgressIndicator(
                            progress = { avgScore / 100f },
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                    }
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
            title = { Text(stringResource(R.string.dashboard_delete_title)) },
            text = {
                Text(stringResource(R.string.dashboard_delete_body, target.title))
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
                showImportPassword = false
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
                        label = { Text(stringResource(R.string.backup_password_simple_label)) },
                        visualTransformation = if (showImportPassword) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showImportPassword = !showImportPassword }) {
                                Icon(
                                    imageVector = if (showImportPassword) Icons.Default.VisibilityOff
                                    else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showImportPassword) R.string.backup_password_hide
                                        else R.string.backup_password_show
                                    )
                                )
                            }
                        },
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
                        showImportPassword = false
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
                    showImportPassword = false
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showBackupDialog) {
        val hasPassword = exportPassword.isNotBlank()
        val passwordsMismatch = hasPassword && exportPassword != exportPasswordConfirm
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(stringResource(R.string.action_backup)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.backup_dialog_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = exportPassword,
                        onValueChange = { exportPassword = it },
                        label = { Text(stringResource(R.string.backup_password_label)) },
                        placeholder = { Text(stringResource(R.string.backup_password_placeholder)) },
                        visualTransformation = if (showExportPassword) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showExportPassword = !showExportPassword }) {
                                Icon(
                                    imageVector = if (showExportPassword) Icons.Default.VisibilityOff
                                    else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showExportPassword) R.string.backup_password_hide
                                        else R.string.backup_password_show
                                    )
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_export_password_input")
                    )
                    if (exportPassword.isNotEmpty()) {
                        OutlinedTextField(
                            value = exportPasswordConfirm,
                            onValueChange = { exportPasswordConfirm = it },
                            label = { Text(stringResource(R.string.backup_password_confirm_label)) },
                            visualTransformation = if (showExportPassword) VisualTransformation.None
                            else PasswordVisualTransformation(),
                            isError = passwordsMismatch,
                            supportingText = if (passwordsMismatch) {
                                { Text(stringResource(R.string.backup_password_mismatch)) }
                            } else {
                                null
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backup_export_password_confirm_input")
                        )
                    }
                    Button(
                        onClick = {
                            try {
                                if (hasPassword) {
                                    encryptedExportLauncher.launch("ComplianceGuard_Backup.cgbackup")
                                } else {
                                    zipExportLauncher.launch("ComplianceGuard_Backup.zip")
                                }
                                showBackupDialog = false
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.save_dialog_error),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = !passwordsMismatch,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("backup_export_zip_button")
                    ) {
                        Icon(
                            if (hasPassword) Icons.Default.Lock else Icons.Default.FolderZip,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(
                                if (hasPassword) R.string.backup_save_encrypted
                                else R.string.backup_save_zip
                            )
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            try {
                                zipImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                showBackupDialog = false
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.file_dialog_error),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("backup_import_zip_button")
                    ) {
                        Icon(Icons.Default.FolderZip, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_restore_zip))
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
                        Text(stringResource(R.string.backup_share_json))
                    }
                    Text(stringResource(R.string.backup_paste_json_label), style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = importJsonText,
                        onValueChange = { importJsonText = it },
                        placeholder = { Text(stringResource(R.string.backup_paste_json_placeholder)) },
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
                    Text(stringResource(R.string.backup_import_json_action))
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
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
    val dateStr = dateFormat.format(Date(audit.createdAt))
    val hasScore = audit.hasAssessedScore()

    val scoreColor = when {
        !hasScore -> MaterialTheme.colorScheme.onSurfaceVariant
        audit.complianceScore >= 85 -> StatusPassed
        audit.complianceScore >= 60 -> StatusWarning
        else -> StatusFailed
    }

    val isLocked = audit.isLocked()
    val inspectorDisplay = audit.inspectorName.ifBlank {
        stringResource(R.string.dashboard_card_inspector_fallback)
    }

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
                                    contentDescription = stringResource(R.string.detail_locked_icon),
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    stringResource(R.string.detail_locked_icon),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (hasScore) scoreColor.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = if (hasScore) "${audit.complianceScore} %"
                            else stringResource(R.string.dashboard_card_score_unassessed),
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
                    text = audit.companyName.ifBlank { stringResource(R.string.dashboard_card_company_fallback) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.dashboard_card_inspector, inspectorDisplay),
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
                        Text(stringResource(R.string.dashboard_card_follow_up), fontSize = 12.sp)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.dashboard_card_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
