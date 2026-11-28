package com.example.notifications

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
import com.example.data.AgreementRepository
import com.example.util.AgreementFormatters
import java.time.LocalDate

object ReminderHelper {
    private const val CHANNEL_ID = "etafaqna_due_reminders"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تذكيرات المواعيد",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "تنبيهات محلية لمواعيد الاتفاقات القريبة أو المتأخرة"
            }
            manager.createNotificationChannel(channel)
        }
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

    suspend fun checkAndPostDueReminders(context: Context, repository: AgreementRepository) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val todayKey = LocalDate.now().toString()
        val pending = repository.getPendingWithDueDates()
        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        pending.forEach { item ->
            val delta = AgreementFormatters.dayDelta(item.dueDate) ?: return@forEach
            if (delta > 1L) return@forEach
            if (repository.hasNotifiedToday(todayKey, item.id)) return@forEach

            val whenLabel = when {
                delta < 0L -> "موعده فات"
                delta == 0L -> "ميعاده النهارده"
                else -> "ميعاده بكرة"
            }
            val body = if (item.person.isNotBlank()) {
                "$whenLabel · مع ${item.person}"
            } else {
                whenLabel
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle("تذكير: ${item.title}")
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(openAppIntent)
                .setAutoCancel(true)
                .build()

            try {
                NotificationManagerCompat.from(context)
                    .notify(item.id.hashCode(), notification)
                repository.markNotifiedToday(todayKey, item.id)
            } catch (_: SecurityException) {
                // Permission revoked mid-flight
            }
        }
    }
}
