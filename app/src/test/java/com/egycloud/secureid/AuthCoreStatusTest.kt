package com.egycloud.secureid

import com.egycloud.secureid.auth.AuthCore
import com.egycloud.secureid.model.CategoryProofState
import com.egycloud.secureid.model.IdentityReviewStatus
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PasskeyMode
import com.egycloud.secureid.model.TotpConfig
import com.egycloud.secureid.model.VerificationCategory
import com.egycloud.secureid.model.VerificationTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthCoreStatusTest {

    @Test
    fun `unauthenticated user stays tier 0 with unverified categories`() {
        val input = AuthCore.AuthEvaluationInput(
            firebaseUid = null,
            email = null,
            passkeys = emptyList(),
            totpConfig = TotpConfig(enabled = false),
            legacyVerifiedPhone = null,
            isLegacyPhoneVerified = false,
            identityStatus = IdentityReviewStatus.UNVERIFIED
        )

        assertEquals(VerificationTier.TIER_0_UNAUTHENTICATED, AuthCore.computeTier(input))
        val categories = AuthCore.evaluateVerificationCategories(input)
        assertEquals(7, categories.size)
        val account = categories.first { it.category == VerificationCategory.ACCOUNT_AUTHENTICATION }
        val phone = categories.first { it.category == VerificationCategory.PHONE_NUMBER_OWNERSHIP }
        assertEquals(CategoryProofState.UNVERIFIED, account.state)
        assertEquals(CategoryProofState.OPTIONAL_NOT_VERIFIED, phone.state)
        assertEquals(AuthCore.UNVERIFIED_PHONE_LABEL_AR, phone.detailAr)
    }

    @Test
    fun `google auth alone does not verify phone legal id or device credentials`() {
        val input = AuthCore.AuthEvaluationInput(
            firebaseUid = "uid_user_1",
            email = "user@example.com",
            passkeys = emptyList(),
            totpConfig = TotpConfig(enabled = false),
            legacyVerifiedPhone = null,
            isLegacyPhoneVerified = false,
            identityStatus = IdentityReviewStatus.UNVERIFIED
        )

        assertEquals(VerificationTier.TIER_1_ACCOUNT_AUTHENTICATED, AuthCore.computeTier(input))
        val byCat = AuthCore.evaluateVerificationCategories(input).associateBy { it.category }

        assertEquals(CategoryProofState.VERIFIED, byCat[VerificationCategory.ACCOUNT_AUTHENTICATION]?.state)
        assertEquals(CategoryProofState.UNVERIFIED, byCat[VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION]?.state)
        assertEquals(CategoryProofState.OPTIONAL_NOT_VERIFIED, byCat[VerificationCategory.PHONE_NUMBER_OWNERSHIP]?.state)
        assertEquals(CategoryProofState.UNVERIFIED, byCat[VerificationCategory.LEGAL_IDENTITY_VERIFICATION]?.state)
        assertEquals(CategoryProofState.UNVERIFIED, byCat[VerificationCategory.AGREEMENT_PARTICIPATION]?.state)
        assertEquals(CategoryProofState.UNVERIFIED, byCat[VerificationCategory.AGREEMENT_APPROVAL]?.state)
        assertEquals(CategoryProofState.UNVERIFIED, byCat[VerificationCategory.ELECTRONIC_SIGNATURE]?.state)
    }

    @Test
    fun `local keystore passkey stays honestly local device only while FIDO2 RP is verified`() {
        val localKeyInput = AuthCore.AuthEvaluationInput(
            firebaseUid = "uid_1",
            email = "a@b.com",
            passkeys = listOf(
                PasskeyCredentialRecord(
                    credentialId = "lk_1",
                    uid = "uid_1",
                    label = "Pixel Keystore",
                    mode = PasskeyMode.LOCAL_KEYSTORE_FALLBACK.wireValue,
                    active = true
                )
            ),
            totpConfig = TotpConfig(enabled = false),
            legacyVerifiedPhone = "+201001234567",
            isLegacyPhoneVerified = true,
            identityStatus = IdentityReviewStatus.VERIFIED_ID_SELFIE,
            agreementParticipationCount = 2,
            activeAgreementApprovalCount = 1,
            signatureCount = 1
        )

        assertEquals(VerificationTier.TIER_3_LOCAL_ID_CHECKED, AuthCore.computeTier(localKeyInput))
        val byCat = AuthCore.evaluateVerificationCategories(localKeyInput).associateBy { it.category }
        assertEquals(CategoryProofState.LOCAL_DEVICE_ONLY, byCat[VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION]?.state)
        assertEquals(CategoryProofState.LOCAL_DEVICE_ONLY, byCat[VerificationCategory.LEGAL_IDENTITY_VERIFICATION]?.state)
        assertTrue(byCat[VerificationCategory.PHONE_NUMBER_OWNERSHIP]?.isLegacyPreserved == true)
        assertEquals(CategoryProofState.VERIFIED, byCat[VerificationCategory.PHONE_NUMBER_OWNERSHIP]?.state)

        val fidoInput = localKeyInput.copy(
            passkeys = listOf(
                PasskeyCredentialRecord(
                    credentialId = "fido_1",
                    uid = "uid_1",
                    label = "Pixel Passkey",
                    mode = PasskeyMode.FIDO2_RP_CONFIGURED.wireValue,
                    active = true
                )
            )
        )
        val fidoByCat = AuthCore.evaluateVerificationCategories(fidoInput).associateBy { it.category }
        assertEquals(CategoryProofState.VERIFIED, fidoByCat[VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION]?.state)
        assertFalse(fidoByCat[VerificationCategory.LEGAL_IDENTITY_VERIFICATION]?.state == CategoryProofState.VERIFIED)
    }
}
