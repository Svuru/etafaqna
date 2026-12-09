package com.egycloud.secureid.qr

import android.net.Uri
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.QrChallengeStatus
import com.egycloud.secureid.model.QrConsumeValidationResult
import com.egycloud.secureid.model.QrPayload
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Dynamic Cryptographic QR Challenge Engine supporting all 7 Secure ID QR purposes:
 * - CSPRNG >= 128-bit unpredictable tokens
 * - Stores ONLY SHA-256(token) in Firestore / Server KV (never plaintext token)
 * - Short 120-second default live TTL (revocable longer TTL for AGREEMENT_AUTHENTICITY)
 * - ZERO PII or secrets in QR payloads
 * - Strict cross-purpose rejection + single-use atomic consumption
 * - Fails closed on Worker RP errors whenever `rpClient?.isConfigured == true`
 */
class QrChallengeEngine(
    private val store: SecureIdStore?,
    private val rpBaseUrl: String = "",
    private val rpClient: PasskeyRpClient? = null,
    private val secureRandom: SecureRandom = SecureRandom(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val idTokenProvider: (suspend () -> String?)? = null
) {

    companion object {
        const val DEFAULT_LIVE_TTL_SECONDS = 120L
        private const val TOKEN_BYTES = 20 // 160 bits CSPRNG > 128 bits
    }

    private val cleanRpBaseUrl: String
        get() = rpBaseUrl.trim().trimEnd('/')

    private val rpHost: String
        get() = cleanRpBaseUrl.takeIf { it.startsWith("https://") }?.let {
            runCatching { URI(it).host.orEmpty().lowercase() }.getOrDefault("")
        }.orEmpty()

    private suspend fun requireFirebaseIdToken(): String {
        val custom = idTokenProvider?.invoke()?.takeIf { it.isNotBlank() }
        if (custom != null) return custom
        return runCatching {
            Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("يلزم تسجيل الدخول بحساب Google أولًا.")
    }

    fun generateRandomToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun hashToken(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(token.trim().toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun buildChallengePayloadUri(
        purpose: QrChallengePurpose,
        token: String,
        authenticityRefCode: String? = null
    ): String {
        return if (purpose == QrChallengePurpose.AGREEMENT_AUTHENTICITY && !authenticityRefCode.isNullOrBlank()) {
            if (cleanRpBaseUrl.startsWith("https://")) {
                "$cleanRpBaseUrl/verify?ref=${Uri.encode(authenticityRefCode)}&t=${Uri.encode(token)}"
            } else {
                "etafaqna://verify?ref=${Uri.encode(authenticityRefCode)}&t=${Uri.encode(token)}"
            }
        } else {
            "etafaqna://qr?p=${Uri.encode(purpose.wireValue)}&t=${Uri.encode(token)}"
        }
    }

    fun parseQrString(rawText: String): QrPayload? {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return null
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        val isRecognizedHttpsHost = scheme == "https" && rpHost.isNotEmpty() && host == rpHost

        return when {
            scheme == "etafaqna" && host == "qr" -> {
                val p = QrChallengePurpose.fromWire(uri.getQueryParameter("p")) ?: return null
                val t = uri.getQueryParameter("t")?.takeIf { it.isNotBlank() } ?: return null
                QrPayload(
                    purpose = p,
                    token = t,
                    challengeHash = hashToken(t),
                    rawUri = trimmed
                )
            }
            (isRecognizedHttpsHost && path.startsWith("/verify")) ||
                (scheme == "etafaqna" && host == "verify") -> {
                val ref = uri.getQueryParameter("ref")?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
                    ?: return null
                val t = uri.getQueryParameter("t")?.trim().orEmpty()
                QrPayload(
                    purpose = QrChallengePurpose.AGREEMENT_AUTHENTICITY,
                    token = t,
                    challengeHash = if (t.isNotBlank()) hashToken(t) else "",
                    authenticityRefCode = ref,
                    rawUri = trimmed
                )
            }
            else -> null
        }
    }

    /**
     * Pure local challenge builder (useful for unit tests and optimistic rendering before save).
     */
    fun buildChallenge(
        purpose: QrChallengePurpose,
        issuerUid: String,
        issuerDisplayName: String,
        targetContractId: String? = null,
        targetSessionId: String? = null,
        targetInviteCode: String? = null,
        agreementSnapshotHash: String? = null,
        agreementVersion: Long? = null,
        authenticityRefCode: String? = null,
        ttlSeconds: Long = purpose.defaultTtlSeconds
    ): QrChallenge {
        val now = nowProvider()
        val token = generateRandomToken()
        val hash = hashToken(token)
        return QrChallenge(
            challengeHash = hash,
            tokenForCreatorQrOnly = token,
            purpose = purpose.wireValue,
            issuerUid = issuerUid,
            issuerDisplayName = issuerDisplayName,
            targetContractId = targetContractId,
            targetSessionId = targetSessionId,
            targetInviteCode = targetInviteCode,
            agreementSnapshotHash = agreementSnapshotHash,
            agreementVersion = agreementVersion,
            authenticityRefCode = authenticityRefCode,
            status = QrChallengeStatus.ACTIVE.wireValue,
            createdAtMs = now,
            expiresAtMs = now + (ttlSeconds * 1000L)
        )
    }

    private fun requireConfiguredRp(): PasskeyRpClient {
        val client = rpClient
        if (client == null || !client.isConfigured) {
            throw IllegalStateException("يتطلب رمز QR الموثق خادم Egy Cloud Secure ID (SECURE_ID_RP_BASE_URL غير مهيأ).")
        }
        return client
    }

    suspend fun createAndPersistChallenge(
        purpose: QrChallengePurpose,
        issuerUid: String,
        issuerDisplayName: String,
        targetContractId: String? = null,
        targetSessionId: String? = null,
        targetInviteCode: String? = null,
        agreementSnapshotHash: String? = null,
        agreementVersion: Long? = null,
        authenticityRefCode: String? = null,
        ttlSeconds: Long = purpose.defaultTtlSeconds
    ): QrChallenge {
        val client = requireConfiguredRp()
        val idToken = requireFirebaseIdToken()
        val remote = client.createQrChallenge(
            firebaseIdToken = idToken,
            purpose = purpose.wireValue,
            targetContractId = targetContractId,
            targetSessionId = targetSessionId,
            agreementSnapshotHash = agreementSnapshotHash,
            agreementVersion = agreementVersion,
            ttlSeconds = ttlSeconds
        ).getOrThrow()
        return QrChallenge(
            challengeHash = remote.challengeHash,
            tokenForCreatorQrOnly = remote.token,
            purpose = remote.purpose,
            issuerUid = issuerUid,
            issuerDisplayName = issuerDisplayName,
            targetContractId = targetContractId,
            targetSessionId = targetSessionId,
            targetInviteCode = targetInviteCode,
            agreementSnapshotHash = agreementSnapshotHash,
            agreementVersion = agreementVersion,
            authenticityRefCode = authenticityRefCode,
            status = QrChallengeStatus.ACTIVE.wireValue,
            createdAtMs = nowProvider(),
            expiresAtMs = remote.expiresAtMs
        )
    }

    suspend fun inspectScannedQr(rawText: String): QrConsumeValidationResult {
        val payload = parseQrString(rawText)
            ?: return QrConsumeValidationResult.Invalid("INVALID_FORMAT", "رمز QR غير مدعوم أو تنسيقه غير صالح.")
        if (payload.purpose == QrChallengePurpose.AGREEMENT_AUTHENTICITY && !payload.authenticityRefCode.isNullOrBlank()) {
            // Authenticity QR can be checked directly against public authenticity registry without consuming
            return QrConsumeValidationResult.Valid(
                challenge = QrChallenge(
                    challengeHash = payload.challengeHash,
                    purpose = QrChallengePurpose.AGREEMENT_AUTHENTICITY.wireValue,
                    authenticityRefCode = payload.authenticityRefCode,
                    status = QrChallengeStatus.ACTIVE.wireValue,
                    expiresAtMs = Long.MAX_VALUE
                ),
                payload = payload
            )
        }
        if (rpClient?.isConfigured != true) {
            return QrConsumeValidationResult.Invalid(
                "RP_UNCONFIGURED",
                "يتطلب استهلاك تحديات QR خادم Egy Cloud Secure ID الموثق (SECURE_ID_RP_BASE_URL غير مهيأ)."
            )
        }
        // Authoritative state & single-use verification happens server-side on /v1/qr/challenges/consume
        return QrConsumeValidationResult.Valid(
            challenge = QrChallenge(
                challengeHash = payload.challengeHash,
                purpose = payload.purpose.wireValue,
                status = QrChallengeStatus.ACTIVE.wireValue,
                expiresAtMs = nowProvider() + DEFAULT_LIVE_TTL_SECONDS * 1000L
            ),
            payload = payload
        )
    }

    fun validateChallengeLocally(
        challenge: QrChallenge,
        payload: QrPayload,
        expectedPurpose: QrChallengePurpose? = null
    ): QrConsumeValidationResult {
        val now = nowProvider()
        if (expectedPurpose != null && challenge.purpose != expectedPurpose.wireValue) {
            return QrConsumeValidationResult.Invalid("PURPOSE_MISMATCH", "نوع رمز QR لا يطابق العملية المطلوبة.")
        }
        if (challenge.purpose != payload.purpose.wireValue) {
            return QrConsumeValidationResult.Invalid("PURPOSE_MISMATCH", "غرض رمز QR لا يطابق السجل الموثق.")
        }
        if (challenge.status == QrChallengeStatus.CONSUMED.wireValue) {
            return QrConsumeValidationResult.Invalid("ALREADY_CONSUMED", "تم استخدام رمز QR هذا بالفعل ولا يمكن إعادة استخدامه.")
        }
        if (challenge.status == QrChallengeStatus.REVOKED.wireValue) {
            return QrConsumeValidationResult.Invalid("REVOKED", "تم إلغاء صلاحية رمز QR هذا.")
        }
        if (challenge.status != QrChallengeStatus.ACTIVE.wireValue || challenge.isExpiredAt(now)) {
            return QrConsumeValidationResult.Invalid("EXPIRED", "انتهت صلاحية رمز QR. اطلب إنشاء رمز جديد.")
        }
        return QrConsumeValidationResult.Valid(challenge, payload)
    }

    suspend fun consumeChallenge(
        payload: QrPayload,
        consumerUid: String,
        expectedPurpose: QrChallengePurpose = payload.purpose,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ): Result<QrChallenge> = runCatching {
        val client = requireConfiguredRp()
        val grantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
        if (expectedPurpose.requiresFreshAuthToConsume) {
            check(grantId != null) {
                "يتطلب هذا الإجراء الحساس تصريح مصادقة قوي من الخادم (Passkey أو TOTP)."
            }
        }
        val idToken = requireFirebaseIdToken()
        val remote = client.consumeQrChallenge(
            firebaseIdToken = idToken,
            token = payload.token,
            expectedPurpose = expectedPurpose.wireValue,
            strongAuthGrantId = grantId,
            sessionId = sessionId
        ).getOrThrow()
        QrChallenge(
            challengeHash = remote.challengeHash.ifBlank { payload.challengeHash },
            purpose = remote.purpose,
            issuerUid = remote.issuerUid,
            targetContractId = remote.targetContractId,
            targetSessionId = remote.targetSessionId,
            agreementSnapshotHash = remote.agreementSnapshotHash,
            agreementVersion = remote.agreementVersion,
            status = QrChallengeStatus.CONSUMED.wireValue,
            expiresAtMs = remote.expiresAtMs,
            consumedAtMs = nowProvider(),
            consumedByUid = consumerUid
        )
    }

    suspend fun revokeChallenge(challengeHash: String) {
        val client = requireConfiguredRp()
        val idToken = requireFirebaseIdToken()
        client.revokeQrChallenge(idToken, challengeHash).getOrThrow()
    }

    fun remainingSeconds(challenge: QrChallenge): Int {
        val diff = ((challenge.expiresAtMs - nowProvider()) / 1000L).toInt()
        return diff.coerceAtLeast(0)
    }
}
