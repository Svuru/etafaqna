package com.egycloud.secureid

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.egycloud.secureid.data.RecoveryStateSnapshot
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AuditTrustSource
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PasskeyMode
import com.egycloud.secureid.model.PrivacyConsentState
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.RecoveryCodeHashEntry
import com.egycloud.secureid.model.SecurityAuditEvent
import com.egycloud.secureid.model.SecuritySession
import com.egycloud.secureid.model.TotpConfig
import com.egycloud.secureid.passkey.PasskeyManager
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.egycloud.secureid.recovery.AccountRecoveryManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PasskeyAndRecoveryTest {

    @Test
    fun `only credentials from the current security epoch appear active`() {
        val legacy = PasskeyCredentialRecord(active = true)
        assertTrue(legacy.effectiveForSecurityEpoch(0L).active)
        assertFalse(legacy.effectiveForSecurityEpoch(1L).active)
        assertFalse(legacy.effectiveForSecurityEpoch(null).active)
        val fresh = PasskeyCredentialRecord(active = true, securityEpoch = 1L)
        assertTrue(fresh.effectiveForSecurityEpoch(1L).active)
        assertFalse(fresh.effectiveForSecurityEpoch(0L).active)
        assertFalse(fresh.copy(active = false).effectiveForSecurityEpoch(1L).active)
    }

    private object NoopStore : SecureIdStore {
        override fun observeCredentials(uid: String): Flow<List<PasskeyCredentialRecord>> = emptyFlow()
        override suspend fun saveCredential(record: PasskeyCredentialRecord) {}
        override suspend fun renameCredential(uid: String, credentialId: String, newLabel: String) {}
        override suspend fun revokeCredential(uid: String, credentialId: String, revokedAtMs: Long) {}
        override fun observeSessions(uid: String): Flow<List<SecuritySession>> = emptyFlow()
        override suspend fun upsertSession(session: SecuritySession) {}
        override suspend fun revokeSession(uid: String, sessionId: String, revokedAtMs: Long, reason: String) {}
        override fun observeAuditEvents(uid: String): Flow<List<SecurityAuditEvent>> = emptyFlow()
        override suspend fun appendAuditEvent(event: SecurityAuditEvent) {}
        override suspend fun purgeOldAuditEvents(uid: String, olderThanMs: Long): Int = 0
        override fun observeRecoveryDocument(uid: String): Flow<RecoveryStateSnapshot> = emptyFlow()
        override suspend fun saveTotpMetadata(uid: String, config: TotpConfig) {}
        override suspend fun disableTotpMetadata(uid: String) {}
        override suspend fun saveRecoveryCodeHashes(uid: String, entries: List<RecoveryCodeHashEntry>, generatedAtMs: Long) {}
        override suspend fun markRecoveryCodeUsed(uid: String, codeId: String, usedAtMs: Long) {}
        override suspend fun savePrivacyConsent(uid: String, consent: PrivacyConsentState) {}
        override suspend fun createQrChallenge(challenge: QrChallenge) {}
        override suspend fun getQrChallenge(challengeHash: String): QrChallenge? = null
        override suspend fun consumeQrChallengeAtomic(
            challengeHash: String,
            consumerUid: String,
            expectedPurpose: QrChallengePurpose,
            nowMs: Long
        ): QrChallenge = error("unused")
        override suspend fun revokeQrChallenge(challengeHash: String) {}
        override suspend fun recordAgreementApproval(approval: AgreementApprovalRecord) {}
        override fun observeAgreementApprovals(contractId: String): Flow<List<AgreementApprovalRecord>> = emptyFlow()
        override suspend fun supersedeApprovalsForContract(contractId: String, currentSnapshotHash: String, supersededAtMs: Long) {}
        override suspend fun upsertAuthenticityProof(proof: AgreementAuthenticityProof) {}
        override suspend fun getAuthenticityProof(refCode: String): AgreementAuthenticityProof? = null
    }

    @Test
    fun `passkey mode reflects rp configuration honestly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val unconfiguredRp = object : PasskeyRpClient {
            override val isConfigured: Boolean = false
            override val relyingPartyId: String = ""
            override suspend fun fetchRegistrationOptions(firebaseIdToken: String, label: String) = Result.failure<String>(Exception())
            override suspend fun verifyRegistration(firebaseIdToken: String, registrationResponseJson: String, label: String) = Result.failure<PasskeyCredentialRecord>(Exception())
            override suspend fun fetchAuthenticationOptions(firebaseIdToken: String) = Result.failure<String>(Exception())
            override suspend fun verifyAuthentication(firebaseIdToken: String, authenticationResponseJson: String) = Result.failure<String>(Exception())
        }
        val configuredRp = object : PasskeyRpClient by unconfiguredRp {
            override val isConfigured: Boolean = true
            override val relyingPartyId: String = "secureid.egycloud.example"
        }

        val fallbackManager = PasskeyManager(context, NoopStore, unconfiguredRp)
        assertFalse(fallbackManager.isRpConfigured())
        assertEquals(PasskeyMode.LOCAL_KEYSTORE_FALLBACK, fallbackManager.currentPasskeyMode())

        val rpManager = PasskeyManager(context, NoopStore, configuredRp)
        assertTrue(rpManager.isRpConfigured())
        assertEquals(PasskeyMode.FIDO2_RP_CONFIGURED, rpManager.currentPasskeyMode())
    }

    @Test
    fun `rfc6238 totp validates known vector and drift window`() {
        val manager = AccountRecoveryManager(nowProvider = { 59_000L })
        // RFC 6238 SHA-1 test vector secret "12345678901234567890" -> Base32 GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ
        val rfcSecret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        // At t=59s (step 1), 6-digit RFC 6238 SHA1 value = 287082 (8-digit 94287082 % 1_000_000 = 287082)
        val codeAt59 = manager.computeTotpCode(rfcSecret, timeMs = 59_000L)
        assertEquals("287082", codeAt59)
        assertTrue(manager.verifyTotpCode(rfcSecret, "287082", timeMs = 59_000L))
        // Drift +/- 1 step (30s) still accepts; +/- 2 steps (120s away) rejects
        assertTrue(manager.verifyTotpCode(rfcSecret, "287082", timeMs = 65_000L))
        assertFalse(manager.verifyTotpCode(rfcSecret, "287082", timeMs = 150_000L))

        val uri = manager.buildOtpAuthUri(accountLabel = "ali@etafaqna.app", secretBase32 = rfcSecret)
        assertTrue(uri.startsWith("otpauth://totp/"))
        assertTrue(uri.contains("secret=$rfcSecret"))
    }

    @Test
    fun `recovery codes are salted hashed single use and trigger low supply warning`() {
        var now = 1_700_000_000_000L
        val manager = AccountRecoveryManager(nowProvider = { now })
        val batch = manager.generateRecoveryCodeBatch(count = 3)

        assertEquals(3, batch.plaintextCodesForSingleDisplay.size)
        assertEquals(3, batch.hashedEntries.size)
        batch.hashedEntries.forEachIndexed { idx, entry ->
            assertFalse(entry.hashHex.contains(batch.plaintextCodesForSingleDisplay[idx]))
            assertFalse(entry.used)
        }

        val firstPlain = batch.plaintextCodesForSingleDisplay[0]
        val matchedId = manager.findMatchingUnusedCodeId(firstPlain.lowercase().replace("-", " "), batch.hashedEntries)
        assertNotNull(matchedId)

        var currentEntries = manager.consumeCodeLocally(matchedId!!, batch.hashedEntries)
        // Reusing the same recovery code must fail
        assertNull(manager.findMatchingUnusedCodeId(firstPlain, currentEntries))

        val stateAfterOne = manager.evaluateState(currentEntries, batch.generatedAtMs)
        assertEquals(2, stateAfterOne.remainingCount)
        assertTrue(stateAfterOne.lowSupplyWarning)
        assertFalse(stateAfterOne.exhausted)

        // Consume remaining two codes
        val secondId = manager.findMatchingUnusedCodeId(batch.plaintextCodesForSingleDisplay[1], currentEntries)!!
        currentEntries = manager.consumeCodeLocally(secondId, currentEntries)
        val thirdId = manager.findMatchingUnusedCodeId(batch.plaintextCodesForSingleDisplay[2], currentEntries)!!
        currentEntries = manager.consumeCodeLocally(thirdId, currentEntries)

        val exhaustedState = manager.evaluateState(currentEntries, batch.generatedAtMs)
        assertEquals(0, exhaustedState.remainingCount)
        assertTrue(exhaustedState.exhausted)
    }

    @Test
    fun `totp rejects replayed step and recovery codes use pbkdf2 with legacy sha256 read compatibility`() {
        val manager = AccountRecoveryManager(nowProvider = { 59_000L })
        val rfcSecret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        val check1 = manager.verifyTotpCodeDetailed(rfcSecret, "287082", timeMs = 59_000L, lastUsedStep = -1L)
        assertTrue(check1.valid)
        assertEquals(1L, check1.matchedStep)

        val replay = manager.verifyTotpCodeDetailed(rfcSecret, "287082", timeMs = 59_000L, lastUsedStep = check1.matchedStep)
        assertFalse(replay.valid)
        assertEquals("TOTP_CODE_ALREADY_USED", replay.reason)

        val batch = manager.generateRecoveryCodeBatch(count = 2)
        assertTrue(batch.hashedEntries.all { it.hashHex.startsWith("pbkdf2_sha256_100k:") })

        // Legacy salted SHA-256 hash compatibility
        val legacyCode = "ABCDE-12345"
        val legacyClean = "ABCDE12345"
        val legacySalt = "deadbeef"
        val legacyEntry = RecoveryCodeHashEntry(
            codeId = "legacy_1",
            salt = legacySalt,
            hashHex = manager.sha256Hex("$legacySalt:$legacyClean"),
            used = false
        )
        assertEquals("legacy_1", manager.findMatchingUnusedCodeId(legacyCode, listOf(legacyEntry)))
    }

    @Test
    fun `audit trust source clearly separates server trusted client reported and legacy records`() {
        assertEquals("موثق بالخادم", AuditTrustSource.displayLabelAr(AuditTrustSource.SERVER_TRUSTED))
        assertEquals("مبلّغ من الجهاز (غير موثق)", AuditTrustSource.displayLabelAr(AuditTrustSource.CLIENT_REPORTED))
        assertEquals("سجل قديم غير موثوق", AuditTrustSource.displayLabelAr(AuditTrustSource.LEGACY_UNCLASSIFIED))
        assertEquals("سجل قديم غير موثوق", AuditTrustSource.displayLabelAr("UNKNOWN_VALUE"))

        val defaultEvent = SecurityAuditEvent()
        assertEquals(AuditTrustSource.CLIENT_REPORTED, defaultEvent.trustSource)
        assertEquals(false, defaultEvent.isLegacyReadOnly)

        val legacyEvent = SecurityAuditEvent(trustSource = AuditTrustSource.LEGACY_UNCLASSIFIED)
        assertEquals(true, legacyEvent.isLegacyReadOnly)

        val defaultContractLog = com.example.data.ContractAuditLog()
        assertEquals(AuditTrustSource.LEGACY_UNCLASSIFIED, defaultContractLog.trustSource)
        assertEquals(true, defaultContractLog.isLegacyReadOnly)

        assertEquals(false, AuditTrustSource.isLegacyReadOnly(AuditTrustSource.SERVER_TRUSTED))
        assertEquals(false, AuditTrustSource.isLegacyReadOnly(AuditTrustSource.CLIENT_REPORTED))
        assertEquals(true, AuditTrustSource.isLegacyReadOnly(AuditTrustSource.LEGACY_UNCLASSIFIED))
        assertEquals(true, AuditTrustSource.isLegacyReadOnly("UNKNOWN_VALUE"))
        assertEquals("للقراءة فقط", AuditTrustSource.readOnlyFlagLabelAr(AuditTrustSource.LEGACY_UNCLASSIFIED))
        assertEquals(null, AuditTrustSource.readOnlyFlagLabelAr(AuditTrustSource.SERVER_TRUSTED))
    }
}
