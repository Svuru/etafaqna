package com.egycloud.secureid.session

import android.content.Context
import android.os.Build
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.SecurityAuditEvent
import com.egycloud.secureid.model.SecuritySession
import java.util.UUID

data class StrongAuthGrantBinding(
    val action: String? = null,
    val targetId: String? = null,
    val contractVersion: Long? = null,
    val snapshotHash: String? = null,
    val sessionId: String? = null,
    val challengeHash: String? = null
)

data class ServerStrongAuthGrant(
    val grantId: String,
    val authMethod: String,
    val expiresAtMs: Long,
    val credentialId: String? = null,
    val boundAction: String? = null,
    val boundTargetId: String? = null,
    val boundContractVersion: Long? = null,
    val boundSnapshotHash: String? = null,
    val boundSessionId: String? = null,
    val boundChallengeHash: String? = null
)

/**
 * Tracks current device session, checks fresh authentication windows for sensitive
 * actions, holds server-issued single-use Strong-Auth Grants (strictly separated from
 * local-only BiometricPrompt unlock flags), authorizes cross-device QR sessions, and
 * supports remote session revocation.
 */
class SessionSecurityManager(
    context: Context,
    private val store: SecureIdStore,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    companion object {
        private const val PREFS_NAME = "etafaqna_secure_id_session"
        private const val KEY_DEVICE_SESSION_ID = "device_session_id"
        private const val KEY_LAST_FRESH_AUTH_MS = "last_fresh_auth_ms"
        const val FRESH_AUTH_WINDOW_MS = 5 * 60 * 1000L // 5 minutes
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var pendingServerGrant: ServerStrongAuthGrant? = null

    val currentSessionId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_SESSION_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val created = "sess_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            prefs.edit().putString(KEY_DEVICE_SESSION_ID, created).apply()
            return created
        }

    fun currentDeviceLabel(): String {
        val brand = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return listOf(brand, model).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "Android Device" }
    }

    fun isFreshlyAuthenticated(maxAgeMs: Long = FRESH_AUTH_WINDOW_MS): Boolean {
        val last = prefs.getLong(KEY_LAST_FRESH_AUTH_MS, 0L)
        return last > 0L && (nowProvider() - last) <= maxAgeMs
    }

    /**
     * Marks ONLY local device UI vault unlock timestamp. Never creates or refreshes a
     * server-issued Strong-Auth Grant for sensitive remote operations.
     */
    fun markFreshAuthenticationCompleted() {
        prefs.edit().putLong(KEY_LAST_FRESH_AUTH_MS, nowProvider()).apply()
    }

    fun recordServerStrongAuthGrant(grant: ServerStrongAuthGrant) {
        if (grant.grantId.isBlank()) return
        pendingServerGrant = grant
        markFreshAuthenticationCompleted()
    }

    fun peekValidServerStrongAuthGrant(): ServerStrongAuthGrant? {
        val current = pendingServerGrant ?: return null
        if (current.grantId.isBlank() || current.expiresAtMs <= nowProvider()) {
            pendingServerGrant = null
            return null
        }
        return current
    }

    fun consumeServerStrongAuthGrant(): ServerStrongAuthGrant? {
        val valid = peekValidServerStrongAuthGrant()
        pendingServerGrant = null
        return valid
    }

    fun consumeMatchingServerStrongAuthGrant(
        expectedAction: String? = null,
        expectedTargetId: String? = null,
        expectedContractVersion: Long? = null,
        expectedSnapshotHash: String? = null,
        expectedChallengeHash: String? = null,
        allowRecoveryCode: Boolean = true
    ): ServerStrongAuthGrant? {
        val current = peekValidServerStrongAuthGrant() ?: return null
        if (!allowRecoveryCode && current.authMethod == "RECOVERY_CODE") {
            return null
        }
        val matchesScope =
            (expectedAction == null || current.boundAction == expectedAction) &&
            (expectedTargetId == null || current.boundTargetId == expectedTargetId) &&
            (expectedContractVersion == null || current.boundContractVersion == expectedContractVersion) &&
            (expectedSnapshotHash == null || current.boundSnapshotHash.equals(expectedSnapshotHash, ignoreCase = true)) &&
            (expectedChallengeHash == null || current.boundChallengeHash.equals(expectedChallengeHash, ignoreCase = true)) &&
            (current.boundSessionId == null || current.boundSessionId == currentSessionId)
        if (!matchesScope) return null
        pendingServerGrant = null
        return current
    }

    fun clearServerStrongAuthGrant() {
        pendingServerGrant = null
    }

    suspend fun registerOrHeartbeatCurrentSession(
        uid: String,
        authMethod: String = "GOOGLE_FIREBASE",
        isNewSignIn: Boolean = false
    ): SecuritySession {
        val now = nowProvider()
        val sessionId = currentSessionId
        val freshAt = prefs.getLong(KEY_LAST_FRESH_AUTH_MS, 0L).takeIf { it > 0L } ?: now
        val createdAtKey = "session_created_at_$sessionId"
        val createdAtMs = prefs.getLong(createdAtKey, 0L).takeIf { it > 0L } ?: now.also {
            prefs.edit().putLong(createdAtKey, it).apply()
        }
        if (isNewSignIn) {
            prefs.edit().putLong(KEY_LAST_FRESH_AUTH_MS, now).apply()
        }
        val session = SecuritySession(
            sessionId = sessionId,
            uid = uid,
            deviceLabel = currentDeviceLabel(),
            platform = "Android ${Build.VERSION.RELEASE}",
            authMethod = authMethod,
            active = true,
            isCurrentDevice = true,
            createdAtMs = createdAtMs,
            lastActiveAtMs = now,
            lastFreshAuthAtMs = freshAt
        )
        store.upsertSession(session)
        if (isNewSignIn) {
            store.appendAuditEvent(
                SecurityAuditEvent(
                    uid = uid,
                    eventType = "NEW_SESSION_LOGIN",
                    category = "ACCOUNT_AUTHENTICATION",
                    titleAr = "تسجيل دخول من جلسة نشطة",
                    detailAr = "تم فتح جلسة على ${session.deviceLabel}",
                    severity = "INFO",
                    createdAtMs = now
                )
            )
        }
        return session
    }

    suspend fun authorizeCrossDeviceSessionFromQr(
        uid: String,
        challenge: QrChallenge
    ) {
        val now = nowProvider()
        val targetId = "xdev_${challenge.challengeHash.take(12)}"
        val session = SecuritySession(
            sessionId = targetId,
            uid = uid,
            deviceLabel = "جلسة مفوّضة عبر QR (${challenge.issuerDisplayName.ifBlank { "جهاز آخر" }})",
            platform = "Cross-Device QR",
            authMethod = "QR_CROSS_DEVICE_AUTH",
            active = true,
            createdAtMs = now,
            lastActiveAtMs = now,
            lastFreshAuthAtMs = now
        )
        store.upsertSession(session)
        store.appendAuditEvent(
            SecurityAuditEvent(
                uid = uid,
                eventType = "CROSS_DEVICE_QR_AUTHORIZED",
                category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                titleAr = "تفويض جلسة على جهاز آخر عبر QR",
                detailAr = "تمت الموافقة الصريحة على جلسة الجهاز ($targetId)",
                severity = "ALERT",
                createdAtMs = now
            )
        )
    }

    suspend fun revokeSession(uid: String, sessionId: String, reason: String = "إلغاء يدوي من مركز الأمان") {
        val now = nowProvider()
        store.revokeSession(uid, sessionId, now, reason)
        store.appendAuditEvent(
            SecurityAuditEvent(
                uid = uid,
                eventType = "SESSION_REVOKED",
                category = "ACCOUNT_AUTHENTICATION",
                titleAr = "تم إنهاء جلسة عن بُعد",
                detailAr = "الجلسة: $sessionId · $reason",
                severity = "ALERT",
                createdAtMs = now
            )
        )
    }
}
