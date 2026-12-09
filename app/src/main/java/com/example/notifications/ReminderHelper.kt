package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ContractExpiryReminder
import com.example.data.ContractRecord
import com.example.data.ContractStatus
import com.example.data.ExpiryReminderRepository
import com.example.data.InviteLookup
import com.example.data.PaymentMemo
import com.example.data.PaymentMemoStatus
import com.example.data.SpacePaymentReminder
import com.example.util.AgreementFormatters
import java.time.LocalDate

data class SharedDueReminderCandidate(
    val spaceId: String,
    val contractId: String?,
    val title: String,
    val dueDate: String,
    val amount: Double?,
    val currency: String,
    val message: String,
    val reminderDocId: String
)

object ReminderHelper {
    private const val CHANNEL_ID = "etafaqna_due_reminders"
    private const val PAYMENT_CHANNEL_ID = "etafaqna_payment_reminders"
    private const val INVITE_CHANNEL_ID = "etafaqna_incoming_invites"
    private const val EXPIRY_CHANNEL_ID = "etafaqna_expiry_reminders"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تذكيرات المواعيد",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "تنبيهات محلية لمواعيد العقود والكمبيالات القريبة أو المتأخرة"
            }
            manager.createNotificationChannel(channel)
        }
        if (manager.getNotificationChannel(PAYMENT_CHANNEL_ID) == null) {
            val paymentChannel = NotificationChannel(
                PAYMENT_CHANNEL_ID,
                "تذكيرات الدفع المشتركة",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "إشعارات تلقائية ومشتركة لطرفي المساحة عند اقتراب أو حلول مواعيد السداد"
            }
            manager.createNotificationChannel(paymentChannel)
        }
        if (manager.getNotificationChannel(INVITE_CHANNEL_ID) == null) {
            val inviteChannel = NotificationChannel(
                INVITE_CHANNEL_ID,
                "دعوات العقود الواردة",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "إشعارات فورية عند إرسال دعوة عقد جديد إلى بريدك أو رقم هاتفك"
            }
            manager.createNotificationChannel(inviteChannel)
        }
        if (manager.getNotificationChannel(EXPIRY_CHANNEL_ID) == null) {
            val expiryChannel = NotificationChannel(
                EXPIRY_CHANNEL_ID,
                "تذكيرات انتهاء العقود",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تنبيهات قبل انتهاء صلاحية العقود والمستندات المستخرجة عبر المسح الضوئي"
            }
            manager.createNotificationChannel(expiryChannel)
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

    fun checkAndPostDueReminders(
        context: Context,
        contracts: List<ContractRecord>,
        paymentMemos: List<PaymentMemo> = emptyList(),
        leadDays: Int = 3
    ): List<SharedDueReminderCandidate> {
        val prefs = context.applicationContext.getSharedPreferences("etafaqna_prefs", Context.MODE_PRIVATE)
        val todayKey = LocalDate.now().toString()
        val canNotify = hasNotificationPermission(context)
        if (canNotify) ensureChannel(context)

        val candidates = mutableListOf<SharedDueReminderCandidate>()

        contracts.forEach { item ->
            if (item.statusEnum == ContractStatus.COMPLETED) return@forEach
            val due = item.dueDate?.takeIf { it.isNotBlank() } ?: return@forEach
            val delta = AgreementFormatters.dayDelta(due) ?: return@forEach
            if (delta > leadDays.toLong()) return@forEach

            val whenLabel = when {
                delta < 0L -> "موعد السداد متأخر (${-delta} يوم)"
                delta == 0L -> "موعد السداد مستحق اليوم"
                delta == 1L -> "موعد السداد غدًا"
                else -> "متبقي $delta أيام على موعد السداد"
            }
            val amountLabel = item.amount?.let { " · ${AgreementFormatters.formatAmount(it)} ${item.currency}" }.orEmpty()
            val message = "$whenLabel$amountLabel"

            val spaceId = item.spaceId?.takeIf { it.isNotBlank() }
            if (spaceId != null && item.memberUids.size == 2) {
                val safeContractId = item.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(60)
                if (safeContractId.isNotEmpty()) {
                    candidates += SharedDueReminderCandidate(
                        spaceId = spaceId,
                        contractId = item.id,
                        title = item.title,
                        dueDate = due,
                        amount = item.amount,
                        currency = item.currency,
                        message = message,
                        reminderDocId = "auto_${safeContractId}_$todayKey".take(120)
                    )
                }
            }

            if (canNotify) {
                val prefKey = "notified:$todayKey:${item.id}"
                if (!prefs.getBoolean(prefKey, false)) {
                    val body = if (item.invitedPartyName.isNotBlank()) {
                        "$message · مع ${item.invitedPartyName}"
                    } else {
                        message
                    }
                    val targetUri = Uri.parse("etafaqna://contract?id=${item.id}")
                    val intent = Intent(Intent.ACTION_VIEW, targetUri, context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val pendingIntent = PendingIntent.getActivity(
                        context,
                        ("contract_" + item.id).hashCode(),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val channel = if (spaceId != null) PAYMENT_CHANNEL_ID else CHANNEL_ID
                    val priority = if (spaceId != null) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT

                    val notification = NotificationCompat.Builder(context, channel)
                        .setSmallIcon(R.mipmap.ic_launcher_round)
                        .setContentTitle("تذكير سداد: ${item.title}")
                        .setContentText(body)
                        .setPriority(priority)
                        .setContentIntent(pendingIntent)
                        .setAutoCancel(true)
                        .build()

                    try {
                        NotificationManagerCompat.from(context)
                            .notify(item.id.hashCode(), notification)
                        prefs.edit().putBoolean(prefKey, true).apply()
                    } catch (_: SecurityException) {
                    }
                }
            }
        }

        paymentMemos.forEach { memo ->
            if (memo.statusEnum == PaymentMemoStatus.PAID) return@forEach
            val due = memo.dueDate?.takeIf { it.isNotBlank() } ?: return@forEach
            val delta = AgreementFormatters.dayDelta(due) ?: return@forEach
            if (delta > leadDays.toLong()) return@forEach

            val whenLabel = when {
                delta < 0L -> "قسط متأخر (${-delta} يوم)"
                delta == 0L -> "قسط مستحق اليوم"
                delta == 1L -> "قسط مستحق غدًا"
                else -> "قسط مستحق خلال $delta أيام"
            }
            val message = "$whenLabel · ${AgreementFormatters.formatAmount(memo.amount)} ${memo.currency}"
            val safeMemoId = memo.id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(60)
            if (memo.spaceId.isNotBlank() && memo.memberUids.size == 2 && safeMemoId.isNotEmpty()) {
                candidates += SharedDueReminderCandidate(
                    spaceId = memo.spaceId,
                    contractId = memo.linkedContractId,
                    title = memo.title,
                    dueDate = due,
                    amount = memo.amount,
                    currency = memo.currency,
                    message = message,
                    reminderDocId = "auto_memo_${safeMemoId}_$todayKey".take(120)
                )
            }

            if (canNotify) {
                val prefKey = "notified_memo:$todayKey:${memo.id}"
                if (!prefs.getBoolean(prefKey, false)) {
                    val targetUri = Uri.parse("etafaqna://space?id=${memo.spaceId}")
                    val intent = Intent(Intent.ACTION_VIEW, targetUri, context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val pendingIntent = PendingIntent.getActivity(
                        context,
                        ("memo_" + memo.id).hashCode(),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val notification = NotificationCompat.Builder(context, PAYMENT_CHANNEL_ID)
                        .setSmallIcon(R.mipmap.ic_launcher_round)
                        .setContentTitle("تذكير مذكرة دفع: ${memo.title}")
                        .setContentText("$message · المُكلّف: ${memo.payerName}")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setContentIntent(pendingIntent)
                        .setAutoCancel(true)
                        .build()
                    try {
                        NotificationManagerCompat.from(context)
                            .notify(("memo_" + memo.id).hashCode(), notification)
                        prefs.edit().putBoolean(prefKey, true).apply()
                    } catch (_: SecurityException) {
                    }
                }
            }
        }

        return candidates
    }

    fun notifyBilateralPaymentReminders(
        context: Context,
        reminders: List<SpacePaymentReminder>,
        currentUserId: String
    ) {
        if (!hasNotificationPermission(context) || reminders.isEmpty()) return
        ensureChannel(context)

        val prefs = context.applicationContext.getSharedPreferences("etafaqna_prefs", Context.MODE_PRIVATE)
        reminders.forEach { reminder ->
            val prefKey = "notified_bilateral:${reminder.id}"
            if (prefs.getBoolean(prefKey, false)) return@forEach

            val targetUri = if (!reminder.contractId.isNullOrBlank()) {
                Uri.parse("etafaqna://contract?id=${reminder.contractId}")
            } else {
                Uri.parse("etafaqna://space?id=${reminder.spaceId}")
            }
            val intent = Intent(Intent.ACTION_VIEW, targetUri, context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                ("bilateral_" + reminder.id).hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (reminder.reminderType == "MANUAL_NUDGE" && reminder.triggeredByUid != currentUserId) {
                "تذكير دفع من ${reminder.triggeredByName}"
            } else {
                "تذكير دفع مشترك: ${reminder.contractTitle}"
            }
            val body = if (reminder.reminderType == "MANUAL_NUDGE" && reminder.triggeredByUid != currentUserId) {
                "«${reminder.contractTitle}» · ${reminder.message}"
            } else {
                reminder.message
            }

            val notification = NotificationCompat.Builder(context, PAYMENT_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            try {
                NotificationManagerCompat.from(context)
                    .notify(("bilateral_" + reminder.id).hashCode(), notification)
                prefs.edit().putBoolean(prefKey, true).apply()
            } catch (_: SecurityException) {
            }
        }
    }

    fun notifyIncomingInvites(context: Context, invites: List<InviteLookup>) {
        if (!hasNotificationPermission(context) || invites.isEmpty()) return
        ensureChannel(context)

        val prefs = context.applicationContext.getSharedPreferences("etafaqna_prefs", Context.MODE_PRIVATE)
        invites.forEach { invite ->
            val prefKey = "notified_invite:${invite.inviteCode}"
            if (prefs.getBoolean(prefKey, false)) return@forEach

            val joinUri = Uri.parse("etafaqna://join?code=${invite.inviteCode}")
            val intent = Intent(Intent.ACTION_VIEW, joinUri, context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                invite.inviteCode.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, INVITE_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle("دعوة عقد جديدة من ${invite.creatorName}")
                .setContentText("«${invite.contractTitle}» — اضغط للانضمام والتوقيع")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            try {
                NotificationManagerCompat.from(context)
                    .notify(("invite_" + invite.inviteCode).hashCode(), notification)
                prefs.edit().putBoolean(prefKey, true).apply()
            } catch (_: SecurityException) {
            }
        }
    }

    fun postExpiryReminderNotification(
        context: Context,
        reminder: ContractExpiryReminder
    ): Boolean {
        if (!hasNotificationPermission(context) || !reminder.isEnabled) return false
        ensureChannel(context)

        val delta = AgreementFormatters.dayDelta(reminder.expiryDateIso)
        val formattedDate = AgreementFormatters.formatDate(reminder.expiryDateIso)
            .ifBlank { reminder.expiryDateIso }
        val statusText = when {
            delta == null -> "ينتهي في $formattedDate"
            delta < 0L -> "انتهى العقد منذ ${-delta} يوم ($formattedDate)"
            delta == 0L -> "ينتهي العقد اليوم ($formattedDate)"
            delta == 1L -> "ينتهي العقد غدًا ($formattedDate)"
            else -> "متبقي $delta يومًا على انتهاء العقد ($formattedDate)"
        }
        val body = buildString {
            append(statusText)
            reminder.sourceSnippet?.takeIf { it.isNotBlank() }?.let { snippet ->
                append(" · من النص: ")
                append(snippet.take(70))
            }
        }

        val targetUri = when {
            !reminder.contractId.isNullOrBlank() ->
                Uri.parse("etafaqna://contract?id=${reminder.contractId}")
            !reminder.spaceId.isNullOrBlank() ->
                Uri.parse("etafaqna://space?id=${reminder.spaceId}")
            else -> null
        }
        val intent = if (targetUri != null) {
            Intent(Intent.ACTION_VIEW, targetUri, context, MainActivity::class.java)
        } else {
            Intent(context, MainActivity::class.java)
        }.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val notificationId = ("expiry_" + reminder.id).hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, EXPIRY_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("تذكير انتهاء عقد: ${reminder.documentName}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun checkAndPostExpiryReminders(
        context: Context,
        reminders: List<ContractExpiryReminder>,
        today: LocalDate = LocalDate.now(),
        onMarkNotified: (String, String) -> Unit = { _, _ -> }
    ): Int {
        if (reminders.isEmpty() || !hasNotificationPermission(context)) return 0
        val todayIso = today.toString()
        var postedCount = 0
        reminders.forEach { reminder ->
            if (ExpiryReminderRepository.shouldNotifyOnDate(reminder, today)) {
                if (postExpiryReminderNotification(context, reminder)) {
                    onMarkNotified(reminder.id, todayIso)
                    postedCount++
                }
            }
        }
        return postedCount
    }
}
