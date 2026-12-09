package com.egycloud.secureid.audit

import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.SecurityAuditEvent
import kotlinx.coroutines.flow.Flow

/**
 * Records and observes user-visible in-app security alerts & audit logs
 * (new logins, Passkey enrollment/revocation, TOTP/recovery code events, QR authorizations,
 * and identity review state transitions).
 */
class SecurityAuditManager(
    private val store: SecureIdStore,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    fun observeEvents(uid: String): Flow<List<SecurityAuditEvent>> = store.observeAuditEvents(uid)

    suspend fun logEvent(
        uid: String,
        eventType: String,
        category: String,
        titleAr: String,
        detailAr: String,
        severity: String = "INFO"
    ) {
        store.appendAuditEvent(
            SecurityAuditEvent(
                uid = uid,
                eventType = eventType,
                category = category,
                titleAr = titleAr,
                detailAr = detailAr,
                severity = severity,
                createdAtMs = nowProvider()
            )
        )
    }

    suspend fun purgeExpiredLogs(uid: String, retentionDays: Int): Int {
        val safeDays = retentionDays.coerceIn(7, 365)
        val cutoffMs = nowProvider() - safeDays * 24L * 3600L * 1000L
        return store.purgeOldAuditEvents(uid, cutoffMs)
    }
}
