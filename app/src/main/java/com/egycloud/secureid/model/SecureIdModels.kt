package com.egycloud.secureid.model

/**
 * The 7 strictly separated verification categories enforced by Egy Cloud Secure ID.
 * A credential in one category MUST NEVER be treated as proof in another category.
 */
enum class VerificationCategory(
    val titleAr: String,
    val descriptionAr: String
) {
    ACCOUNT_AUTHENTICATION(
        titleAr = "مصادقة الحساب",
        descriptionAr = "تسجيل الدخول الأساسي عبر Google و Firebase UID"
    ),
    DEVICE_CREDENTIAL_AUTHENTICATION(
        titleAr = "مصادقة الجهاز ومفاتيح المرور",
        descriptionAr = "مفاتيح Passkeys (FIDO2) أو مفتاح الأجهزة المحلي + المصادقة الثنائية TOTP"
    ),
    PHONE_NUMBER_OWNERSHIP(
        titleAr = "ملكية رقم الهاتف (اختياري)",
        descriptionAr = "سجل تاريخي اختياري — غيابه يعني أن رقم الهاتف غير موثق"
    ),
    LEGAL_IDENTITY_VERIFICATION(
        titleAr = "فحص الهوية الوطنية / الجواز",
        descriptionAr = "فحص مستند الهوية والتقاط سيلفي محلي (تموضع الوجه فقط، دون مطابقة 1:1 أو توثيق حكومي)"
    ),
    AGREEMENT_PARTICIPATION(
        titleAr = "المشاركة في الاتفاق",
        descriptionAr = "الانضمام الفعلي لأطراف العقد عبر رمز الدعوة أو QR"
    ),
    AGREEMENT_APPROVAL(
        titleAr = "الموافقة الصريحة على البنود",
        descriptionAr = "تأكيد مراجعة النسخة الحالية من البنود والمرفقات بمصادقة حديثة"
    ),
    ELECTRONIC_SIGNATURE(
        titleAr = "التوقيع الإلكتروني",
        descriptionAr = "توقيع رقمي مقترن ببصمة SHA-256 لمحتوى العقد"
    )
}

enum class CategoryProofState(val badgeLabelAr: String) {
    VERIFIED("موثق / نشط"),
    LOCAL_DEVICE_ONLY("محلي على الجهاز فقط"),
    OPTIONAL_NOT_VERIFIED("اختياري — غير موثق"),
    PENDING_REVIEW("قيد المراجعة"),
    UNVERIFIED("غير موثق"),
    REJECTED("مرفوض")
}

data class CategoryStatusItem(
    val category: VerificationCategory,
    val state: CategoryProofState,
    val detailAr: String,
    val isLegacyPreserved: Boolean = false
)

enum class VerificationTier(val labelAr: String) {
    TIER_0_UNAUTHENTICATED("غير مسجل"),
    TIER_1_ACCOUNT_AUTHENTICATED("حساب Google موثق"),
    TIER_2_DEVICE_PROTECTED("حساب + مفتاح جهاز / 2FA"),
    TIER_3_LOCAL_ID_CHECKED("فحص هوية محلي مكتمل")
}

enum class IdentityReviewStatus(val wireValue: String, val labelAr: String) {
    UNVERIFIED("unverified", "غير موثق بعد"),
    PENDING_REVIEW("pending_review", "بانتظار المراجعة"),
    MANUALLY_REVIEWED("manually_reviewed", "تمت المراجعة اليدوية"),
    VERIFIED_ID_SELFIE("verified_id_selfie", "فحص هوية وسيلفي محلي مكتمل"),
    REJECTED("rejected", "مرفوض — يلزم إعادة الفحص");

    companion object {
        fun fromWire(value: String?): IdentityReviewStatus =
            entries.firstOrNull { it.wireValue == value } ?: UNVERIFIED
    }
}

enum class IdDocumentType(val wireValue: String, val labelAr: String) {
    EGYPT_NATIONAL_ID("EGYPT_NATIONAL_ID", "بطاقة رقم قومي مصرية (14 رقم)"),
    PASSPORT("PASSPORT", "جواز سفر ساري"),
    OTHER_ID("OTHER_ID", "بطاقة هوية / إقامة معتمدة");

    companion object {
        fun fromWire(value: String?): IdDocumentType = when (value?.trim()) {
            "EGYPTIAN_NATIONAL_ID" -> EGYPT_NATIONAL_ID
            else -> entries.firstOrNull { it.wireValue == value?.trim() } ?: EGYPT_NATIONAL_ID
        }
    }
}

enum class PasskeyMode(val wireValue: String, val labelAr: String) {
    FIDO2_RP_CONFIGURED("FIDO2_RP_CONFIGURED", "Passkey FIDO2 / WebAuthn (خادم معتمد)"),
    LOCAL_KEYSTORE_FALLBACK("LOCAL_KEYSTORE_FALLBACK", "مفتاح عتادي محلي (Keystore EC P-256)")
}

enum class HardwareKeyBacking(val labelAr: String) {
    STRONGBOX("عتاد معزول StrongBox HSM"),
    TRUSTED_ENVIRONMENT("بيئة موثوقة TEE / Keystore"),
    SOFTWARE_OR_UNKNOWN("مفتاح برمجي / غير مؤكد العتاد"),
    UNKNOWN("غير محدد")
}

data class PasskeyCredentialRecord(
    val credentialId: String = "",
    val uid: String = "",
    val label: String = "",
    val mode: String = PasskeyMode.LOCAL_KEYSTORE_FALLBACK.wireValue,
    val rpId: String = "",
    val publicKeyFingerprint: String = "",
    val deviceName: String = "",
    val hardwareBacking: String = HardwareKeyBacking.UNKNOWN.name,
    val active: Boolean = true,
    val createdAtMs: Long = 0L,
    val lastUsedAtMs: Long = 0L,
    val revokedAtMs: Long? = null,
    // Missing historical metadata is epoch zero. A reset increments the
    // server-owned profile epoch, invalidating credentials from older epochs.
    val securityEpoch: Long = 0L
) {
    fun effectiveForSecurityEpoch(currentEpoch: Long?): PasskeyCredentialRecord =
        copy(active = active && currentEpoch != null && securityEpoch == currentEpoch)
}

data class SecuritySession(
    val sessionId: String = "",
    val uid: String = "",
    val deviceLabel: String = "",
    val platform: String = "Android",
    val authMethod: String = "GOOGLE_FIREBASE",
    val active: Boolean = true,
    val isCurrentDevice: Boolean = false,
    val createdAtMs: Long = 0L,
    val lastActiveAtMs: Long = 0L,
    val lastFreshAuthAtMs: Long = 0L,
    val revokedAtMs: Long? = null,
    val revokedReason: String? = null
)

data class TotpConfig(
    val enabled: Boolean = false,
    val issuer: String = "Egy Cloud Secure ID",
    val accountLabel: String = "",
    val secretBase32Local: String = "",
    val secretFingerprint: String = "",
    val digits: Int = 6,
    val periodSeconds: Int = 30,
    val configuredAtMs: Long = 0L,
    val isServerBacked: Boolean = false
)

data class RecoveryCodeHashEntry(
    val codeId: String = "",
    val salt: String = "",
    val hashHex: String = "",
    val used: Boolean = false,
    val usedAtMs: Long? = null
)

data class RecoveryCodeBatch(
    val plaintextCodesForSingleDisplay: List<String> = emptyList(),
    val hashedEntries: List<RecoveryCodeHashEntry> = emptyList(),
    val generatedAtMs: Long = 0L
)

data class RecoveryCodeState(
    val totalGenerated: Int = 0,
    val remainingCount: Int = 0,
    val lowSupplyWarning: Boolean = false,
    val exhausted: Boolean = false,
    val lastGeneratedAtMs: Long = 0L
)

enum class QrChallengePurpose(
    val wireValue: String,
    val labelAr: String,
    val defaultTtlSeconds: Long,
    val requiresFreshAuthToConsume: Boolean
) {
    AGREEMENT_INVITATION("AGREEMENT_INVITATION", "دعوة للانضمام إلى اتفاق", 120L, false),
    AGREEMENT_PARTICIPATION("AGREEMENT_PARTICIPATION", "تأكيد المشاركة في الاتفاق", 120L, false),
    CROSS_DEVICE_SESSION_AUTH("CROSS_DEVICE_SESSION_AUTH", "تفويض جلسة على جهاز آخر", 120L, true),
    ACCOUNT_LINKING("ACCOUNT_LINKING", "ربط جهاز أو اعتماد حساب", 120L, true),
    IN_PERSON_CONFIRMATION("IN_PERSON_CONFIRMATION", "تأكيد حضور وتقابل الطرفين", 120L, true),
    AGREEMENT_APPROVAL("AGREEMENT_APPROVAL", "موافقة فورية على بنود الاتفاق", 120L, true),
    AGREEMENT_AUTHENTICITY("AGREEMENT_AUTHENTICITY", "التحقق من صحة ووثوقية الاتفاق", 365L * 24L * 3600L, false);

    companion object {
        fun fromWire(value: String?): QrChallengePurpose? =
            entries.firstOrNull { it.wireValue == value }
    }
}

enum class QrChallengeStatus(val wireValue: String) {
    ACTIVE("ACTIVE"),
    CONSUMED("CONSUMED"),
    EXPIRED("EXPIRED"),
    REVOKED("REVOKED")
}

data class QrChallenge(
    val challengeHash: String = "",
    val tokenForCreatorQrOnly: String = "",
    val purpose: String = QrChallengePurpose.AGREEMENT_INVITATION.wireValue,
    val issuerUid: String = "",
    val issuerDisplayName: String = "",
    val targetContractId: String? = null,
    val targetSessionId: String? = null,
    val targetInviteCode: String? = null,
    val agreementSnapshotHash: String? = null,
    val agreementVersion: Long? = null,
    val authenticityRefCode: String? = null,
    val status: String = QrChallengeStatus.ACTIVE.wireValue,
    val createdAtMs: Long = 0L,
    val expiresAtMs: Long = 0L,
    val consumedAtMs: Long? = null,
    val consumedByUid: String? = null
) {
    val purposeEnum: QrChallengePurpose?
        get() = QrChallengePurpose.fromWire(purpose)

    fun isExpiredAt(nowMs: Long): Boolean = expiresAtMs > 0L && nowMs >= expiresAtMs
}

data class QrPayload(
    val purpose: QrChallengePurpose,
    val token: String = "",
    val challengeHash: String = "",
    val authenticityRefCode: String? = null,
    val rawUri: String = ""
)

sealed interface QrConsumeValidationResult {
    data class Valid(
        val challenge: QrChallenge,
        val payload: QrPayload
    ) : QrConsumeValidationResult

    data class Invalid(
        val code: String,
        val reasonAr: String
    ) : QrConsumeValidationResult
}

data class AgreementCanonicalInput(
    val contractType: String,
    val title: String,
    val terms: String,
    val amount: Double?,
    val currency: String,
    val dueDate: String?,
    val version: Long,
    val attachmentHashes: List<String>
)

data class AgreementApprovalRecord(
    val approvalId: String = "",
    val contractId: String = "",
    val uid: String = "",
    val approverName: String = "",
    val snapshotHash: String = "",
    val version: Long = 1L,
    val attachmentHashes: List<String> = emptyList(),
    val authMethod: String = "",
    val status: String = "ACTIVE", // ACTIVE or SUPERSEDED
    val approvedAtMs: Long = 0L,
    val supersededAtMs: Long? = null
)

data class AgreementAuthenticityProof(
    val refCode: String = "",
    val contractId: String = "",
    val agreementTitle: String = "",
    val contractType: String = "",
    val snapshotHash: String = "",
    val exportedPdfSha256: String? = null,
    val exportedPdfSha256History: List<String> = emptyList(),
    val version: Long = 1L,
    val status: String = "",
    val signatureCount: Long = 0L,
    val approvalCount: Long = 0L,
    val revoked: Boolean = false,
    val updatedAtMs: Long = 0L
) {
    fun buildVerifyUrl(rpBaseUrl: String = ""): String {
        val cleanBase = rpBaseUrl.trim().trimEnd('/')
        return if (cleanBase.startsWith("https://")) {
            "$cleanBase/verify?ref=$refCode&h=${snapshotHash}"
        } else {
            "etafaqna://verify?ref=$refCode&h=${snapshotHash}"
        }
    }

    val verifyUrl: String
        get() = buildVerifyUrl()
}

enum class AuthenticityVerdict(val labelAr: String) {
    RECORD_VERIFIED("سجل موثق وصالح"),
    DOCUMENT_UNVERIFIED("لا يمكن التحقق من أصالة ملف PDF؛ بصمته غير موثقة"),
    PARTIAL_SNAPSHOT_MATCH("مطابقة جزئية فقط للرابط القديم ولا تثبت تطابق العقد"),
    DOCUMENT_MATCH("الملف مطابق تمامًا للسجل الموثق ✓"),
    DOCUMENT_MISMATCH_TAMPERED("تحذير: الملف غير مطابق للسجل الموثق (تم تعديله أو ملف مختلف)!"),
    AGREEMENT_SUPERSEDED("هذا الإصدار قديم — يوجد إصدار أحدث في السجل"),
    AGREEMENT_REVOKED("تم إلغاء أو سحب شهادة هذا الاتفاق"),
    NOT_FOUND("لم يتم العثور على شهادة بهذا المرجع"),
    UNAVAILABLE_OFFLINE("التحقق غير متاح حاليًا بدون اتصال بالإنترنت")
}

data class AuthenticityVerificationReport(
    val verdict: AuthenticityVerdict,
    val refCode: String,
    val proof: AgreementAuthenticityProof? = null,
    val presentedDocumentSha256: String? = null,
    val detailAr: String = verdict.labelAr
)

object AuditTrustSource {
    const val SERVER_TRUSTED = "SERVER_TRUSTED"
    const val CLIENT_REPORTED = "CLIENT_REPORTED"
    const val LEGACY_UNCLASSIFIED = "LEGACY_UNCLASSIFIED"

    fun normalize(source: String?): String = when (source) {
        SERVER_TRUSTED -> SERVER_TRUSTED
        CLIENT_REPORTED -> CLIENT_REPORTED
        else -> LEGACY_UNCLASSIFIED
    }

    fun displayLabelAr(source: String?): String = when (source) {
        SERVER_TRUSTED -> "موثق بالخادم"
        CLIENT_REPORTED -> "مبلّغ من الجهاز (غير موثق)"
        else -> "سجل قديم غير موثوق"
    }

    fun isLegacyReadOnly(source: String?): Boolean =
        normalize(source) == LEGACY_UNCLASSIFIED

    fun readOnlyFlagLabelAr(source: String?): String? =
        if (isLegacyReadOnly(source)) "للقراءة فقط" else null

    fun tierTitleAr(source: String?): String = when (normalize(source)) {
        SERVER_TRUSTED -> "سجلات موثقة بالخادم"
        CLIENT_REPORTED -> "أحداث مبلّغة من الجهاز (غير موثقة)"
        else -> "سجلات قديمة غير موثوقة · للقراءة فقط"
    }

    fun tierDescriptionAr(source: String?): String = when (normalize(source)) {
        SERVER_TRUSTED -> "صادرة عن الخادم فقط ومحمية من التعديل أو الحذف من الجهاز."
        CLIENT_REPORTED -> "نشاط مسجّل من الجهاز للإضافة فقط، ولا يُعد دليلًا خادميًا موثقًا."
        else -> "أرشيف تاريخي قديم غير موثوق — معروض للقراءة فقط ومغلق ضد الكتابة والتعديل والحذف."
    }
}

data class SecurityAuditEvent(
    val eventId: String = "",
    val uid: String = "",
    val eventType: String = "",
    val category: String = "",
    val titleAr: String = "",
    val detailAr: String = "",
    val severity: String = "INFO", // INFO, ALERT, CRITICAL
    val trustSource: String = AuditTrustSource.CLIENT_REPORTED,
    val createdAtMs: Long = 0L
) {
    val isLegacyReadOnly: Boolean
        get() = AuditTrustSource.isLegacyReadOnly(trustSource)
}

data class PrivacyConsentState(
    val consentAccepted: Boolean = false,
    val consentVersion: String = "2026.1",
    val acceptedAtMs: Long = 0L,
    val retentionDays: Int = 90
)

data class IdentityQualityEvaluation(
    val acceptable: Boolean,
    val widthPx: Int,
    val heightPx: Int,
    val meanLuminance: Double,
    val glareRatio: Double,
    val sharpnessScore: Double,
    val failureReasonAr: String? = null
)

data class IdentityValidationResult(
    val docType: IdDocumentType,
    val normalizedNumberMasked: String?,
    val extractedDobIso: String?,
    val extractedExpiryIso: String?,
    val isExpired: Boolean,
    val hasDuplicateDigest: Boolean,
    val suspiciousIndicators: List<String>,
    val quality: IdentityQualityEvaluation?,
    val recommendedStatus: IdentityReviewStatus,
    val documentDigestHash: String?,
    val summaryAr: String
)
