package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AuditEntity
import com.example.data.ChecklistItemEntity
import com.example.ui.screens.buildSortedDefects
import java.util.Locale

data class ReminderSummary(
    val overdueCount: Int,
    val dueSoonCount: Int,
    val title: String,
    val message: String,
    val mostUrgentAuditId: Long
)

/**
 * Purely local deadline reminders without cloud services or exact alarm permissions.
 * Disabled by default (opt-in).
 */
object DeadlineReminderHelper {
    private const val PREFS_NAME = "compliance_guard_reminders"
    private const val KEY_ENABLED = "reminders_enabled"
    private const val KEY_LAST_DAY = "last_reminder_epoch_day"
    private const val CHANNEL_ID = "deadline_reminders"
    private const val NOTIFICATION_ID = 4102
    private const val MILLIS_PER_DAY = 86_400_000L

    private fun isGerman(locale: Locale = Locale.getDefault()): Boolean =
        locale.language.equals("de", ignoreCase = true)

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun buildReminderSummary(
        audits: List<AuditEntity>,
        failedItems: List<ChecklistItemEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        dueSoonDays: Long = 3L,
        locale: Locale = Locale.getDefault()
    ): ReminderSummary? {
        val sorted = buildSortedDefects(audits, failedItems, nowMillis)
        if (sorted.isEmpty()) return null

        val overdue = sorted.count { it.daysRemaining < 0 }
        val dueSoon = sorted.count { it.daysRemaining in 0..dueSoonDays }
        if (overdue == 0 && dueSoon == 0) return null

        val mostUrgent = sorted.first()
        val german = isGerman(locale)
        val title = if (german) {
            if (overdue > 0) "Überfällige Mängel ($overdue)" else "Bald fällige Mängel ($dueSoon)"
        } else {
            if (overdue > 0) "Overdue defects ($overdue)" else "Defects due soon ($dueSoon)"
        }
        val parts = if (german) {
            buildList {
                if (overdue > 0) add("$overdue überfällig")
                if (dueSoon > 0) add("$dueSoon in den nächsten $dueSoonDays Tagen fällig")
            }
        } else {
            buildList {
                if (overdue > 0) add("$overdue overdue")
                if (dueSoon > 0) add("$dueSoon due within $dueSoonDays days")
            }
        }
        val message = if (german) {
            "${parts.joinToString(", ")}. Nächster Punkt: ${mostUrgent.item.question.take(60)}"
        } else {
            "${parts.joinToString(", ")}. Next item: ${mostUrgent.item.question.take(60)}"
        }
        return ReminderSummary(
            overdueCount = overdue,
            dueSoonCount = dueSoon,
            title = title,
            message = message,
            mostUrgentAuditId = mostUrgent.audit.id
        )
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val german = isGerman()
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    if (german) "Mängelfrist-Erinnerungen" else "Defect deadline reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = if (german) {
                        "Informiert lokal über überfällige oder bald fällige Prüfpunkte."
                    } else {
                        "Notifies locally about overdue or upcoming checklist defects."
                    }
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun maybeNotifyOncePerDay(
        context: Context,
        audits: List<AuditEntity>,
        failedItems: List<ChecklistItemEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isEnabled(context) || !hasNotificationPermission(context)) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = nowMillis / MILLIS_PER_DAY
        if (prefs.getLong(KEY_LAST_DAY, -1L) == today) return false

        val summary = buildReminderSummary(audits, failedItems, nowMillis) ?: return false
        val sent = postNotification(context, summary)
        if (sent) {
            prefs.edit().putLong(KEY_LAST_DAY, today).apply()
        }
        return sent
    }

    fun notifyNowForTest(
        context: Context,
        audits: List<AuditEntity>,
        failedItems: List<ChecklistItemEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        val german = isGerman()
        val summary = buildReminderSummary(audits, failedItems, nowMillis)
            ?: ReminderSummary(
                overdueCount = 0,
                dueSoonCount = 0,
                title = if (german) "Frist-Erinnerungen aktiv" else "Deadline reminders active",
                message = if (german) {
                    "Aktuell gibt es keine überfälligen oder in den nächsten 3 Tagen fälligen Mängel."
                } else {
                    "There are currently no overdue defects or defects due within 3 days."
                },
                mostUrgentAuditId = 0L
            )
        return postNotification(context, summary)
    }

    private fun postNotification(context: Context, summary: ReminderSummary): Boolean {
        return try {
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (summary.mostUrgentAuditId > 0L) {
                    putExtra(EXTRA_AUDIT_ID, summary.mostUrgentAuditId)
                }
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_reminder)
                .setContentTitle(summary.title)
                .setContentText(summary.message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(summary.message))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    const val EXTRA_AUDIT_ID = "extra_reminder_audit_id"
}
