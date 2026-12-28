package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AuditEntity
import com.example.data.BrandingConfig
import com.example.data.ChecklistItemEntity
import com.example.ui.components.SignaturePad
import com.example.ui.components.SignaturePreview
import com.example.util.ComplianceLabels
import com.example.util.PdfReportGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun buildAuditJsonExport(
    audit: AuditEntity?,
    items: List<ChecklistItemEntity>,
    reportText: String
): String {
    val root = JSONObject()
    root.put("auditTitle", audit?.title.orEmpty())
    root.put("category", audit?.category.orEmpty())
    root.put("status", audit?.status.orEmpty())
    root.put("company", audit?.companyName.orEmpty())
    root.put("inspector", audit?.inspectorName.orEmpty())
    root.put("location", audit?.locationAddress.orEmpty())
    root.put("score", audit?.complianceScore ?: 100)
    root.put("report", reportText)
    if (audit != null && audit.signedAt > 0L) {
        root.put("signedAt", audit.signedAt)
    }
    if (audit != null && audit.reportHash.isNotBlank()) {
        root.put("reportHash", audit.reportHash)
    }
    val itemsArray = JSONArray()
    items.forEach { item ->
        itemsArray.put(
            JSONObject()
                .put("question", item.question)
                .put("category", item.category)
                .put("status", item.status)
                .put("severity", item.severity)
                .put("deadlineDays", item.deadlineDays)
                .put("notes", item.notes)
        )
    }
    root.put("items", itemsArray)
    return root.toString(2)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    audit: AuditEntity?,
    items: List<ChecklistItemEntity>,
    onBack: () -> Unit,
    onGenerateReport: () -> Unit,
    onSaveExecutiveReport: (String) -> Unit = {},
    onLockAudit: (inspectorSignature: String, managerSignature: String) -> Unit,
    brandingConfig: BrandingConfig = BrandingConfig()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val executiveReport = audit?.executiveReport.orEmpty()
    val isLocked = audit?.isLocked() == true

    var inspectorSigned by remember(audit?.id) { mutableStateOf(false) }
    var managerSigned by remember(audit?.id) { mutableStateOf(false) }
    var inspectorSignature by remember(audit?.id) { mutableStateOf("") }
    var managerSignature by remember(audit?.id) { mutableStateOf("") }
    var showJsonDialog by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var isEditingSummary by remember(audit?.id) { mutableStateOf(false) }
    var editableSummary by remember(audit?.id, executiveReport) { mutableStateOf(executiveReport) }

    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }

    fun exportPdf(shouldPrint: Boolean) {
        val currentAudit = audit ?: return
        if (isExportingPdf) return
        isExportingPdf = true
        scope.launch {
            try {
                val pdfFile = withContext(Dispatchers.IO) {
                    PdfReportGenerator.generatePdf(context, currentAudit, items, brandingConfig)
                }
                if (shouldPrint) {
                    PdfReportGenerator.printPdf(
                        context = context,
                        pdfFile = pdfFile,
                        jobName = "ComplianceGuard_${currentAudit.title}"
                    )
                } else {
                    PdfReportGenerator.sharePdf(
                        context = context,
                        pdfFile = pdfFile,
                        subject = "ComplianceGuard Bericht: ${currentAudit.title}"
                    )
                }
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "PDF-Export fehlgeschlagen: ${e.localizedMessage ?: "Unbekannter Fehler"}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isExportingPdf = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.report_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (audit != null) {
                        IconButton(
                            onClick = { exportPdf(shouldPrint = true) },
                            enabled = !isExportingPdf
                        ) {
                            Icon(Icons.Default.Print, contentDescription = stringResource(R.string.report_print_pdf))
                        }
                        IconButton(
                            onClick = { exportPdf(shouldPrint = false) },
                            enabled = !isExportingPdf
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = stringResource(R.string.report_share_pdf))
                        }
                        IconButton(onClick = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_SUBJECT, "Audit-Bericht: ${audit.title}")
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    buildString {
                                        append("Audit-Bericht (${audit.title})\n")
                                        append("Compliance-Score: ${audit.complianceScore} %\n")
                                        if (executiveReport.isNotBlank()) {
                                            append("\n$executiveReport")
                                        }
                                    }
                                )
                                type = "text/plain"
                            }
                            try {
                                context.startActivity(
                                    Intent.createChooser(sendIntent, context.getString(R.string.report_share_text))
                                )
                            } catch (_: Exception) {
                                Toast.makeText(context, "Bericht konnte nicht geteilt werden", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.report_share_text))
                        }
                        IconButton(onClick = { showJsonDialog = true }) {
                            Icon(Icons.Default.Code, contentDescription = stringResource(R.string.report_json_export))
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isExportingPdf) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = audit?.title ?: "Audit",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (isLocked) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.detail_locked_icon), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.report_category_line, ComplianceLabels.categoryLabel(audit?.category.orEmpty())),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.report_status_line, ComplianceLabels.auditStatusLabel(audit?.status.orEmpty())),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.report_company_line, audit?.companyName.orEmpty()),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.report_inspector_line, audit?.inspectorName.orEmpty()),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (!audit?.locationAddress.isNullOrBlank()) {
                        Text(
                            stringResource(R.string.report_location_line, audit?.locationAddress.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.report_score_line, audit?.complianceScore ?: 100),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (!isLocked) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            isEditingSummary = false
                            onGenerateReport()
                            Toast.makeText(
                                context,
                                context.getString(R.string.report_generated_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("generate_local_summary_button")
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (executiveReport.isBlank()) {
                                stringResource(R.string.report_generate_summary)
                            } else {
                                stringResource(R.string.report_regenerate_summary)
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            editableSummary = executiveReport
                            isEditingSummary = !isEditingSummary
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("edit_summary_button")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            if (isEditingSummary) {
                                stringResource(R.string.action_cancel)
                            } else {
                                stringResource(R.string.report_edit)
                            }
                        )
                    }
                }
            }

            if (isEditingSummary && !isLocked) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            stringResource(R.string.report_edit_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = editableSummary,
                            onValueChange = { editableSummary = it },
                            label = { Text(stringResource(R.string.report_summary_title)) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 6
                        )
                        Button(
                            onClick = {
                                onSaveExecutiveReport(editableSummary.trim())
                                isEditingSummary = false
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.report_saved_toast),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("save_summary_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.report_save_summary))
                        }
                    }
                }
            } else if (executiveReport.isNotBlank()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            stringResource(R.string.report_summary_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(executiveReport, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                ) {
                    Text(
                        stringResource(R.string.report_empty_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            // Digital Signatures
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.report_signatures_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    if (isLocked && audit != null) {
                        SignaturePreview(
                            title = stringResource(R.string.report_inspector_sig, audit.inspectorName),
                            encodedSignature = audit.inspectorSignature
                        )
                        HorizontalDivider()
                        SignaturePreview(
                            title = stringResource(R.string.report_manager_sig),
                            encodedSignature = audit.managerSignature
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.report_locked_readonly),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (audit.signedAt > 0L) {
                                    Text(
                                        stringResource(R.string.report_signed_at, dateFormat.format(Date(audit.signedAt))),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (audit.reportHash.isNotBlank()) {
                                    Text(
                                        "SHA-256: ${audit.reportHash.take(24)}…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    } else {
                        SignaturePad(
                            title = stringResource(R.string.report_inspector_sig, audit?.inspectorName.orEmpty()),
                            onSignatureCaptured = { signature ->
                                inspectorSignature = signature.encode()
                                inspectorSigned = inspectorSignature.isNotEmpty()
                            },
                            onClear = {
                                inspectorSignature = ""
                                inspectorSigned = false
                            }
                        )

                        HorizontalDivider()

                        SignaturePad(
                            title = stringResource(R.string.report_manager_sig),
                            onSignatureCaptured = { signature ->
                                managerSignature = signature.encode()
                                managerSigned = managerSignature.isNotEmpty()
                            },
                            onClear = {
                                managerSignature = ""
                                managerSigned = false
                            }
                        )

                        if (inspectorSigned && managerSigned) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    stringResource(R.string.report_ready_to_lock),
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (inspectorSigned && managerSigned) {
                                    onLockAudit(inspectorSignature, managerSignature)
                                }
                            },
                            enabled = inspectorSigned && managerSigned,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.report_lock_button))
                        }
                    }
                }
            }
        }
    }

    if (showJsonDialog) {
        val jsonExport = remember(audit, items, executiveReport) {
            buildAuditJsonExport(audit, items, executiveReport)
        }
        AlertDialog(
            onDismissRequest = { showJsonDialog = false },
            title = { Text(stringResource(R.string.report_json_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = jsonExport,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    val shareIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, jsonExport)
                        type = "application/json"
                    }
                    try {
                        context.startActivity(
                            Intent.createChooser(shareIntent, context.getString(R.string.report_json_share))
                        )
                    } catch (_: Exception) {
                        Toast.makeText(context, "JSON konnte nicht geteilt werden", Toast.LENGTH_SHORT).show()
                    }
                    showJsonDialog = false
                }) {
                    Text(stringResource(R.string.report_json_share))
                }
            },
            dismissButton = {
                TextButton(onClick = { showJsonDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}
