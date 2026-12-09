package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Serializable
data class ContractExpiryReminder(
    val id: String,
    val contractId: String? = null,
    val spaceId: String? = null,
    val documentId: String? = null,
    val documentName: String,
    val expiryDateIso: String,
    val leadDays: Int = 7,
    val sourceSnippet: String? = null,
    val isEnabled: Boolean = true,
    val createdAtMs: Long = 0L,
    val lastNotifiedDateIso: String? = null
)

class ExpiryReminderRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _reminders = MutableStateFlow(loadReminders())
    val reminders: StateFlow<List<ContractExpiryReminder>> = _reminders.asStateFlow()

    fun getReminderById(reminderId: String): ContractExpiryReminder? {
        return _reminders.value.firstOrNull { it.id == reminderId }
    }

    fun upsertReminder(reminder: ContractExpiryReminder): ContractExpiryReminder {
        val normalized = reminder.copy(
            leadDays = reminder.leadDays.coerceIn(0, 180),
            documentName = reminder.documentName.trim().ifBlank { "مستند عقد" },
            expiryDateIso = reminder.expiryDateIso.trim(),
            createdAtMs = if (reminder.createdAtMs > 0L) reminder.createdAtMs else System.currentTimeMillis()
        )
        val updated = (_reminders.value.filterNot { it.id == normalized.id } + normalized)
            .sortedBy { it.expiryDateIso }
        persist(updated)
        return normalized
    }

    fun deleteReminder(reminderId: String) {
        val updated = _reminders.value.filterNot { it.id == reminderId }
        if (updated.size != _reminders.value.size) {
            persist(updated)
        }
    }

    fun markNotified(reminderId: String, dateIso: String = LocalDate.now().toString()) {
        val current = _reminders.value
        var changed = false
        val updated = current.map { item ->
            if (item.id == reminderId && item.lastNotifiedDateIso != dateIso) {
                changed = true
                item.copy(lastNotifiedDateIso = dateIso)
            } else {
                item
            }
        }
        if (changed) {
            persist(updated)
        }
    }

    fun upcomingReminders(referenceDate: LocalDate = LocalDate.now()): List<ContractExpiryReminder> {
        return _reminders.value
            .filter { item ->
                if (!item.isEnabled) return@filter false
                val expiry = runCatching { LocalDate.parse(item.expiryDateIso) }.getOrNull() ?: return@filter false
                ChronoUnit.DAYS.between(referenceDate, expiry) >= -7L
            }
            .sortedBy { it.expiryDateIso }
    }

    private fun loadReminders(): List<ContractExpiryReminder> {
        val raw = prefs.getString(KEY_REMINDERS_JSON, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<ContractExpiryReminder>>(raw)
                .sortedBy { it.expiryDateIso }
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<ContractExpiryReminder>) {
        _reminders.value = list
        runCatching {
            prefs.edit().putString(KEY_REMINDERS_JSON, json.encodeToString(list)).apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "etafaqna_expiry_reminders"
        private const val KEY_REMINDERS_JSON = "expiry_reminders_v1"

        fun buildReminderId(
            contractId: String? = null,
            spaceId: String? = null,
            documentId: String? = null
        ): String {
            val scopePrefix = when {
                !contractId.isNullOrBlank() -> "c_${contractId.trim()}"
                !spaceId.isNullOrBlank() -> "s_${spaceId.trim()}"
                else -> "g"
            }
            val docSuffix = documentId?.trim()?.takeIf { it.isNotBlank() } ?: "main"
            return "${scopePrefix}_${docSuffix}".take(120)
        }

        fun calculateTriggerDate(expiryDateIso: String, leadDays: Int): LocalDate? {
            return runCatching {
                LocalDate.parse(expiryDateIso.trim())
                    .minusDays(leadDays.coerceIn(0, 180).toLong())
            }.getOrNull()
        }

        fun calculateTriggerEpochMillis(
            expiryDateIso: String,
            leadDays: Int,
            zoneId: ZoneId = ZoneId.systemDefault(),
            reminderTime: LocalTime = LocalTime.of(9, 0)
        ): Long? {
            val triggerDate = calculateTriggerDate(expiryDateIso, leadDays) ?: return null
            return triggerDate.atTime(reminderTime).atZone(zoneId).toInstant().toEpochMilli()
        }

        fun shouldNotifyOnDate(
            reminder: ContractExpiryReminder,
            today: LocalDate = LocalDate.now()
        ): Boolean {
            if (!reminder.isEnabled) return false
            if (reminder.lastNotifiedDateIso == today.toString()) return false
            val expiryDate = runCatching { LocalDate.parse(reminder.expiryDateIso.trim()) }.getOrNull()
                ?: return false
            val daysUntilExpiry = ChronoUnit.DAYS.between(today, expiryDate)
            return daysUntilExpiry in -30L..reminder.leadDays.coerceIn(0, 180).toLong()
        }
    }
}
