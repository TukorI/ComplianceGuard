package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.AuditDetailScreen
import com.example.ui.screens.BusinessSettingsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DefectsOverviewScreen
import com.example.ui.screens.NewAuditScreen
import com.example.ui.screens.PhotoMarkupScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.theme.ComplianceGuardTheme
import com.example.util.AppLockAvailability
import com.example.util.AppLockHelper
import com.example.util.DeadlineReminderHelper
import com.example.util.EncryptedBackupPasswordRequiredException
import com.example.util.InvalidBackupPasswordException
import com.example.viewmodel.AuditViewModel
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val viewModel: AuditViewModel by viewModels()
    private val pendingReminderAuditId = MutableStateFlow(0L)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeReminderIntent(intent)
    }

    private fun consumeReminderIntent(targetIntent: Intent?) {
        val auditId = targetIntent?.getLongExtra(DeadlineReminderHelper.EXTRA_AUDIT_ID, 0L) ?: 0L
        if (auditId > 0L) {
            targetIntent?.removeExtra(DeadlineReminderHelper.EXTRA_AUDIT_ID)
            pendingReminderAuditId.value = auditId
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeReminderIntent(intent)

        val authenticationError = mutableStateOf("")
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    authenticationError.value = ""
                    viewModel.unlockSession()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    if (AppLockHelper.shouldBypassOnError(errorCode)) {
                        authenticationError.value = ""
                        viewModel.unlockSession()
                    } else {
                        authenticationError.value = AppLockHelper.errorMessageForCode(errorCode)
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    authenticationError.value = getString(R.string.auth_failed_retry)
                }
            }
        )

        fun requestAuthentication() {
            val availability = AppLockHelper.checkAvailability(this)
            if (availability != AppLockAvailability.AVAILABLE) {
                authenticationError.value = ""
                viewModel.unlockSession()
                return
            }
            window.decorView.post {
                if (isFinishing || isDestroyed) return@post
                try {
                    authenticationError.value = ""
                    biometricPrompt.authenticate(AppLockHelper.buildPromptInfo(this))
                } catch (_: Exception) {
                    authenticationError.value = ""
                    viewModel.unlockSession()
                }
            }
        }

        setContent {
            val errorMessage by authenticationError
            val isDarkTheme by viewModel.isDarkTheme.collectAsState()
            val isBiometricLockEnabled by viewModel.biometricLockEnabled.collectAsState()
            val isSessionUnlocked by viewModel.isSessionUnlocked.collectAsState()
            val lifecycleOwner = LocalLifecycleOwner.current
            var lockAvailability by rememberSaveable {
                mutableStateOf(AppLockHelper.checkAvailability(this).name)
            }
            val currentAvailability = AppLockAvailability.valueOf(lockAvailability)

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        lockAvailability = AppLockHelper.checkAvailability(this@MainActivity).name
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val shouldRequireLock = isBiometricLockEnabled &&
                currentAvailability == AppLockAvailability.AVAILABLE &&
                !isSessionUnlocked

            var promptLaunchedOnce by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(shouldRequireLock, isBiometricLockEnabled, currentAvailability) {
                if (!isBiometricLockEnabled || currentAvailability != AppLockAvailability.AVAILABLE) {
                    viewModel.unlockSession()
                    promptLaunchedOnce = false
                } else if (shouldRequireLock && !promptLaunchedOnce) {
                    promptLaunchedOnce = true
                    requestAuthentication()
                }
            }

            ComplianceGuardTheme(darkTheme = isDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (shouldRequireLock) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = stringResource(R.string.lock_screen_title),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.lock_screen_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = errorMessage.ifBlank {
                                            stringResource(R.string.lock_screen_hint)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Button(
                                        onClick = { requestAuthentication() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("unlock_app_button")
                                    ) {
                                        Text(stringResource(R.string.lock_screen_btn))
                                    }
                                }
                            }
                        }
                        return@Surface
                    }

                    val navController = rememberNavController()
                    val audits by viewModel.allAudits.collectAsState(initial = emptyList())
                    val failedItems by viewModel.allFailedItems.collectAsState(initial = emptyList())
                    val customTemplates by viewModel.customTemplates.collectAsState()
                    val brandingConfig by viewModel.brandingConfig.collectAsState()
                    val isRemindersEnabled by viewModel.deadlineRemindersEnabled.collectAsState()

                    LaunchedEffect(isRemindersEnabled, audits, failedItems) {
                        if (isRemindersEnabled && audits.isNotEmpty()) {
                            DeadlineReminderHelper.maybeNotifyOncePerDay(
                                context = applicationContext,
                                audits = audits,
                                failedItems = failedItems
                            )
                        }
                    }

                    val reminderAuditId by pendingReminderAuditId.collectAsState()
                    LaunchedEffect(reminderAuditId) {
                        if (reminderAuditId > 0L) {
                            pendingReminderAuditId.value = 0L
                            navController.navigate("audit_detail/$reminderAuditId")
                        }
                    }

                    val failedAuditIds = remember(failedItems) {
                        failedItems.map { it.auditId }.toSet()
                    }

                    NavHost(navController = navController, startDestination = "dashboard") {
                        composable("dashboard") {
                            DashboardScreen(
                                audits = audits,
                                openDefectsCount = failedItems.size,
                                failedAuditIds = failedAuditIds,
                                isDarkTheme = isDarkTheme,
                                onToggleDarkTheme = { viewModel.toggleDarkTheme() },
                                onNewAuditClick = { navController.navigate("new_audit") },
                                onAuditClick = { auditId -> navController.navigate("audit_detail/$auditId") },
                                onFollowUpClick = { auditId ->
                                    viewModel.duplicateAsFollowUp(auditId) { newId ->
                                        navController.navigate("audit_detail/$newId")
                                    }
                                },
                                onDeleteAudit = { audit ->
                                    viewModel.deleteAudit(audit)
                                    Toast.makeText(
                                        applicationContext,
                                        getString(R.string.toast_audit_deleted),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onOpenDefects = {
                                    navController.navigate("defects_overview")
                                },
                                onExportZipBackup = { uri, password ->
                                    viewModel.exportZipBackup(uri, password) { result ->
                                        result.onSuccess { photoCount ->
                                            val suffix = if (password.isNotBlank()) {
                                                getString(R.string.toast_backup_encrypted_suffix)
                                            } else {
                                                ""
                                            }
                                            Toast.makeText(
                                                applicationContext,
                                                getString(R.string.toast_backup_saved, photoCount, suffix),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                applicationContext,
                                                getString(
                                                    R.string.toast_backup_export_failed,
                                                    err.localizedMessage ?: getString(R.string.unknown_error)
                                                ),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                onImportZipBackup = { uri, password, onPasswordRequired ->
                                    viewModel.importZipBackup(uri, password) { result ->
                                        result.onSuccess { summary ->
                                            Toast.makeText(
                                                applicationContext,
                                                getString(
                                                    R.string.toast_backup_restored,
                                                    summary.importedAudits,
                                                    summary.restoredPhotos,
                                                    summary.importedTemplates,
                                                    summary.skippedDuplicates
                                                ),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }.onFailure { err ->
                                            when (err) {
                                                is EncryptedBackupPasswordRequiredException -> {
                                                    onPasswordRequired(uri)
                                                }
                                                is InvalidBackupPasswordException -> {
                                                    Toast.makeText(
                                                        applicationContext,
                                                        err.localizedMessage
                                                            ?: getString(R.string.toast_backup_wrong_password),
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                    onPasswordRequired(uri)
                                                }
                                                else -> {
                                                    Toast.makeText(
                                                        applicationContext,
                                                        getString(
                                                            R.string.toast_backup_import_failed,
                                                            err.localizedMessage ?: getString(R.string.unknown_error)
                                                        ),
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        }
                                    }
                                },
                                onExportBackup = {
                                    lifecycleScope.launch {
                                        try {
                                            val json = viewModel.exportFullBackup()
                                            val sendIntent = Intent().apply {
                                                action = Intent.ACTION_SEND
                                                putExtra(Intent.EXTRA_SUBJECT, "ComplianceGuard_Backup.json")
                                                putExtra(Intent.EXTRA_TEXT, json)
                                                type = "application/json"
                                            }
                                            startActivity(
                                                Intent.createChooser(
                                                    sendIntent,
                                                    getString(R.string.toast_backup_share_title)
                                                )
                                            )
                                        } catch (_: Exception) {
                                            Toast.makeText(
                                                applicationContext,
                                                getString(R.string.toast_backup_share_error),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                onImportBackup = { json ->
                                    viewModel.restoreFullBackup(json) { result ->
                                        result.onSuccess { (imported, skipped) ->
                                            Toast.makeText(
                                                applicationContext,
                                                getString(R.string.toast_json_backup_imported, imported, skipped),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }.onFailure {
                                            Toast.makeText(
                                                applicationContext,
                                                getString(R.string.toast_json_backup_failed),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                onOpenBusinessSettings = {
                                    navController.navigate("business_settings")
                                }
                            )
                        }
                        composable("business_settings") {
                            BusinessSettingsScreen(
                                brandingConfig = brandingConfig,
                                isBiometricLockEnabled = isBiometricLockEnabled,
                                onToggleBiometricLock = { enabled ->
                                    viewModel.setBiometricLockEnabled(enabled)
                                },
                                isRemindersEnabled = isRemindersEnabled,
                                onToggleReminders = { enabled ->
                                    viewModel.setDeadlineRemindersEnabled(enabled)
                                },
                                onTestReminder = {
                                    val sent = DeadlineReminderHelper.notifyNowForTest(
                                        context = applicationContext,
                                        audits = audits,
                                        failedItems = failedItems
                                    )
                                    Toast.makeText(
                                        applicationContext,
                                        getString(
                                            if (sent) R.string.toast_reminder_sent
                                            else R.string.toast_reminder_disabled
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onLockNow = {
                                    promptLaunchedOnce = false
                                    viewModel.lockSession()
                                },
                                onBack = { navController.popBackStack() },
                                onSaveBrandingText = { name, footer ->
                                    viewModel.saveBrandingText(name, footer)
                                },
                                onSelectLogoUri = { uri, onComplete ->
                                    viewModel.saveBrandingLogo(uri, onComplete)
                                },
                                onClearLogo = {
                                    viewModel.clearBrandingLogo()
                                }
                            )
                        }
                        composable("defects_overview") {
                            DefectsOverviewScreen(
                                audits = audits,
                                failedItems = failedItems,
                                onBack = { navController.popBackStack() },
                                onOpenAudit = { auditId ->
                                    navController.navigate("audit_detail/$auditId")
                                }
                            )
                        }
                        composable("new_audit") {
                            NewAuditScreen(
                                existingAudits = audits,
                                customTemplates = customTemplates,
                                onDeleteTemplate = { templateId ->
                                    viewModel.deleteCustomTemplate(templateId)
                                    Toast.makeText(
                                        applicationContext,
                                        getString(R.string.toast_template_deleted),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onExportTemplates = { uri ->
                                    viewModel.exportTemplatesToUri(uri) { result ->
                                        result.onSuccess { count ->
                                            Toast.makeText(
                                                applicationContext,
                                                getString(R.string.toast_templates_exported, count),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                applicationContext,
                                                getString(
                                                    R.string.toast_templates_export_failed,
                                                    err.localizedMessage ?: getString(R.string.unknown_error)
                                                ),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                onImportTemplates = { uri ->
                                    viewModel.importTemplatesFromUri(uri) { result ->
                                        result.onSuccess { count ->
                                            Toast.makeText(
                                                applicationContext,
                                                if (count > 0) getString(R.string.toast_templates_imported, count)
                                                else getString(R.string.toast_templates_none_new),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                applicationContext,
                                                getString(
                                                    R.string.toast_templates_import_failed,
                                                    err.localizedMessage ?: getString(R.string.unknown_error)
                                                ),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                onBack = { navController.popBackStack() },
                                onSubmit = { title, category, inspector, company, location, templateId ->
                                    viewModel.createAudit(
                                        title = title,
                                        category = category,
                                        inspectorName = inspector,
                                        companyName = company,
                                        locationAddress = location,
                                        templateId = templateId
                                    ) { newId ->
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
                                onUpdateItemDetails = { item, q, cat, sev, deadlineDays ->
                                    viewModel.updateItemDetails(item, q, cat, sev, deadlineDays)
                                },
                                onAddItem = { q, cat, sev, deadlineDays ->
                                    viewModel.addItem(auditId, q, cat, sev, deadlineDays)
                                },
                                onDeleteItem = { item ->
                                    viewModel.deleteItem(item)
                                },
                                onSaveTemplate = { name, category, templateItems ->
                                    viewModel.saveCustomTemplate(name, category, templateItems)
                                },
                                onOpenAiScan = {
                                    navController.navigate("photo_markup/$auditId")
                                },
                                onOpenReport = {
                                    navController.navigate("report/$auditId")
                                }
                            )
                        }
                        composable(
                            route = "photo_markup/{auditId}",
                            arguments = listOf(navArgument("auditId") { type = NavType.LongType })
                        ) { backStackEntry ->
                            val auditId = backStackEntry.arguments?.getLong("auditId") ?: 0L
                            PhotoMarkupScreen(
                                auditId = auditId,
                                onBack = { navController.popBackStack() },
                                onSaveFinding = { id, bitmap, title, notes, severity, deadlineDays, onComplete ->
                                    viewModel.saveAnnotatedFinding(
                                        auditId = id,
                                        annotatedBitmap = bitmap,
                                        title = title,
                                        notes = notes,
                                        severity = severity,
                                        deadlineDays = deadlineDays,
                                        onComplete = onComplete
                                    )
                                }
                            )
                        }
                        composable(
                            route = "report/{auditId}",
                            arguments = listOf(navArgument("auditId") { type = NavType.LongType })
                        ) { backStackEntry ->
                            val auditId = backStackEntry.arguments?.getLong("auditId") ?: 0L
                            val audit = audits.find { it.id == auditId }
                            val items by viewModel.getItemsForAudit(auditId).collectAsState(initial = emptyList())
                            ReportScreen(
                                audit = audit,
                                items = items,
                                onBack = { navController.popBackStack() },
                                onGenerateReport = { viewModel.generateLocalReport(auditId) },
                                onSaveExecutiveReport = { text -> viewModel.saveExecutiveReport(auditId, text) },
                                onLockAudit = { inspectorSignature, managerSignature ->
                                    viewModel.lockAudit(
                                        auditId,
                                        inspectorSignature,
                                        managerSignature
                                    ) { success ->
                                        Toast.makeText(
                                            applicationContext,
                                            getString(
                                                if (success) R.string.toast_audit_locked_ok
                                                else R.string.toast_audit_lock_failed
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                onVerifyIntegrity = { targetAudit, targetItems, callback ->
                                    viewModel.verifyAuditIntegrity(targetAudit, targetItems, callback)
                                },
                                brandingConfig = brandingConfig
                            )
                        }
                    }
                }
            }
        }
    }
}
