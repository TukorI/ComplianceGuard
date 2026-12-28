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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AuditEntity
import com.example.ui.components.SignaturePad
import com.example.viewmodel.AiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    audit: AuditEntity?,
    executiveReport: String,
    aiState: AiState,
    onBack: () -> Unit,
    onGenerateReport: () -> Unit
) {
    val context = LocalContext.current
    var inspectorSigned by remember { mutableStateOf(false) }
    var managerSigned by remember { mutableStateOf(false) }
    var showJsonDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Executive Audit-Bericht & Sign-off", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
                actions = {
                    if (executiveReport.isNotBlank()) {
                        IconButton(onClick = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_SUBJECT, "Audit-Bericht: ${audit?.title}")
                                putExtra(Intent.EXTRA_TEXT, "Exekutiver Audit-Bericht (${audit?.title}):\n\n$executiveReport\n\nCompliance-Score: ${audit?.complianceScore}%")
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Bericht teilen via WhatsApp / E-Mail"))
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
                    Text(audit?.title ?: "Audit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Unternehmen: ${audit?.companyName.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                    Text("Prüfer: ${audit?.inspectorName.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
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
                            onSignatureCaptured = { inspectorSigned = true },
                            onClear = { inspectorSigned = false }
                        )

                        Divider()

                        SignaturePad(
                            title = "Unterschrift Objekt- / Geschäftsführung",
                            onSignatureCaptured = { managerSigned = true },
                            onClear = { managerSigned = false }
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
