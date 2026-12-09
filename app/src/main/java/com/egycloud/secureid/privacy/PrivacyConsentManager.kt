package com.egycloud.secureid.privacy

import android.content.Context
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.PrivacyConsentState

/**
 * Manages privacy consent disclosure and audit log retention policies for Egy Cloud Secure ID.
 */
class PrivacyConsentManager(
    context: Context,
    private val store: SecureIdStore,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    companion object {
        private const val PREFS_NAME = "etafaqna_secure_id_privacy"
        private const val KEY_ACCEPTED = "consent_accepted"
        private const val KEY_VERSION = "consent_version"
        private const val KEY_ACCEPTED_AT = "consent_accepted_at"
        private const val KEY_RETENTION_DAYS = "retention_days"
        const val CURRENT_CONSENT_VERSION = "2026.1"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadLocalConsent(): PrivacyConsentState {
        return PrivacyConsentState(
            consentAccepted = prefs.getBoolean(KEY_ACCEPTED, false),
            consentVersion = prefs.getString(KEY_VERSION, CURRENT_CONSENT_VERSION) ?: CURRENT_CONSENT_VERSION,
            acceptedAtMs = prefs.getLong(KEY_ACCEPTED_AT, 0L),
            retentionDays = prefs.getInt(KEY_RETENTION_DAYS, 90)
        )
    }

    suspend fun acceptConsent(uid: String, retentionDays: Int = loadLocalConsent().retentionDays): PrivacyConsentState {
        val now = nowProvider()
        val safeDays = retentionDays.coerceIn(30, 365)
        prefs.edit()
            .putBoolean(KEY_ACCEPTED, true)
            .putString(KEY_VERSION, CURRENT_CONSENT_VERSION)
            .putLong(KEY_ACCEPTED_AT, now)
            .putInt(KEY_RETENTION_DAYS, safeDays)
            .apply()
        val state = PrivacyConsentState(
            consentAccepted = true,
            consentVersion = CURRENT_CONSENT_VERSION,
            acceptedAtMs = now,
            retentionDays = safeDays
        )
        store.savePrivacyConsent(uid, state)
        return state
    }

    suspend fun updateRetentionDays(uid: String, retentionDays: Int): PrivacyConsentState {
        val safeDays = retentionDays.coerceIn(30, 365)
        val current = loadLocalConsent().copy(retentionDays = safeDays)
        prefs.edit().putInt(KEY_RETENTION_DAYS, safeDays).apply()
        store.savePrivacyConsent(uid, current)
        return current
    }
}
