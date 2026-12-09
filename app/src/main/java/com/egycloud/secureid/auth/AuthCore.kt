package com.egycloud.secureid.auth

import com.egycloud.secureid.model.CategoryProofState
import com.egycloud.secureid.model.CategoryStatusItem
import com.egycloud.secureid.model.IdentityReviewStatus
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PasskeyMode
import com.egycloud.secureid.model.TotpConfig
import com.egycloud.secureid.model.VerificationCategory
import com.egycloud.secureid.model.VerificationTier

/**
 * AuthCore strictly isolates the 7 verification categories so one proof never masquerades
 * as another. Also computes honest VerificationTier and legacy read-only phone status.
 */
object AuthCore {

    const val UNVERIFIED_PHONE_LABEL_AR = "رقم الهاتف غير موثق"

    data class AuthEvaluationInput(
        val firebaseUid: String?,
        val email: String?,
        val passkeys: List<PasskeyCredentialRecord>,
        val totpConfig: TotpConfig,
        val legacyVerifiedPhone: String?,
        val isLegacyPhoneVerified: Boolean,
        val identityStatus: IdentityReviewStatus,
        val agreementParticipationCount: Int = 0,
        val activeAgreementApprovalCount: Int = 0,
        val signatureCount: Int = 0
    )

    fun evaluateVerificationCategories(input: AuthEvaluationInput): List<CategoryStatusItem> {
        val activePasskeys = input.passkeys.filter { it.active }
        val hasFido2RpPasskey = activePasskeys.any { it.mode == PasskeyMode.FIDO2_RP_CONFIGURED.wireValue }
        val hasLocalKeystorePasskey = activePasskeys.any { it.mode == PasskeyMode.LOCAL_KEYSTORE_FALLBACK.wireValue }

        val accountStatus = if (!input.firebaseUid.isNullOrBlank()) {
            CategoryStatusItem(
                category = VerificationCategory.ACCOUNT_AUTHENTICATION,
                state = CategoryProofState.VERIFIED,
                detailAr = "حساب Google نشط (${input.email ?: input.firebaseUid.take(8)})"
            )
        } else {
            CategoryStatusItem(
                category = VerificationCategory.ACCOUNT_AUTHENTICATION,
                state = CategoryProofState.UNVERIFIED,
                detailAr = "يلزم تسجيل الدخول بحساب Google"
            )
        }

        val serverTotpActive = input.totpConfig.enabled && input.totpConfig.isServerBacked
        val localTotpOnly = input.totpConfig.enabled && !input.totpConfig.isServerBacked
        val deviceStatus = when {
            hasFido2RpPasskey && serverTotpActive -> CategoryStatusItem(
                category = VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION,
                state = CategoryProofState.VERIFIED,
                detailAr = "مفتاح مرور FIDO2 معتمد + مصادقة TOTP محمية على الخادم"
            )
            hasFido2RpPasskey -> CategoryStatusItem(
                category = VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION,
                state = CategoryProofState.VERIFIED,
                detailAr = "مفتاح مرور FIDO2 نشط (${activePasskeys.size})"
            )
            serverTotpActive -> CategoryStatusItem(
                category = VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION,
                state = CategoryProofState.VERIFIED,
                detailAr = buildString {
                    append("مصادقة TOTP مشفرة على الخادم (AES-256-GCM)")
                    if (hasLocalKeystorePasskey) append(" + مفتاح أجهزة محلي")
                }
            )
            hasLocalKeystorePasskey || localTotpOnly -> CategoryStatusItem(
                category = VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION,
                state = CategoryProofState.LOCAL_DEVICE_ONLY,
                detailAr = buildString {
                    if (hasLocalKeystorePasskey) append("مفتاح أجهزة محلي (Keystore EC P-256)")
                    if (hasLocalKeystorePasskey && localTotpOnly) append(" + ")
                    if (localTotpOnly) append("مصادقة TOTP محلية مشفرة على الجهاز فقط")
                }
            )
            else -> CategoryStatusItem(
                category = VerificationCategory.DEVICE_CREDENTIAL_AUTHENTICATION,
                state = CategoryProofState.UNVERIFIED,
                detailAr = "لم يتم تفعيل Passkey أو TOTP بعد"
            )
        }

        val phoneStatus = if (input.isLegacyPhoneVerified && !input.legacyVerifiedPhone.isNullOrBlank()) {
            CategoryStatusItem(
                category = VerificationCategory.PHONE_NUMBER_OWNERSHIP,
                state = CategoryProofState.VERIFIED,
                detailAr = "توثيق سابق محفوظ للقراءة فقط: ${input.legacyVerifiedPhone}",
                isLegacyPreserved = true
            )
        } else {
            CategoryStatusItem(
                category = VerificationCategory.PHONE_NUMBER_OWNERSHIP,
                state = CategoryProofState.OPTIONAL_NOT_VERIFIED,
                detailAr = UNVERIFIED_PHONE_LABEL_AR
            )
        }

        val identityCategory = when (input.identityStatus) {
            IdentityReviewStatus.VERIFIED_ID_SELFIE -> CategoryStatusItem(
                category = VerificationCategory.LEGAL_IDENTITY_VERIFICATION,
                state = CategoryProofState.LOCAL_DEVICE_ONLY,
                detailAr = "تم فحص المستند والتقاط سيلفي محلي (تموضع الوجه فقط — دون مطابقة بيومترية أو توثيق حكومي)"
            )
            IdentityReviewStatus.MANUALLY_REVIEWED -> CategoryStatusItem(
                category = VerificationCategory.LEGAL_IDENTITY_VERIFICATION,
                state = CategoryProofState.VERIFIED,
                detailAr = "مستند هوية مراجع يدويًا"
            )
            IdentityReviewStatus.PENDING_REVIEW -> CategoryStatusItem(
                category = VerificationCategory.LEGAL_IDENTITY_VERIFICATION,
                state = CategoryProofState.PENDING_REVIEW,
                detailAr = "بانتظار استكمال مراجعة المستند"
            )
            IdentityReviewStatus.REJECTED -> CategoryStatusItem(
                category = VerificationCategory.LEGAL_IDENTITY_VERIFICATION,
                state = CategoryProofState.REJECTED,
                detailAr = "فحص الهوية مرفوض — يرجى إعادة المحاولة بصورة أوضح"
            )
            IdentityReviewStatus.UNVERIFIED -> CategoryStatusItem(
                category = VerificationCategory.LEGAL_IDENTITY_VERIFICATION,
                state = CategoryProofState.UNVERIFIED,
                detailAr = "لم يُجرَ فحص هوية محلي بعد"
            )
        }

        val participationCategory = CategoryStatusItem(
            category = VerificationCategory.AGREEMENT_PARTICIPATION,
            state = if (input.agreementParticipationCount > 0) CategoryProofState.VERIFIED else CategoryProofState.UNVERIFIED,
            detailAr = if (input.agreementParticipationCount > 0) {
                "مشارك في ${input.agreementParticipationCount} اتفاق/اتفاقات"
            } else {
                "لا توجد مشاركة مسجلة بعد"
            }
        )

        val approvalCategory = CategoryStatusItem(
            category = VerificationCategory.AGREEMENT_APPROVAL,
            state = if (input.activeAgreementApprovalCount > 0) CategoryProofState.VERIFIED else CategoryProofState.UNVERIFIED,
            detailAr = if (input.activeAgreementApprovalCount > 0) {
                "${input.activeAgreementApprovalCount} موافقة نشطة مرتبطة بنسخة البنود"
            } else {
                "تُطلب عند تأكيد بنود كل اتفاق"
            }
        )

        val signatureCategory = CategoryStatusItem(
            category = VerificationCategory.ELECTRONIC_SIGNATURE,
            state = if (input.signatureCount > 0) CategoryProofState.VERIFIED else CategoryProofState.UNVERIFIED,
            detailAr = if (input.signatureCount > 0) {
                "${input.signatureCount} توقيع/توقيعات إلكترونية مسجلة"
            } else {
                "لم يتم توقيع اتفاقات بعد"
            }
        )

        return listOf(
            accountStatus,
            deviceStatus,
            phoneStatus,
            identityCategory,
            participationCategory,
            approvalCategory,
            signatureCategory
        )
    }

    fun computeTier(input: AuthEvaluationInput): VerificationTier {
        if (input.firebaseUid.isNullOrBlank()) return VerificationTier.TIER_0_UNAUTHENTICATED
        val hasDeviceProtection = input.passkeys.any { it.active } || input.totpConfig.enabled
        val hasLocalId = input.identityStatus == IdentityReviewStatus.VERIFIED_ID_SELFIE ||
            input.identityStatus == IdentityReviewStatus.MANUALLY_REVIEWED
        return when {
            hasDeviceProtection && hasLocalId -> VerificationTier.TIER_3_LOCAL_ID_CHECKED
            hasDeviceProtection -> VerificationTier.TIER_2_DEVICE_PROTECTED
            else -> VerificationTier.TIER_1_ACCOUNT_AUTHENTICATED
        }
    }
}
