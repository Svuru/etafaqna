package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.data.ContractExpiryReminder
import com.example.data.ExpiryReminderRepository
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

object ExpiryReminderScheduler {

    fun scheduleReminder(context: Context, reminder: ContractExpiryReminder) {
        if (!reminder.isEnabled) {
            cancelReminder(context, reminder.id)
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildPendingIntent(context, reminder) ?: return

        val nowMillis = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val configuredTrigger = ExpiryReminderRepository.calculateTriggerEpochMillis(
            expiryDateIso = reminder.expiryDateIso,
            leadDays = reminder.leadDays,
            zoneId = zone
        ) ?: return

        val expiryDate = runCatching { LocalDate.parse(reminder.expiryDateIso.trim()) }.getOrNull() ?: return
        val expiryMorningMillis = expiryDate
            .atTime(LocalTime.of(9, 0))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

        val scheduledAtMillis = when {
            configuredTrigger > nowMillis + 5_000L -> configuredTrigger
            expiryMorningMillis > nowMillis + 5_000L -> expiryMorningMillis
            else -> return
        }

        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                scheduledAtMillis,
                pendingIntent
            )
        }
    }

    fun cancelReminder(context: Context, reminderId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(context, ExpiryReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ("expiry_" + reminderId).hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager?.cancel(pendingIntent)
            pendingIntent.cancel()
        }
        runCatching {
            NotificationManagerCompat.from(context).cancel(("expiry_" + reminderId).hashCode())
        }
    }

    private fun buildPendingIntent(
        context: Context,
        reminder: ContractExpiryReminder
    ): PendingIntent? {
        val intent = Intent(context, ExpiryReminderReceiver::class.java).apply {
            putExtra(ExpiryReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(ExpiryReminderReceiver.EXTRA_DOCUMENT_NAME, reminder.documentName)
            putExtra(ExpiryReminderReceiver.EXTRA_EXPIRY_DATE_ISO, reminder.expiryDateIso)
            putExtra(ExpiryReminderReceiver.EXTRA_CONTRACT_ID, reminder.contractId)
            putExtra(ExpiryReminderReceiver.EXTRA_SPACE_ID, reminder.spaceId)
            putExtra(ExpiryReminderReceiver.EXTRA_DOCUMENT_ID, reminder.documentId)
            putExtra(ExpiryReminderReceiver.EXTRA_LEAD_DAYS, reminder.leadDays)
            putExtra(ExpiryReminderReceiver.EXTRA_SOURCE_SNIPPET, reminder.sourceSnippet)
        }
        return PendingIntent.getBroadcast(
            context,
            ("expiry_" + reminder.id).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
