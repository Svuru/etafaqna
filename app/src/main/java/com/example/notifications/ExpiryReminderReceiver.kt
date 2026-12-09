package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.EtafaqnaApp
import com.example.data.ContractExpiryReminder

class ExpiryReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID)?.takeIf { it.isNotBlank() } ?: return
        val app = context.applicationContext as? EtafaqnaApp
        val repo = app?.expiryReminderRepository
        val stored = repo?.getReminderById(reminderId)

        val reminder = stored ?: run {
            val documentName = intent.getStringExtra(EXTRA_DOCUMENT_NAME) ?: return
            val expiryDateIso = intent.getStringExtra(EXTRA_EXPIRY_DATE_ISO) ?: return
            ContractExpiryReminder(
                id = reminderId,
                contractId = intent.getStringExtra(EXTRA_CONTRACT_ID),
                spaceId = intent.getStringExtra(EXTRA_SPACE_ID),
                documentId = intent.getStringExtra(EXTRA_DOCUMENT_ID),
                documentName = documentName,
                expiryDateIso = expiryDateIso,
                leadDays = intent.getIntExtra(EXTRA_LEAD_DAYS, 7),
                sourceSnippet = intent.getStringExtra(EXTRA_SOURCE_SNIPPET),
                isEnabled = true
            )
        }

        if (!reminder.isEnabled) return
        if (ReminderHelper.postExpiryReminderNotification(context, reminder)) {
            repo?.markNotified(reminder.id)
        }
    }

    companion object {
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_DOCUMENT_NAME = "extra_document_name"
        const val EXTRA_EXPIRY_DATE_ISO = "extra_expiry_date_iso"
        const val EXTRA_CONTRACT_ID = "extra_contract_id"
        const val EXTRA_SPACE_ID = "extra_space_id"
        const val EXTRA_DOCUMENT_ID = "extra_document_id"
        const val EXTRA_LEAD_DAYS = "extra_lead_days"
        const val EXTRA_SOURCE_SNIPPET = "extra_source_snippet"
    }
}
