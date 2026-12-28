package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AuditEntity
import com.example.ui.components.SignatureData
import com.example.ui.components.SignaturePad
import com.example.viewmodel.AiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    audit: AuditEntity?,
    executiveReport: String,
    aiState: AiState,
    onBack: () -> Unit,
    onGenerateReport: () -> Unit,
    onLockAudit: (inspectorSignature: String, managerSignature: String) -> Unit
) {
    val context = LocalContext.current
    var inspectorSigned by remember { mutableStateOf(false) }
    var managerSigned by remember { mutableStateOf(false) }
    var inspectorSignature by remember { mutableStateOf("") }
    var managerSignature by remember { mutableStateOf("") }
    var showJsonDialog by remember { mutableStateOf(false) }
    val isLocked = audit?.status == "Abgeschlossen"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Executive Bericht & PDF", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    if (executiveReport.isNotBlank()) {
                        IconButton(onClick = {
                            val htmlBuilder = StringBuilder()
                            htmlBuilder.append("<html><head><meta charset='utf-8'><title>ComplianceGuard Audit Report</title></head><body style='font-family:sans-serif;padding:24px;'>")
                            htmlBuilder.append("<h1 style='color:#1A237E;'>ComplianceGuard AI - Audit Bericht</h1>")
                            htmlBuilder.append("<h2>${audit?.title}</h2>")
                            htmlBuilder.append("<p><b>Status:</b> ${audit?.status}</p>")
                            htmlBuilder.append("<p><b>Unternehmen:</b> ${audit?.companyName}</p>")
                            htmlBuilder.append("<p><b>Prüfer:</b> ${audit?.inspectorName}</p>")
                            htmlBuilder.append("<p><b>Standort:</b> ${audit?.locationAddress}</p>")
                            htmlBuilder.append("<p><b>Compliance-Score:</b> <span style='font-size:18px;color:#2E7D32;'>${audit?.complianceScore}%</span></p>")
                            htmlBuilder.append("<hr/>")
                            htmlBuilder.append("<h3>Exekutive Zusammenfassung</h3>")
                            htmlBuilder.append("<p>${executiveReport.replace("\n", "<br/>")}</p>")
                            htmlBuilder.append("<hr/>")
                            htmlBuilder.append("<p style='font-size:12px;color:#555;'>Rechtssicher digital gezeichnet und verifiziert mit ComplianceGuard AI.</p>")
                            htmlBuilder.append("</body></html>")

                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_SUBJECT, "ComplianceGuard Audit Report: ${audit?.title}")
                                putExtra(Intent.EXTRA_TEXT, htmlBuilder.toString())
                                type = "text/html"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "HTML / PDF Bericht exportieren"))
                        }) {
                            Icon(Icons.Default.Print, contentDescription = "PDF / HTML Export")
                        }
                        IconButton(onClick = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_SUBJECT, "Audit-Bericht: ${audit?.title}")
                                putExtra(Intent.EXTRA_TEXT, "Exekutiver Audit-Bericht (${audit?.title}):\n\n$executiveReport\n\nCompliance-Score: ${audit?.complianceScore}%")
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Bericht teilen"))
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Bericht teilen")
                        }
                        IconButton(onClick = { showJsonDialog = true }) {
                            Icon(Icons.Default.Code, contentDescription = "JSON Export")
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
                        Text(audit?.title ?: "Audit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (isLocked) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Gesperrt", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Unternehmen: ${audit?.companyName.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                    Text("Prüfer: ${audit?.inspectorName.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                    Text("Standort: ${audit?.locationAddress.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Compliance-Score: ${audit?.complianceScore ?: 100}%", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = onGenerateReport,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Bericht mit Gemini AI erstellen / aktualisieren", fontWeight = FontWeight.Bold)
            }

            when (aiState) {
                is AiState.Loading -> {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                else -> {}
            }

            if (executiveReport.isNotBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Zusammenfassender Prüfbericht", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(executiveReport, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                // Digital Signatures
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Rechtssicheres Sign-off (Unterschriften)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        
                        SignaturePad(
                            title = "Unterschrift Prüfer (${audit?.inspectorName.orEmpty()})",
                            onSignatureCaptured = { signature ->
                                inspectorSignature = signature.encode()
                                inspectorSigned = inspectorSignature.isNotEmpty()
                            },
                            onClear = {
                                inspectorSignature = ""
                                inspectorSigned = false
                            }
                        )

                        Divider()

                        SignaturePad(
                            title = "Unterschrift Objekt- / Geschäftsführung",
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
                                    "Beide Unterschriften erfasst. Audit ist signiert.",
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        if (!isLocked) {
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
                                Text("Audit final abschließen & revisionssicher sperren")
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Audit ist revisionssicher abgeschlossen und schreibgeschützt.", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else if (aiState !is AiState.Loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Klicken Sie oben, um den professionellen AI-Bericht zu generieren.", color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }

    if (showJsonDialog) {
        val jsonExport = "{\n  \"auditTitle\": \"${audit?.title}\",\n  \"category\": \"${audit?.category}\",\n  \"company\": \"${audit?.companyName}\",\n  \"score\": ${audit?.complianceScore},\n  \"report\": ${org.json.JSONObject.quote(executiveReport)}\n}"
        AlertDialog(
            onDismissRequest = { showJsonDialog = false },
            title = { Text("Audit-Template & Bericht (JSON)") },
            text = {
                OutlinedTextField(
                    value = jsonExport,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    val shareIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, jsonExport)
                        type = "text/plain"
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "JSON Template teilen"))
                    showJsonDialog = false
                }) {
                    Text("JSON teilen")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJsonDialog = false }) {
                    Text("Schließen")
                }
            }
        )
    }
}
