package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val viewModel: AuditViewModel = viewModel()

                    val audits by viewModel.allAudits.collectAsState(initial = emptyList())
                    val aiState by viewModel.aiState.collectAsState()
                    val executiveReport by viewModel.executiveReport.collectAsState()

                    NavHost(navController = navController, startDestination = "dashboard") {
                        composable("dashboard") {
                            DashboardScreen(
                                audits = audits,
                                onNewAuditClick = { navController.navigate("new_audit") },
                                onAuditClick = { auditId -> navController.navigate("audit_detail/$auditId") }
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
                                onGenerateReport = { viewModel.generateReport(auditId) }
                            )
                        }
                    }
                }
            }
        }
    }
}
