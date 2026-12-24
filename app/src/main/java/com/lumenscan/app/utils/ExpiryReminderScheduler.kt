package com.lumenscan.app.utils

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lumenscan.app.MainActivity
import com.lumenscan.app.R
import com.lumenscan.app.model.SavedDocument

/**
 * Lightweight AlarmManager-based expiry reminder scheduler (zero extra dependencies / no WorkManager bloat).
 * Fires a single local notification ~24 hours before a Short-Term document expires into the Expiry Bin.
 */
object ExpiryReminderScheduler {
    private const val CHANNEL_ID = "short_term_expiry_reminders"
    private const val ONE_DAY_MS = 24L * 60L * 60L * 1000L
    const val EXTRA_DOC_ID = "extra_doc_id"
    const val EXTRA_DOC_TITLE = "extra_doc_title"

    // Returns true when runtime notification permission is granted (always true below Android 13).
    fun hasNotificationPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    // Creates the low-noise reminder notification channel on Android 8+.
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Short-Term Expiry Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts before Short-Term scans move to the Expiry Bin"
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    // Schedules or cancels expiry reminders for all active Short-Term documents based on user opt-in.
    fun syncReminders(
        context: Context,
        documents: List<SavedDocument>,
        enabled: Boolean
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()
        for (doc in documents) {
            val reqCode = requestCodeFor(doc.id)
            val pi = buildPendingIntent(context, reqCode, doc.id, doc.title)
            val expiresAt = doc.expiresAt
            if (!enabled || doc.isTrashed || expiresAt == null || expiresAt <= now) {
                alarmManager.cancel(pi)
                continue
            }
            val triggerAt = (expiresAt - ONE_DAY_MS).coerceAtLeast(now + 60_000L)
            if (triggerAt <= expiresAt) {
                runCatching {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            }
        }
    }

    // Shows a single notification for a document expiring soon.
    fun showExpiryNotification(context: Context, docId: String, title: String) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            requestCodeFor(docId),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val appName = AppConstants.appName(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shortcut_scan)
            .setContentTitle("$appName · Expiring soon")
            .setContentText("\"$title\" moves to Expiry Bin tomorrow.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(requestCodeFor(docId), notification)
        }
    }

    private fun buildPendingIntent(
        context: Context,
        reqCode: Int,
        docId: String,
        title: String
    ): PendingIntent {
        val intent = Intent(context, ExpiryReminderReceiver::class.java).apply {
            putExtra(EXTRA_DOC_ID, docId)
            putExtra(EXTRA_DOC_TITLE, title)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCodeFor(docId: String): Int =
        (docId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1)
}

/**
 * BroadcastReceiver triggered by AlarmManager when a Short-Term document nears expiration.
 */
class ExpiryReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = AppPreferences.load(context)
        if (!settings.expiryRemindersEnabled) return
        val docId = intent.getStringExtra(ExpiryReminderScheduler.EXTRA_DOC_ID).orEmpty()
        val title = intent.getStringExtra(ExpiryReminderScheduler.EXTRA_DOC_TITLE).orEmpty()
            .ifBlank { AppConstants.DEFAULT_DOC_PREFIX }
        if (docId.isNotBlank()) {
            ExpiryReminderScheduler.showExpiryNotification(context, docId, title)
        }
    }
}

//eng Restores scheduled Short-Term document expiry reminders automatically after a device reboot.
class ExpiryReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val settings = AppPreferences.load(context)
        if (!settings.expiryRemindersEnabled) return
        val docs = runCatching { ScanStorage.loadLibrary(context) }.getOrDefault(emptyList())
        ExpiryReminderScheduler.syncReminders(context, docs, enabled = true)
    }
}
