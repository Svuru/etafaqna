package com.egycloud.secureid.passkey

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricPrompt
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import android.security.keystore.KeyInfo
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AuthenticityVerdict
import com.egycloud.secureid.model.AuthenticityVerificationReport
import com.egycloud.secureid.model.HardwareKeyBacking
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PasskeyMode
import com.egycloud.secureid.session.StrongAuthGrantBinding
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID

data class ServerTotpSetupResult(
    val otpauthUri: String,
    val manualSecret: String,
    val issuer: String,
    val accountLabel: String
)

data class ServerIdentityResult(
    val verificationStatus: String,
    val verificationIdHash: String? = null,
    val identityDocType: String? = null,
    val identityReviewNote: String? = null,
    val duplicateDetected: Boolean = false,
    val verifiedAtMs: Long? = null
)

data class ServerApproveResult(
    val approved: Boolean,
    val authoritativeHash: String,
    val version: Long,
    val activeApprovalCount: Long
)

data class ServerSignResult(
    val signed: Boolean,
    val contractStatus: String,
    val signatureCount: Long,
    val approvalCount: Long,
    val authoritativeHash: String,
    val refCode: String,
    val verificationStatus: String,
    val signedAtMs: Long
)

data class ServerQrChallengeResult(
    val challengeHash: String,
    val token: String = "",
    val expiresAtMs: Long,
    val purpose: String,
    val issuerUid: String = "",
    val targetContractId: String? = null,
    val targetSessionId: String? = null,
    val agreementSnapshotHash: String? = null,
    val agreementVersion: Long? = null
)

data class ServerStrongAuthResult(
    val strongAuthGrantId: String,
    val authMethod: String,
    val expiresAtMs: Long,
    val credentialId: String? = null,
    val remainingCount: Int? = null
)

data class ServerFactorResetResult(
    val reset: Boolean,
    val revokedCredentialCount: Int,
    val totpDisabled: Boolean,
    val remainingRecoveryCount: Int,
    val recoveryHoldUntilMs: Long
)

data class ServerContractJoinResult(
    val contractId: String,
    val alreadyMember: Boolean
)

interface PasskeyRpClient {
    val isConfigured: Boolean
    val relyingPartyId: String
    suspend fun fetchRegistrationOptions(firebaseIdToken: String, label: String): Result<String>
    suspend fun fetchRegistrationOptions(
        firebaseIdToken: String,
        label: String,
        strongAuthGrantId: String?,
        sessionId: String? = null
    ): Result<String> = fetchRegistrationOptions(firebaseIdToken, label)

    suspend fun verifyRegistration(
        firebaseIdToken: String,
        registrationResponseJson: String,
        label: String
    ): Result<PasskeyCredentialRecord>
    suspend fun verifyRegistration(
        firebaseIdToken: String,
        registrationResponseJson: String,
        label: String,
        strongAuthGrantId: String?,
        sessionId: String? = null
    ): Result<PasskeyCredentialRecord> = verifyRegistration(firebaseIdToken, registrationResponseJson, label)

    suspend fun fetchAuthenticationOptions(firebaseIdToken: String): Result<String>
    suspend fun verifyAuthentication(
        firebaseIdToken: String,
        authenticationResponseJson: String
    ): Result<String>

    suspend fun verifyAuthenticationWithGrant(
        firebaseIdToken: String,
        authenticationResponseJson: String
    ): Result<ServerStrongAuthResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun verifyAuthenticationWithGrant(
        firebaseIdToken: String,
        authenticationResponseJson: String,
        binding: StrongAuthGrantBinding?
    ): Result<ServerStrongAuthResult> =
        verifyAuthenticationWithGrant(firebaseIdToken, authenticationResponseJson)

    suspend fun renameCredential(
        firebaseIdToken: String,
        credentialId: String,
        label: String
    ): Result<Unit> = Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun revokeCredential(
        firebaseIdToken: String,
        credentialId: String
    ): Result<Unit> = Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun revokeCredential(
        firebaseIdToken: String,
        credentialId: String,
        strongAuthGrantId: String?,
        sessionId: String? = null
    ): Result<Unit> = revokeCredential(firebaseIdToken, credentialId)

    suspend fun setupTotp(firebaseIdToken: String): Result<ServerTotpSetupResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun setupTotp(
        firebaseIdToken: String,
        strongAuthGrantId: String?,
        sessionId: String? = null
    ): Result<ServerTotpSetupResult> = setupTotp(firebaseIdToken)

    suspend fun confirmTotp(firebaseIdToken: String, code: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun confirmTotp(
        firebaseIdToken: String,
        code: String,
        strongAuthGrantId: String?,
        sessionId: String? = null
    ): Result<Unit> = confirmTotp(firebaseIdToken, code)

    suspend fun verifyTotp(firebaseIdToken: String, code: String): Result<Boolean> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun verifyTotpWithGrant(firebaseIdToken: String, code: String): Result<ServerStrongAuthResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun verifyTotpWithGrant(
        firebaseIdToken: String,
        code: String,
        binding: StrongAuthGrantBinding?
    ): Result<ServerStrongAuthResult> =
        verifyTotpWithGrant(firebaseIdToken, code)

    suspend fun disableTotp(firebaseIdToken: String, code: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun disableTotp(
        firebaseIdToken: String,
        code: String,
        strongAuthGrantId: String?,
        sessionId: String? = null
    ): Result<Unit> = disableTotp(firebaseIdToken, code)

    suspend fun generateRecoveryCodes(firebaseIdToken: String): Result<List<String>> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun generateRecoveryCodes(
        firebaseIdToken: String,
        strongAuthGrantId: String?,
        sessionId: String? = null
    ): Result<List<String>> = generateRecoveryCodes(firebaseIdToken)

    suspend fun resetFactorsWithRecovery(
        firebaseIdToken: String,
        primaryCode: String,
        secondaryCode: String
    ): Result<ServerFactorResetResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun consumeRecoveryCode(firebaseIdToken: String, code: String): Result<Int> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun consumeRecoveryCodeWithGrant(
        firebaseIdToken: String,
        code: String
    ): Result<ServerStrongAuthResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun consumeRecoveryCodeWithGrant(
        firebaseIdToken: String,
        code: String,
        binding: StrongAuthGrantBinding?
    ): Result<ServerStrongAuthResult> =
        consumeRecoveryCodeWithGrant(firebaseIdToken, code)

    suspend fun verifyDocumentAuthenticity(
        refCode: String,
        presentedSnapshotHash: String? = null,
        presentedVersion: Long? = null,
        documentSha256: String? = null
    ): Result<AuthenticityVerificationReport> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun submitIdentityStatus(
        firebaseIdToken: String,
        docType: String,
        documentDigest: String,
        proofHash: String,
        isExpired: Boolean,
        qualityAcceptable: Boolean,
        faceSelfieChecked: Boolean,
        maskedNumber: String?,
        reviewNote: String?
    ): Result<ServerIdentityResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun clearIdentityStatus(firebaseIdToken: String): Result<ServerIdentityResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    /** A contract invitation can only be redeemed by the authenticated server. */
    suspend fun joinContractByInvite(
        firebaseIdToken: String,
        inviteCode: String
    ): Result<ServerContractJoinResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun approveContract(
        firebaseIdToken: String,
        contractId: String,
        authMethod: String,
        approverName: String,
        expectedSnapshotHash: String?,
        expectedVersion: Long?,
        strongAuthGrantId: String? = null
    ): Result<ServerApproveResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun approveContract(
        firebaseIdToken: String,
        contractId: String,
        authMethod: String,
        approverName: String,
        expectedSnapshotHash: String?,
        expectedVersion: Long?,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ): Result<ServerApproveResult> =
        approveContract(
            firebaseIdToken = firebaseIdToken,
            contractId = contractId,
            authMethod = authMethod,
            approverName = approverName,
            expectedSnapshotHash = expectedSnapshotHash,
            expectedVersion = expectedVersion,
            strongAuthGrantId = strongAuthGrantId
        )

    suspend fun signContract(
        firebaseIdToken: String,
        contractId: String,
        signatureSvgPath: String,
        signatureImageBase64: String?,
        signatureHash: String,
        signerName: String,
        verifiedPhone: String?,
        deviceModel: String,
        expectedSnapshotHash: String?,
        strongAuthGrantId: String? = null
    ): Result<ServerSignResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun signContract(
        firebaseIdToken: String,
        contractId: String,
        signatureSvgPath: String,
        signatureImageBase64: String?,
        signatureHash: String,
        signerName: String,
        verifiedPhone: String?,
        deviceModel: String,
        expectedSnapshotHash: String?,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ): Result<ServerSignResult> =
        signContract(
            firebaseIdToken = firebaseIdToken,
            contractId = contractId,
            signatureSvgPath = signatureSvgPath,
            signatureImageBase64 = signatureImageBase64,
            signatureHash = signatureHash,
            signerName = signerName,
            verifiedPhone = verifiedPhone,
            deviceModel = deviceModel,
            expectedSnapshotHash = expectedSnapshotHash,
            strongAuthGrantId = strongAuthGrantId
        )

    suspend fun completeContract(
        firebaseIdToken: String,
        contractId: String,
        actorName: String,
        deviceModel: String
    ): Result<Unit> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun syncSignatureMembers(
        firebaseIdToken: String,
        contractId: String
    ): Result<Int> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun createQrChallenge(
        firebaseIdToken: String,
        purpose: String,
        targetContractId: String? = null,
        targetSessionId: String? = null,
        agreementSnapshotHash: String? = null,
        agreementVersion: Long? = null,
        ttlSeconds: Long = 120L
    ): Result<ServerQrChallengeResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun consumeQrChallenge(
        firebaseIdToken: String,
        token: String,
        expectedPurpose: String,
        strongAuthGrantId: String? = null
    ): Result<ServerQrChallengeResult> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun consumeQrChallenge(
        firebaseIdToken: String,
        token: String,
        expectedPurpose: String,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ): Result<ServerQrChallengeResult> =
        consumeQrChallenge(firebaseIdToken, token, expectedPurpose, strongAuthGrantId)

    suspend fun revokeQrChallenge(
        firebaseIdToken: String,
        challengeHash: String
    ): Result<Unit> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))

    suspend fun publishAuthenticity(
        firebaseIdToken: String,
        refCode: String,
        contractId: String,
        agreementTitle: String,
        contractType: String,
        snapshotHash: String,
        exportedPdfSha256: String? = null,
        approvalCount: Long = 0L,
        revoked: Boolean = false
    ): Result<AgreementAuthenticityProof> =
        Result.failure(UnsupportedOperationException("RP_NOT_IMPLEMENTED"))
}

class HttpPasskeyRpClient(
    private val baseUrl: String
) : PasskeyRpClient {
    override val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && baseUrl.startsWith("https://")

    override val relyingPartyId: String
        get() = runCatching { URL(baseUrl).host }.getOrDefault("")

    override suspend fun fetchRegistrationOptions(firebaseIdToken: String, label: String): Result<String> =
        fetchRegistrationOptions(firebaseIdToken, label, strongAuthGrantId = null, sessionId = null)

    override suspend fun fetchRegistrationOptions(
        firebaseIdToken: String,
        label: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<String> {
        val body = JSONObject()
            .put("label", label)
            .put("targetId", "passkey_enroll")
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson(
            method = "POST",
            path = "/v1/webauthn/register/options",
            firebaseIdToken = firebaseIdToken,
            body = body,
            extraHeaders = grantHeaders(strongAuthGrantId, sessionId)
        ).map { JSONObject(it).getJSONObject("options").toString() }
    }

    override suspend fun verifyRegistration(
        firebaseIdToken: String,
        registrationResponseJson: String,
        label: String
    ): Result<PasskeyCredentialRecord> = verifyRegistration(
        firebaseIdToken = firebaseIdToken,
        registrationResponseJson = registrationResponseJson,
        label = label,
        strongAuthGrantId = null,
        sessionId = null
    )

    override suspend fun verifyRegistration(
        firebaseIdToken: String,
        registrationResponseJson: String,
        label: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<PasskeyCredentialRecord> {
        val body = JSONObject()
            .put("credential", JSONObject(registrationResponseJson))
            .put("label", label)
            .put("targetId", "passkey_enroll")
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson(
            method = "POST",
            path = "/v1/webauthn/register/verify",
            firebaseIdToken = firebaseIdToken,
            body = body,
            extraHeaders = grantHeaders(strongAuthGrantId, sessionId)
        ).map { raw ->
            val obj = JSONObject(raw)
            PasskeyCredentialRecord(
                credentialId = obj.optString("credentialId"),
                uid = obj.optString("uid"),
                label = obj.optString("label", label),
                mode = PasskeyMode.FIDO2_RP_CONFIGURED.wireValue,
                rpId = obj.optString("rpId", relyingPartyId),
                publicKeyFingerprint = obj.optString("publicKeyFingerprint"),
                deviceName = Build.MODEL ?: "Android",
                hardwareBacking = HardwareKeyBacking.UNKNOWN.name,
                active = true,
                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                lastUsedAtMs = System.currentTimeMillis()
            )
        }
    }

    override suspend fun fetchAuthenticationOptions(firebaseIdToken: String): Result<String> =
        requestJson("POST", "/v1/webauthn/auth/options", firebaseIdToken, JSONObject())
            .map { JSONObject(it).getJSONObject("options").toString() }

    override suspend fun verifyAuthentication(
        firebaseIdToken: String,
        authenticationResponseJson: String
    ): Result<String> = verifyAuthenticationWithGrant(firebaseIdToken, authenticationResponseJson)
        .map { it.credentialId ?: "fido2" }

    private fun StrongAuthGrantBinding.toJsonObject(): JSONObject = JSONObject().apply {
        if (!action.isNullOrBlank()) put("action", action)
        if (!targetId.isNullOrBlank()) put("targetId", targetId)
        if (contractVersion != null) put("contractVersion", contractVersion)
        if (!snapshotHash.isNullOrBlank()) put("snapshotHash", snapshotHash)
        if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
        if (!challengeHash.isNullOrBlank()) put("challengeHash", challengeHash)
    }

    override suspend fun verifyAuthenticationWithGrant(
        firebaseIdToken: String,
        authenticationResponseJson: String
    ): Result<ServerStrongAuthResult> = verifyAuthenticationWithGrant(
        firebaseIdToken = firebaseIdToken,
        authenticationResponseJson = authenticationResponseJson,
        binding = null
    )

    override suspend fun verifyAuthenticationWithGrant(
        firebaseIdToken: String,
        authenticationResponseJson: String,
        binding: StrongAuthGrantBinding?
    ): Result<ServerStrongAuthResult> {
        val body = JSONObject().put("assertion", JSONObject(authenticationResponseJson))
        if (binding != null) body.put("binding", binding.toJsonObject())
        return requestJson("POST", "/v1/webauthn/auth/verify", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            val grantId = obj.optString("strongAuthGrantId")
            require(grantId.isNotBlank()) { "MISSING_STRONG_AUTH_GRANT" }
            val now = System.currentTimeMillis()
            val method = obj.optString("strongAuthMethod").ifBlank { obj.optString("authMethod", "WEBAUTHN_PASSKEY") }
            val expiresAt = obj.optLong("strongAuthGrantExpiresAtMs", obj.optLong("grantExpiresAtMs", now + 300_000L))
            ServerStrongAuthResult(
                strongAuthGrantId = grantId,
                authMethod = method,
                expiresAtMs = expiresAt,
                credentialId = obj.optString("credentialId", "fido2")
            )
        }
    }

    override suspend fun renameCredential(
        firebaseIdToken: String,
        credentialId: String,
        label: String
    ): Result<Unit> {
        val encoded = URLEncoder.encode(credentialId, "UTF-8").replace("+", "%20")
        return requestJson(
            "PATCH",
            "/v1/webauthn/credentials/$encoded",
            firebaseIdToken,
            JSONObject().put("label", label)
        ).map { }
    }

    override suspend fun revokeCredential(
        firebaseIdToken: String,
        credentialId: String
    ): Result<Unit> = revokeCredential(firebaseIdToken, credentialId, strongAuthGrantId = null, sessionId = null)

    override suspend fun revokeCredential(
        firebaseIdToken: String,
        credentialId: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<Unit> {
        val encoded = URLEncoder.encode(credentialId, "UTF-8").replace("+", "%20")
        return requestJson(
            method = "DELETE",
            path = "/v1/webauthn/credentials/$encoded",
            firebaseIdToken = firebaseIdToken,
            body = null,
            extraHeaders = grantHeaders(strongAuthGrantId, sessionId)
        ).map { }
    }

    override suspend fun setupTotp(firebaseIdToken: String): Result<ServerTotpSetupResult> =
        setupTotp(firebaseIdToken, strongAuthGrantId = null, sessionId = null)

    override suspend fun setupTotp(
        firebaseIdToken: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<ServerTotpSetupResult> {
        val body = JSONObject().put("targetId", "totp_setup")
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson(
            method = "POST",
            path = "/v1/totp/setup",
            firebaseIdToken = firebaseIdToken,
            body = body,
            extraHeaders = grantHeaders(strongAuthGrantId, sessionId)
        ).map { raw ->
            val obj = JSONObject(raw)
            ServerTotpSetupResult(
                otpauthUri = obj.getString("otpauthUri"),
                manualSecret = obj.getString("manualSecret"),
                issuer = obj.optString("issuer", "EgyCloudSecureID"),
                accountLabel = obj.optString("accountLabel", "")
            )
        }
    }

    override suspend fun confirmTotp(firebaseIdToken: String, code: String): Result<Unit> =
        confirmTotp(firebaseIdToken, code, strongAuthGrantId = null, sessionId = null)

    override suspend fun confirmTotp(
        firebaseIdToken: String,
        code: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<Unit> {
        val body = JSONObject()
            .put("code", code)
            .put("targetId", "totp_setup")
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson(
            method = "POST",
            path = "/v1/totp/confirm",
            firebaseIdToken = firebaseIdToken,
            body = body,
            extraHeaders = grantHeaders(strongAuthGrantId, sessionId)
        ).map { }
    }

    override suspend fun verifyTotp(firebaseIdToken: String, code: String): Result<Boolean> =
        verifyTotpWithGrant(firebaseIdToken, code).map { it.strongAuthGrantId.isNotBlank() }

    override suspend fun verifyTotpWithGrant(
        firebaseIdToken: String,
        code: String
    ): Result<ServerStrongAuthResult> = verifyTotpWithGrant(firebaseIdToken, code, binding = null)

    override suspend fun verifyTotpWithGrant(
        firebaseIdToken: String,
        code: String,
        binding: StrongAuthGrantBinding?
    ): Result<ServerStrongAuthResult> {
        val body = JSONObject().put("code", code)
        if (binding != null) body.put("binding", binding.toJsonObject())
        return requestJson("POST", "/v1/totp/verify", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            val ok = obj.optBoolean("verified", false)
            val grantId = obj.optString("strongAuthGrantId")
            require(ok && grantId.isNotBlank()) { "TOTP_GRANT_REJECTED" }
            val now = System.currentTimeMillis()
            val method = obj.optString("strongAuthMethod").ifBlank { obj.optString("authMethod", "SERVER_TOTP") }
            val expiresAt = obj.optLong("strongAuthGrantExpiresAtMs", obj.optLong("grantExpiresAtMs", now + 300_000L))
            ServerStrongAuthResult(
                strongAuthGrantId = grantId,
                authMethod = method,
                expiresAtMs = expiresAt
            )
        }
    }

    override suspend fun disableTotp(firebaseIdToken: String, code: String): Result<Unit> =
        disableTotp(firebaseIdToken, code, strongAuthGrantId = null, sessionId = null)

    override suspend fun disableTotp(
        firebaseIdToken: String,
        code: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<Unit> {
        val body = JSONObject()
            .put("code", code)
            .put("targetId", "totp_disable")
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson(
            method = "POST",
            path = "/v1/totp/disable",
            firebaseIdToken = firebaseIdToken,
            body = body,
            extraHeaders = grantHeaders(strongAuthGrantId, sessionId)
        ).map { }
    }

    override suspend fun generateRecoveryCodes(firebaseIdToken: String): Result<List<String>> =
        generateRecoveryCodes(firebaseIdToken, strongAuthGrantId = null, sessionId = null)

    override suspend fun generateRecoveryCodes(
        firebaseIdToken: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<List<String>> {
        val body = JSONObject().put("targetId", "recovery_generate")
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson(
            method = "POST",
            path = "/v1/recovery/generate",
            firebaseIdToken = firebaseIdToken,
            body = body,
            extraHeaders = grantHeaders(strongAuthGrantId, sessionId)
        ).map { raw ->
            val arr = JSONObject(raw).getJSONArray("codes")
            List(arr.length()) { idx -> arr.getString(idx) }
        }
    }

    override suspend fun resetFactorsWithRecovery(
        firebaseIdToken: String,
        primaryCode: String,
        secondaryCode: String
    ): Result<ServerFactorResetResult> {
        val body = JSONObject()
            .put("primaryCode", primaryCode)
            .put("secondaryCode", secondaryCode)
        return requestJson("POST", "/v1/recovery/reset-factors", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            ServerFactorResetResult(
                reset = obj.optBoolean("reset", true),
                revokedCredentialCount = obj.optInt("revokedCredentialCount", 0),
                totpDisabled = obj.optBoolean("totpDisabled", false),
                remainingRecoveryCount = obj.optInt("remainingRecoveryCount", 0),
                recoveryHoldUntilMs = obj.optLong("recoveryHoldUntilMs", 0L)
            )
        }
    }

    override suspend fun consumeRecoveryCode(firebaseIdToken: String, code: String): Result<Int> =
        consumeRecoveryCodeWithGrant(firebaseIdToken, code).map { it.remainingCount ?: 0 }

    override suspend fun consumeRecoveryCodeWithGrant(
        firebaseIdToken: String,
        code: String
    ): Result<ServerStrongAuthResult> = consumeRecoveryCodeWithGrant(firebaseIdToken, code, binding = null)

    override suspend fun consumeRecoveryCodeWithGrant(
        firebaseIdToken: String,
        code: String,
        binding: StrongAuthGrantBinding?
    ): Result<ServerStrongAuthResult> {
        val body = JSONObject().put("code", code)
        if (binding != null) body.put("binding", binding.toJsonObject())
        return requestJson("POST", "/v1/recovery/consume", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            val grantId = obj.optString("strongAuthGrantId")
            require(grantId.isNotBlank()) { "MISSING_STRONG_AUTH_GRANT" }
            val now = System.currentTimeMillis()
            val method = obj.optString("strongAuthMethod").ifBlank { obj.optString("authMethod", "RECOVERY_CODE") }
            val expiresAt = obj.optLong("strongAuthGrantExpiresAtMs", obj.optLong("grantExpiresAtMs", now + 300_000L))
            ServerStrongAuthResult(
                strongAuthGrantId = grantId,
                authMethod = method,
                expiresAtMs = expiresAt,
                remainingCount = obj.optInt("remainingCount", 0)
            )
        }
    }

    override suspend fun verifyDocumentAuthenticity(
        refCode: String,
        presentedSnapshotHash: String?,
        presentedVersion: Long?,
        documentSha256: String?
    ): Result<AuthenticityVerificationReport> {
        val body = JSONObject().put("refCode", refCode)
        if (!presentedSnapshotHash.isNullOrBlank()) body.put("presentedSnapshotHash", presentedSnapshotHash)
        if (presentedVersion != null) body.put("presentedVersion", presentedVersion)
        if (!documentSha256.isNullOrBlank()) body.put("documentSha256", documentSha256)

        return requestJson("POST", "/v1/authenticity/verify-document", null, body, allow404Json = true).map { raw ->
            val obj = JSONObject(raw)
            val found = obj.optBoolean("found", false)
            if (!found) {
                return@map AuthenticityVerificationReport(
                    verdict = AuthenticityVerdict.NOT_FOUND,
                    refCode = refCode,
                    proof = null,
                    presentedDocumentSha256 = documentSha256
                )
            }
            val serverVerdict = runCatching {
                AuthenticityVerdict.valueOf(obj.optString("verdict"))
            }.getOrDefault(AuthenticityVerdict.UNAVAILABLE_OFFLINE)
            val verdict = when {
                serverVerdict == AuthenticityVerdict.AGREEMENT_REVOKED || serverVerdict == AuthenticityVerdict.AGREEMENT_SUPERSEDED -> serverVerdict
                !documentSha256.isNullOrBlank() -> AuthenticityVerdict.DOCUMENT_UNVERIFIED
                obj.optBoolean("partialSnapshotHashMatch", false) -> AuthenticityVerdict.PARTIAL_SNAPSHOT_MATCH
                else -> serverVerdict
            }
            val singlePdf = obj.optString("exportedPdfSha256").takeIf { it.isNotBlank() && it != "null" }
            val pdfHistoryArr = obj.optJSONArray("exportedPdfSha256History")
            val pdfHistory = if (pdfHistoryArr != null) {
                List(pdfHistoryArr.length()) { idx -> pdfHistoryArr.optString(idx) }.filter { it.isNotBlank() }
            } else {
                listOfNotNull(singlePdf)
            }
            val proof = AgreementAuthenticityProof(
                refCode = obj.optString("refCode", refCode),
                agreementTitle = obj.optString("agreementTitle"),
                contractType = obj.optString("contractType"),
                snapshotHash = obj.optString("snapshotHash"),
                exportedPdfSha256 = singlePdf,
                exportedPdfSha256History = pdfHistory,
                version = obj.optLong("version", 1L),
                status = obj.optString("status"),
                signatureCount = obj.optLong("signatureCount", 0L),
                approvalCount = obj.optLong("approvalCount", 0L),
                revoked = obj.optBoolean("revoked", false),
                updatedAtMs = obj.optLong("updatedAtMs", 0L)
            )
            AuthenticityVerificationReport(
                verdict = verdict,
                refCode = proof.refCode,
                proof = proof,
                presentedDocumentSha256 = documentSha256,
                detailAr = verdict.labelAr
            )
        }
    }

    override suspend fun submitIdentityStatus(
        firebaseIdToken: String,
        docType: String,
        documentDigest: String,
        proofHash: String,
        isExpired: Boolean,
        qualityAcceptable: Boolean,
        faceSelfieChecked: Boolean,
        maskedNumber: String?,
        reviewNote: String?
    ): Result<ServerIdentityResult> {
        val body = JSONObject()
            .put("docType", docType)
            .put("documentDigest", documentDigest)
            .put("proofHash", proofHash)
            .put("isExpired", isExpired)
            .put("qualityAcceptable", qualityAcceptable)
            .put("faceSelfieChecked", faceSelfieChecked)
        if (!maskedNumber.isNullOrBlank()) body.put("maskedNumber", maskedNumber)
        if (!reviewNote.isNullOrBlank()) body.put("reviewNote", reviewNote)
        return requestJson("POST", "/v1/identity/status", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            ServerIdentityResult(
                verificationStatus = obj.optString("verificationStatus", "pending_review"),
                verificationIdHash = obj.optString("verificationIdHash").takeIf { it.isNotBlank() && it != "null" },
                identityDocType = obj.optString("identityDocType").takeIf { it.isNotBlank() && it != "null" },
                identityReviewNote = obj.optString("identityReviewNote").takeIf { it.isNotBlank() && it != "null" },
                duplicateDetected = obj.optBoolean("duplicateDetected", false),
                verifiedAtMs = if (obj.isNull("verifiedAtMs")) null else obj.optLong("verifiedAtMs")
            )
        }
    }

    override suspend fun clearIdentityStatus(firebaseIdToken: String): Result<ServerIdentityResult> {
        return requestJson(
            "POST",
            "/v1/identity/status",
            firebaseIdToken,
            JSONObject().put("clear", true)
        ).map { raw ->
            val obj = JSONObject(raw)
            ServerIdentityResult(
                verificationStatus = obj.optString("verificationStatus", "unverified"),
                verifiedAtMs = null
            )
        }
    }

    override suspend fun joinContractByInvite(
        firebaseIdToken: String,
        inviteCode: String
    ): Result<ServerContractJoinResult> = requestJson(
        "POST",
        "/v1/contracts/join",
        firebaseIdToken,
        JSONObject().put("inviteCode", inviteCode)
    ).mapCatching { raw ->
        val obj = JSONObject(raw)
        val contractId = obj.optString("contractId").trim()
        require(contractId.isNotBlank()) { "MISSING_CONTRACT_ID" }
        ServerContractJoinResult(
            contractId = contractId,
            alreadyMember = obj.optBoolean("alreadyMember", false)
        )
    }

    override suspend fun approveContract(
        firebaseIdToken: String,
        contractId: String,
        authMethod: String,
        approverName: String,
        expectedSnapshotHash: String?,
        expectedVersion: Long?,
        strongAuthGrantId: String?
    ): Result<ServerApproveResult> = approveContract(
        firebaseIdToken = firebaseIdToken,
        contractId = contractId,
        authMethod = authMethod,
        approverName = approverName,
        expectedSnapshotHash = expectedSnapshotHash,
        expectedVersion = expectedVersion,
        strongAuthGrantId = strongAuthGrantId,
        sessionId = null
    )

    override suspend fun approveContract(
        firebaseIdToken: String,
        contractId: String,
        authMethod: String,
        approverName: String,
        expectedSnapshotHash: String?,
        expectedVersion: Long?,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<ServerApproveResult> {
        val encoded = URLEncoder.encode(contractId, "UTF-8").replace("+", "%20")
        val body = JSONObject()
            .put("authMethod", authMethod)
            .put("approverName", approverName)
        if (!expectedSnapshotHash.isNullOrBlank()) body.put("expectedSnapshotHash", expectedSnapshotHash)
        if (expectedVersion != null) body.put("expectedVersion", expectedVersion)
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson("POST", "/v1/contracts/$encoded/approve", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            ServerApproveResult(
                approved = obj.optBoolean("approved", true),
                authoritativeHash = obj.optString("authoritativeHash"),
                version = obj.optLong("version", expectedVersion ?: 1L),
                activeApprovalCount = obj.optLong("activeApprovalCount", 1L)
            )
        }
    }

    override suspend fun signContract(
        firebaseIdToken: String,
        contractId: String,
        signatureSvgPath: String,
        signatureImageBase64: String?,
        signatureHash: String,
        signerName: String,
        verifiedPhone: String?,
        deviceModel: String,
        expectedSnapshotHash: String?,
        strongAuthGrantId: String?
    ): Result<ServerSignResult> = signContract(
        firebaseIdToken = firebaseIdToken,
        contractId = contractId,
        signatureSvgPath = signatureSvgPath,
        signatureImageBase64 = signatureImageBase64,
        signatureHash = signatureHash,
        signerName = signerName,
        verifiedPhone = verifiedPhone,
        deviceModel = deviceModel,
        expectedSnapshotHash = expectedSnapshotHash,
        strongAuthGrantId = strongAuthGrantId,
        sessionId = null
    )

    override suspend fun signContract(
        firebaseIdToken: String,
        contractId: String,
        signatureSvgPath: String,
        signatureImageBase64: String?,
        signatureHash: String,
        signerName: String,
        verifiedPhone: String?,
        deviceModel: String,
        expectedSnapshotHash: String?,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<ServerSignResult> {
        val encoded = URLEncoder.encode(contractId, "UTF-8").replace("+", "%20")
        val body = JSONObject()
            .put("signatureSvgPath", signatureSvgPath)
            .put("signatureHash", signatureHash)
            .put("signerName", signerName)
            .put("deviceModel", deviceModel)
        if (!signatureImageBase64.isNullOrBlank()) body.put("signatureImageBase64", signatureImageBase64)
        if (!verifiedPhone.isNullOrBlank()) body.put("verifiedPhone", verifiedPhone)
        if (!expectedSnapshotHash.isNullOrBlank()) body.put("expectedSnapshotHash", expectedSnapshotHash)
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson("POST", "/v1/contracts/$encoded/sign", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            ServerSignResult(
                signed = obj.optBoolean("signed", true),
                contractStatus = obj.optString("contractStatus", "PENDING_APPROVALS"),
                signatureCount = obj.optLong("signatureCount", 1L),
                approvalCount = obj.optLong("approvalCount", 0L),
                authoritativeHash = obj.optString("authoritativeHash"),
                refCode = obj.optString("refCode"),
                verificationStatus = obj.optString("verificationStatus", "google_verified"),
                signedAtMs = obj.optLong("signedAtMs", System.currentTimeMillis())
            )
        }
    }

    override suspend fun completeContract(
        firebaseIdToken: String,
        contractId: String,
        actorName: String,
        deviceModel: String
    ): Result<Unit> {
        val encoded = URLEncoder.encode(contractId, "UTF-8").replace("+", "%20")
        val body = JSONObject()
            .put("actorName", actorName)
            .put("deviceModel", deviceModel)
        return requestJson("POST", "/v1/contracts/$encoded/complete", firebaseIdToken, body).map { }
    }

    override suspend fun syncSignatureMembers(
        firebaseIdToken: String,
        contractId: String
    ): Result<Int> {
        val encoded = URLEncoder.encode(contractId, "UTF-8").replace("+", "%20")
        return requestJson("POST", "/v1/contracts/$encoded/sync-members", firebaseIdToken, JSONObject()).map { raw ->
            JSONObject(raw).optInt("updatedCount", 0)
        }
    }

    override suspend fun createQrChallenge(
        firebaseIdToken: String,
        purpose: String,
        targetContractId: String?,
        targetSessionId: String?,
        agreementSnapshotHash: String?,
        agreementVersion: Long?,
        ttlSeconds: Long
    ): Result<ServerQrChallengeResult> {
        val body = JSONObject()
            .put("purpose", purpose)
            .put("ttlSeconds", ttlSeconds)
        if (!targetContractId.isNullOrBlank()) body.put("targetContractId", targetContractId)
        if (!targetSessionId.isNullOrBlank()) body.put("targetSessionId", targetSessionId)
        if (!agreementSnapshotHash.isNullOrBlank()) body.put("agreementSnapshotHash", agreementSnapshotHash)
        if (agreementVersion != null) body.put("agreementVersion", agreementVersion)
        return requestJson("POST", "/v1/qr/challenges", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            ServerQrChallengeResult(
                challengeHash = obj.getString("challengeHash"),
                token = obj.getString("token"),
                expiresAtMs = obj.optLong("expiresAtMs", System.currentTimeMillis() + ttlSeconds * 1000L),
                purpose = obj.optString("purpose", purpose),
                targetContractId = targetContractId,
                targetSessionId = targetSessionId,
                agreementSnapshotHash = agreementSnapshotHash,
                agreementVersion = agreementVersion
            )
        }
    }

    override suspend fun consumeQrChallenge(
        firebaseIdToken: String,
        token: String,
        expectedPurpose: String,
        strongAuthGrantId: String?
    ): Result<ServerQrChallengeResult> = consumeQrChallenge(
        firebaseIdToken = firebaseIdToken,
        token = token,
        expectedPurpose = expectedPurpose,
        strongAuthGrantId = strongAuthGrantId,
        sessionId = null
    )

    override suspend fun consumeQrChallenge(
        firebaseIdToken: String,
        token: String,
        expectedPurpose: String,
        strongAuthGrantId: String?,
        sessionId: String?
    ): Result<ServerQrChallengeResult> {
        val body = JSONObject()
            .put("token", token)
            .put("expectedPurpose", expectedPurpose)
        if (!strongAuthGrantId.isNullOrBlank()) body.put("strongAuthGrantId", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) body.put("sessionId", sessionId)
        return requestJson("POST", "/v1/qr/challenges/consume", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw).getJSONObject("challenge")
            ServerQrChallengeResult(
                challengeHash = obj.optString("challengeHash"),
                expiresAtMs = obj.optLong("expiresAtMs", 0L),
                purpose = obj.optString("purpose", expectedPurpose),
                issuerUid = obj.optString("issuerUid"),
                targetContractId = obj.optString("targetContractId").takeIf { it.isNotBlank() && it != "null" },
                targetSessionId = obj.optString("targetSessionId").takeIf { it.isNotBlank() && it != "null" },
                agreementSnapshotHash = obj.optString("agreementSnapshotHash").takeIf { it.isNotBlank() && it != "null" },
                agreementVersion = if (obj.has("agreementVersion") && !obj.isNull("agreementVersion")) obj.optLong("agreementVersion") else null
            )
        }
    }

    override suspend fun revokeQrChallenge(
        firebaseIdToken: String,
        challengeHash: String
    ): Result<Unit> {
        val body = JSONObject().put("challengeHash", challengeHash)
        return requestJson("POST", "/v1/qr/challenges/revoke", firebaseIdToken, body).map { }
    }

    override suspend fun publishAuthenticity(
        firebaseIdToken: String,
        refCode: String,
        contractId: String,
        agreementTitle: String,
        contractType: String,
        snapshotHash: String,
        exportedPdfSha256: String?,
        approvalCount: Long,
        revoked: Boolean
    ): Result<AgreementAuthenticityProof> {
        val body = JSONObject()
            .put("refCode", refCode)
            .put("contractId", contractId)
            .put("agreementTitle", agreementTitle)
            .put("contractType", contractType)
            .put("snapshotHash", snapshotHash)
            .put("approvalCount", approvalCount)
            .put("revoked", revoked)
        if (!exportedPdfSha256.isNullOrBlank()) body.put("exportedPdfSha256", exportedPdfSha256)
        return requestJson("POST", "/v1/authenticity/publish", firebaseIdToken, body).map { raw ->
            val obj = JSONObject(raw)
            val singlePdf = obj.optString("exportedPdfSha256").takeIf { it.isNotBlank() && it != "null" }
            val pdfHistoryArr = obj.optJSONArray("exportedPdfSha256History")
            val pdfHistory = if (pdfHistoryArr != null) {
                List(pdfHistoryArr.length()) { idx -> pdfHistoryArr.optString(idx) }.filter { it.isNotBlank() }
            } else {
                listOfNotNull(singlePdf)
            }
            AgreementAuthenticityProof(
                refCode = obj.optString("refCode", refCode),
                contractId = obj.optString("contractId", contractId),
                agreementTitle = obj.optString("agreementTitle", agreementTitle),
                contractType = obj.optString("contractType", contractType),
                snapshotHash = obj.optString("snapshotHash", snapshotHash),
                exportedPdfSha256 = singlePdf,
                exportedPdfSha256History = pdfHistory,
                version = obj.optLong("version", 1L),
                status = obj.optString("status"),
                signatureCount = obj.optLong("signatureCount", 0L),
                approvalCount = obj.optLong("approvalCount", approvalCount),
                revoked = obj.optBoolean("revoked", revoked),
                updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
            )
        }
    }

    private fun grantHeaders(
        strongAuthGrantId: String?,
        sessionId: String?
    ): Map<String, String> = buildMap {
        if (!strongAuthGrantId.isNullOrBlank()) put("X-SecureId-Strong-Auth-Grant", strongAuthGrantId)
        if (!sessionId.isNullOrBlank()) put("X-SecureId-Session-Id", sessionId)
    }

    private suspend fun requestJson(
        method: String,
        path: String,
        firebaseIdToken: String?,
        body: JSONObject?,
        allow404Json: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(baseUrl.trimEnd('/') + path)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = 12_000
                doOutput = body != null
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                if (!firebaseIdToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $firebaseIdToken")
                }
                extraHeaders.forEach { (k, v) ->
                    setRequestProperty(k, v)
                }
            }
            try {
                if (body != null) {
                    OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use {
                        it.write(body.toString())
                    }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299 || (allow404Json && code == 404)) {
                    conn.inputStream ?: conn.errorStream
                } else {
                    conn.errorStream ?: conn.inputStream
                }
                val text = stream?.let {
                    BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                if (code !in 200..299 && !(allow404Json && code == 404)) {
                    val serverError = runCatching { JSONObject(text).optString("error") }.getOrDefault("")
                    val uncertainCommit = runCatching {
                        JSONObject(text).optBoolean("uncertainCommit", false)
                    }.getOrDefault(false) || serverError == "COMMIT_OUTCOME_UNCERTAIN"
                    val friendlyMsg = when {
                        uncertainCommit || code == 504 ->
                            "انتهت مهلة تأكيد العملية على الخادم وقد تكون نُفذت بالفعل — حدّث الحالة وتحقق من السجل قبل إعادة المحاولة (RP_HTTP_$code: ${serverError.ifBlank { text }})."
                        path == "/v1/contracts/join" && serverError == "INVITE_INVALID_OR_UNAVAILABLE" ->
                            "تعذر استخدام الدعوة؛ تأكد من الكود وتسجيل الدخول بالحساب المدعو أو برقم الهاتف المدعو والموثق في Firebase. إذا لم يكن الرقم موثقًا فلن تنجح الدعوة الهاتفية."
                        code == 409 && serverError == "CONCURRENT_MODIFICATION_CONFLICT" ->
                            "تعذر إتمام الطلب بسبب تعديل متزامن — حدّث الصفحة وتحقق من أحدث حالة (RP_HTTP_409: $serverError)."
                        code == 503 ->
                            "بوابة الأمان مشغولة أو متوقفة مؤقتًا — أعد المحاولة بعد قليل (RP_HTTP_503: ${serverError.ifBlank { text }})."
                        else -> "RP_HTTP_$code: $text"
                    }
                    throw IllegalStateException(friendlyMsg)
                }
                text
            } catch (timeout: SocketTimeoutException) {
                val hint = if (method.equals("POST", ignoreCase = true) ||
                    method.equals("DELETE", ignoreCase = true)
                ) {
                    "انتهت مهلة الاتصال بالخادم أثناء إرسال الطلب — حدّث الحالة وتحقق قبل إعادة المحاولة لتجنب التكرار."
                } else {
                    "انتهت مهلة الاتصال بالخادم — أعد المحاولة بعد قليل."
                }
                throw IllegalStateException(hint, timeout)
            } finally {
                conn.disconnect()
            }
        }
    }
}

sealed interface PasskeyEnrollmentOutcome {
    data class Enrolled(val record: PasskeyCredentialRecord) : PasskeyEnrollmentOutcome
    data class Failed(val messageAr: String) : PasskeyEnrollmentOutcome
}

sealed interface PasskeyAssertionOutcome {
    data class Verified(
        val credentialId: String,
        val mode: PasskeyMode,
        val signedChallengeHex: String,
        val strongAuthGrantId: String? = null,
        val grantExpiresAtMs: Long? = null
    ) : PasskeyAssertionOutcome
    data class Failed(val messageAr: String) : PasskeyAssertionOutcome
}

/**
 * Manages FIDO2/WebAuthn Passkeys via Android CredentialManager when RP URL is configured,
 * and honestly provisions an Android Keystore EC P-256 local signing credential
 * (`LOCAL_KEYSTORE_FALLBACK`) when operating Spark-only/serverless.
 */
class PasskeyManager(
    private val context: Context,
    private val store: SecureIdStore,
    private val rpClient: PasskeyRpClient,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val idTokenProvider: (suspend () -> String?)? = null
) {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS_PREFIX = "egy_cloud_secure_id_ec_"
    }

    fun currentPasskeyMode(): PasskeyMode =
        if (rpClient.isConfigured) PasskeyMode.FIDO2_RP_CONFIGURED else PasskeyMode.LOCAL_KEYSTORE_FALLBACK

    fun isRpConfigured(): Boolean = rpClient.isConfigured

    suspend fun enrollPasskey(
        activityContext: Context,
        uid: String,
        label: String,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ): PasskeyEnrollmentOutcome {
        val cleanLabel = label.trim().ifBlank { "${Build.MANUFACTURER} ${Build.MODEL}" }
        if (rpClient.isConfigured) {
            return enrollFido2WebAuthn(activityContext, uid, cleanLabel, strongAuthGrantId, sessionId)
        }
        return enrollLocalHardwareKeystoreCredential(uid, cleanLabel)
    }

    private suspend fun enrollFido2WebAuthn(
        activityContext: Context,
        uid: String,
        label: String,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ): PasskeyEnrollmentOutcome {
        val token = resolveFirebaseIdTokenOrNull()
            ?: return PasskeyEnrollmentOutcome.Failed("يلزم تسجيل الدخول بحساب Google أولًا.")

        val optionsResult = rpClient.fetchRegistrationOptions(token, label, strongAuthGrantId, sessionId)
        val optionsJson = optionsResult.getOrElse { err ->
            return PasskeyEnrollmentOutcome.Failed("تعذر تحضير تحدي WebAuthn من الخادم (${err.message}).")
        }

        val credentialManager = CredentialManager.create(activityContext)
        val createRequest = CreatePublicKeyCredentialRequest(requestJson = optionsJson)
        val response = runCatching {
            credentialManager.createCredential(activityContext, createRequest)
        }.getOrElse { err ->
            return PasskeyEnrollmentOutcome.Failed("تم إلغاء إنشاء مفتاح المرور أو فشل التحقق (${err.localizedMessage ?: "خطأ"}).")
        }

        val regJson = response.data.getString("androidx.credentials.BUNDLE_KEY_REGISTRATION_RESPONSE_JSON")
            ?: return PasskeyEnrollmentOutcome.Failed("لم يرجع النظام استجابة WebAuthn صالحة.")

        val verified = rpClient.verifyRegistration(
            token,
            regJson,
            label,
            strongAuthGrantId,
            sessionId
        ).getOrElse { err ->
            return PasskeyEnrollmentOutcome.Failed("فشل التحقق من مفتاح المرور على الخادم (${err.message}).")
        }
        // Worker atomically mirrors FIDO2_RP_CONFIGURED display metadata to users/{uid}/securityCredentials/{credId}.
        return PasskeyEnrollmentOutcome.Enrolled(verified)
    }

    /**
     * Generates an EC P-256 signing key inside AndroidKeyStore bound to device authentication
     * when available, inspects actual hardware backing via KeyInfo, and NEVER claims StrongBox/TEE
     * unless verified by Android KeyInfo.
     */
    suspend fun enrollLocalHardwareKeystoreCredential(
        uid: String,
        label: String
    ): PasskeyEnrollmentOutcome = withContext(Dispatchers.IO) {
        runCatching {
            val credId = "lk_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val alias = "$ALIAS_PREFIX$credId"
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (!keyStore.containsAlias(alias)) {
                val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                val deviceSecured = keyguard?.isDeviceSecure == true
                val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
                val builder = KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                if (deviceSecured) {
                    builder.setUserAuthenticationRequired(true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        builder.setUserAuthenticationParameters(
                            30,
                            KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        builder.setUserAuthenticationValidityDurationSeconds(30)
                    }
                }
                kpg.initialize(builder.build())
                kpg.generateKeyPair()
            }
            val cert = keyStore.getCertificate(alias)
            val privateKey = keyStore.getKey(alias, null) as? PrivateKey
            val hardwareBacking = privateKey?.let(::detectHardwareBacking) ?: HardwareKeyBacking.UNKNOWN
            val pubBytes = cert?.publicKey?.encoded ?: credId.toByteArray(StandardCharsets.UTF_8)
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(pubBytes)
                .joinToString("") { "%02x".format(it) }
                .take(32)
            val now = nowProvider()
            val record = PasskeyCredentialRecord(
                credentialId = credId,
                uid = uid,
                label = label,
                mode = PasskeyMode.LOCAL_KEYSTORE_FALLBACK.wireValue,
                rpId = "device-keystore.local",
                publicKeyFingerprint = fingerprint,
                deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                hardwareBacking = hardwareBacking.name,
                active = true,
                createdAtMs = now,
                lastUsedAtMs = now
            )
            store.saveCredential(record)
            PasskeyEnrollmentOutcome.Enrolled(record)
        }.getOrElse { err ->
            PasskeyEnrollmentOutcome.Failed("تعذر إنشاء مفتاح الأجهزة المحلي: ${err.localizedMessage ?: "خطأ"}")
        }
    }

    fun detectHardwareBacking(privateKey: PrivateKey): HardwareKeyBacking {
        return runCatching {
            val factory = KeyFactory.getInstance(privateKey.algorithm, ANDROID_KEYSTORE)
            val keyInfo = factory.getKeySpec(privateKey, KeyInfo::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (keyInfo.securityLevel) {
                    KeyProperties.SECURITY_LEVEL_STRONGBOX -> HardwareKeyBacking.STRONGBOX
                    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> HardwareKeyBacking.TRUSTED_ENVIRONMENT
                    KeyProperties.SECURITY_LEVEL_SOFTWARE -> HardwareKeyBacking.SOFTWARE_OR_UNKNOWN
                    else -> HardwareKeyBacking.UNKNOWN
                }
            } else {
                @Suppress("DEPRECATION")
                if (keyInfo.isInsideSecureHardware) {
                    HardwareKeyBacking.TRUSTED_ENVIRONMENT
                } else {
                    HardwareKeyBacking.SOFTWARE_OR_UNKNOWN
                }
            }
        }.getOrDefault(HardwareKeyBacking.UNKNOWN)
    }

    suspend fun authenticateWithFido2Rp(
        activityContext: Context,
        binding: StrongAuthGrantBinding? = null
    ): PasskeyAssertionOutcome {
        if (!rpClient.isConfigured) {
            return PasskeyAssertionOutcome.Failed("خادم WebAuthn غير مضبوط؛ استخدم مفتاح الأجهزة المحلي أو البصمة.")
        }
        val token = runCatching {
            Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull() ?: return PasskeyAssertionOutcome.Failed("يلزم تسجيل الدخول بحساب Google.")

        val optionsJson = rpClient.fetchAuthenticationOptions(token).getOrElse { err ->
            return PasskeyAssertionOutcome.Failed("فشل طلب التحدي من الخادم: ${err.message}")
        }

        val credentialManager = CredentialManager.create(activityContext)
        val getRequest = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(optionsJson)))
        val result = runCatching {
            credentialManager.getCredential(activityContext, getRequest)
        }.getOrElse { err ->
            return PasskeyAssertionOutcome.Failed("تم إلغاء المصادقة بمفتاح المرور: ${err.localizedMessage ?: ""}")
        }

        val pkCred = result.credential as? PublicKeyCredential
            ?: return PasskeyAssertionOutcome.Failed("بيانات الاعتماد ليست من نوع Passkey.")

        val grantResult = rpClient.verifyAuthenticationWithGrant(
            token,
            pkCred.authenticationResponseJson,
            binding
        ).getOrElse { err ->
            return PasskeyAssertionOutcome.Failed("فشل التحقق من توقيع Passkey: ${err.message}")
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(pkCred.authenticationResponseJson.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return PasskeyAssertionOutcome.Verified(
            credentialId = grantResult.credentialId ?: "fido2",
            mode = PasskeyMode.FIDO2_RP_CONFIGURED,
            signedChallengeHex = digest,
            strongAuthGrantId = grantResult.strongAuthGrantId,
            grantExpiresAtMs = grantResult.expiresAtMs
        )
    }

    /**
     * Prepares a BiometricPrompt.CryptoObject backed by an unlocked AndroidKeyStore EC P-256 key
     * when available, or returns null when prompt can proceed with standard device credentials.
     */
    fun createBiometricCryptoObject(credentialId: String): BiometricPrompt.CryptoObject? {
        return runCatching {
            val alias = "$ALIAS_PREFIX$credentialId"
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val privateKey = keyStore.getKey(alias, null) as? PrivateKey ?: return null
            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initSign(privateKey)
            BiometricPrompt.CryptoObject(signature)
        }.getOrNull()
    }

    fun signLocalChallengeWithCryptoObject(
        cryptoObject: BiometricPrompt.CryptoObject?,
        credentialId: String,
        challengePayload: String
    ): String {
        val signature = cryptoObject?.signature ?: run {
            val alias = "$ALIAS_PREFIX$credentialId"
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val privateKey = keyStore.getKey(alias, null) as PrivateKey
            Signature.getInstance("SHA256withECDSA").apply { initSign(privateKey) }
        }
        signature.update(challengePayload.toByteArray(StandardCharsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(signature.sign())
    }

    private suspend fun resolveFirebaseIdTokenOrNull(): String? {
        val provided = idTokenProvider?.invoke()?.takeIf { it.isNotBlank() }
        if (provided != null) return provided
        return runCatching { Firebase.auth.currentUser?.getIdToken(false)?.await()?.token }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    suspend fun renameCredential(uid: String, credentialId: String, newLabel: String) {
        if (newLabel.isBlank()) return
        if (!credentialId.startsWith("lk_")) {
            check(rpClient.isConfigured) {
                "يتطلب تعديل بيانات FIDO2 Passkey تكوين خادم Egy Cloud Secure ID."
            }
            val token = resolveFirebaseIdTokenOrNull()
                ?: throw IllegalStateException("يلزم تسجيل الدخول لتعديل تسمية Passkey على الخادم.")
            rpClient.renameCredential(token, credentialId, newLabel.trim()).getOrThrow()
            return
        }
        store.renameCredential(uid, credentialId, newLabel)
    }

    suspend fun revokeCredential(
        uid: String,
        credentialId: String,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ) {
        if (!credentialId.startsWith("lk_")) {
            check(rpClient.isConfigured) {
                "يتطلب إلغاء مفتاح FIDO2 Passkey تكوين خادم Egy Cloud Secure ID."
            }
            val token = resolveFirebaseIdTokenOrNull()
                ?: throw IllegalStateException("يلزم تسجيل الدخول لإلغاء Passkey على الخادم.")
            rpClient.revokeCredential(token, credentialId, strongAuthGrantId, sessionId).getOrThrow()
            return
        }
        store.revokeCredential(uid, credentialId, nowProvider())
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val alias = "$ALIAS_PREFIX$credentialId"
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        }
    }
}
