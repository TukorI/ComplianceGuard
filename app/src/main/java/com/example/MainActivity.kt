package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.*
import com.example.ui.theme.MyApplicationTheme
import com.example.util.configureAppCheck
import com.example.viewmodel.AuditViewModel
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        val authenticated = mutableStateOf(false)
        val authenticationError = mutableStateOf("")

        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    authenticated.value = true
                    authenticationError.value = ""
                    Toast.makeText(applicationContext, "Biometrische Authentifizierung erfolgreich", Toast.LENGTH_SHORT).show()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    authenticated.value = false
                    authenticationError.value = errString.toString()
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    authenticated.value = false
                    authenticationError.value = "Authentifizierung fehlgeschlagen"
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("ComplianceGuard AI - Sicherheitssperre")
            .setSubtitle("Authentifizieren Sie sich per Fingerabdruck oder Face Unlock")
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        try {
            biometricPrompt.authenticate(promptInfo)
        } catch (e: Exception) {
            authenticationError.value = "Keine sichere Authentifizierung verfügbar"
        }

        setContent {
            val isAuthenticated by authenticated
            val errorMessage by authenticationError
            val viewModel: AuditViewModel = viewModel()
            val isDarkTheme by viewModel.isDarkTheme.collectAsState()

            MyApplicationTheme(darkTheme = isDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (!isAuthenticated) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.foundation.layout.Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = errorMessage.ifBlank { "Authentifizierung erforderlich" },
                                    modifier = Modifier.padding(16.dp)
                                )
                                Button(onClick = {
                                    try {
                                        biometricPrompt.authenticate(promptInfo)
                                    } catch (e: Exception) {
                                        authenticationError.value = "Keine sichere Authentifizierung verfügbar"
                                    }
                                }) {
                                    Text("Erneut authentifizieren")
                                }
                            }
                        }
                        return@Surface
                    }

                    val navController = rememberNavController()

                    val audits by viewModel.allAudits.collectAsState(initial = emptyList())
                    val aiState by viewModel.aiState.collectAsState()
                    val executiveReport by viewModel.executiveReport.collectAsState()

                    NavHost(navController = navController, startDestination = "dashboard") {
                        composable("dashboard") {
                            DashboardScreen(
                                audits = audits,
                                isDarkTheme = isDarkTheme,
                                onToggleDarkTheme = { viewModel.toggleDarkTheme() },
                                onNewAuditClick = { navController.navigate("new_audit") },
                                onAuditClick = { auditId -> navController.navigate("audit_detail/$auditId") },
                                onFollowUpClick = { auditId ->
                                    viewModel.duplicateAsFollowUp(auditId) { newId ->
                                        navController.navigate("audit_detail/$newId")
                                    }
                                },
                                onExportBackup = {
                                    lifecycleScope.launch {
                                        val json = viewModel.exportFullBackup()
                                        val sendIntent = Intent().apply {
                                            action = Intent.ACTION_SEND
                                            putExtra(Intent.EXTRA_SUBJECT, "ComplianceGuard_Backup.json")
                                            putExtra(Intent.EXTRA_TEXT, json)
                                            type = "application/json"
                                        }
                                        startActivity(Intent.createChooser(sendIntent, "Datenbank-Backup teilen"))
                                    }
                                },
                                onImportBackup = { json ->
                                    viewModel.restoreFullBackup(json) { success ->
                                        Toast.makeText(applicationContext, if (success) "Backup erfolgreich importiert!" else "Fehler beim Importieren", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                        composable("new_audit") {
                            NewAuditScreen(
                                onBack = { navController.popBackStack() },
                                onSubmit = { title, category, inspector, company ->
                                    viewModel.createAudit(title, category, inspector, company) { newId ->
                                        navController.navigate("audit_detail/$newId") {
                                            popUpTo("dashboard")
                                        }
                                    }
                                }
                            )
                        }
                        composable(
                            route = "audit_detail/{auditId}",
                            arguments = listOf(navArgument("auditId") { type = NavType.LongType })
                        ) { backStackEntry ->
                            val auditId = backStackEntry.arguments?.getLong("auditId") ?: 0L
                            val audit = audits.find { it.id == auditId }
                            val items by viewModel.getItemsForAudit(auditId).collectAsState(initial = emptyList())

                            AuditDetailScreen(
                                audit = audit,
                                items = items,
                                onBack = { navController.popBackStack() },
                                onUpdateStatus = { item, status, notes ->
                                    viewModel.updateItemStatus(item, status, notes)
                                },
                                onAddItem = { q, cat, sev ->
                                    viewModel.addItem(auditId, q, cat, sev)
                                },
                                onOpenAiScan = { navController.navigate("ai_scan/$auditId") },
                                onOpenReport = { navController.navigate("report/$auditId") }
                            )
                        }
                        composable(
                            route = "ai_scan/{auditId}",
                            arguments = listOf(navArgument("auditId") { type = NavType.LongType })
                        ) { backStackEntry ->
                            val auditId = backStackEntry.arguments?.getLong("auditId") ?: 0L
                            AiScanScreen(
                                auditId = auditId,
                                aiState = aiState,
                                onBack = { navController.popBackStack() },
                                onRunInspection = { bitmap, prompt, id ->
                                    viewModel.runAiVisionInspection(bitmap, prompt, id)
                                },
                                onResetState = { viewModel.resetAiState() }
                            )
                        }
                        composable(
                            route = "report/{auditId}",
                            arguments = listOf(navArgument("auditId") { type = NavType.LongType })
                        ) { backStackEntry ->
                            val auditId = backStackEntry.arguments?.getLong("auditId") ?: 0L
                            val audit = audits.find { it.id == auditId }
                            ReportScreen(
                                audit = audit,
                                executiveReport = executiveReport,
                                aiState = aiState,
                                onBack = { navController.popBackStack() },
                                onGenerateReport = { viewModel.generateReport(auditId) },
                                onLockAudit = { inspectorSignature, managerSignature ->
                                    viewModel.lockAudit(
                                        auditId,
                                        inspectorSignature,
                                        managerSignature
                                    ) { success ->
                                        Toast.makeText(
                                            applicationContext,
                                            if (success) "Audit revisionssicher abgeschlossen!" else "Audit konnte nicht abgeschlossen werden",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
