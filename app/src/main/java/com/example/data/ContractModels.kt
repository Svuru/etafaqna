package com.example.data

import androidx.annotation.Keep
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HomeWork
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ContractType(
    val displayLabel: String,
    val shortLabel: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
    val defaultTermsTemplate: String
) {
    PROMISSORY_NOTE(
        displayLabel = "كمبيالة / إقرار دين",
        shortLabel = "كمبيالة",
        icon = Icons.Rounded.Payments,
        containerColor = Color(0xFFFFF0E5),
        contentColor = Color(0xFFD2834C),
        defaultTermsTemplate = "أقر أنا الموقّع أدناه بأنني مدين بالمبلغ الموضح أعلاه، وأتعهد بسداده كاملًا في الموعد المحدد دون إخلال، مع الاحتفاظ بحق الطرفين في هذا السجل الموثق."
    ),
    LOAN(
        displayLabel = "عقد قرض / سلفة",
        shortLabel = "قرض",
        icon = Icons.Rounded.AccountBalance,
        containerColor = Color(0xFFEEEDFF),
        contentColor = Color(0xFF8176D0),
        defaultTermsTemplate = "اتفق الطرفان على تقديم مبلغ السلفة المذكور أعلاه كقرض حسن، على أن يتم رده في التاريخ المتفق عليه أو وفق جدول الدفعات الموضح هنا."
    ),
    RENTAL(
        displayLabel = "عقد إيجار",
        shortLabel = "إيجار",
        icon = Icons.Rounded.HomeWork,
        containerColor = Color(0xFFE9F3F5),
        contentColor = Color(0xFF548C9B),
        defaultTermsTemplate = "اتفق المؤجر والمستأجر على تأجير العين الموصوفة بالمواصفات المذكورة، مقابل القيمة الإيجارية وموعد الاستحقاق المحددين، مع التزام الطرفين بالحفاظ على العين وتسليمها بالحالة المتفق عليها."
    ),
    BORROW(
        displayLabel = "استعارة غرض",
        shortLabel = "استعارة",
        icon = Icons.AutoMirrored.Rounded.OpenInNew,
        containerColor = Color(0xFFE9F3F5),
        contentColor = Color(0xFF548C9B),
        defaultTermsTemplate = "أقر باستلام الغرض الموصوف على سبيل الاستعارة وبحالة سليمة، وأتعهد بإعادته بنفس الحالة في الموعد المحدد."
    ),
    SALE(
        displayLabel = "عقد بيع",
        shortLabel = "بيع",
        icon = Icons.Rounded.Storefront,
        containerColor = Color(0xFFFFF0E5),
        contentColor = Color(0xFFD2834C),
        defaultTermsTemplate = "اتفق البائع والمشتري على بيع المبيع الموصوف مقابل الثمن المتفق عليه، على أن يتم التسليم والسداد وفق الموعد والشروط الموضحة."
    ),
    WORK(
        displayLabel = "اتفاق عمل / خدمة",
        shortLabel = "عمل",
        icon = Icons.Rounded.AutoAwesome,
        containerColor = Color(0xFFEEEDFF),
        contentColor = Color(0xFF8176D0),
        defaultTermsTemplate = "اتفق الطرفان على تنفيذ الخدمة أو العمل الموضح بمواصفاته، مقابل الأتعاب المحددة، على أن يتم التسليم في الموعد المتفق عليه."
    ),
    GROUP(
        displayLabel = "اتفاق مجموعة / جمعية",
        shortLabel = "مجموعة",
        icon = Icons.Rounded.Groups,
        containerColor = Color(0xFFEFF3E9),
        contentColor = Color(0xFF597B54),
        defaultTermsTemplate = "اتفق أعضاء المجموعة على المشاركة في هذا الاتفاق وفق القيمة والموعد المحددين، مع الالتزام الكامل بالسداد والتسليم في المواعيد."
    ),
    GENERAL(
        displayLabel = "اتفاق عام",
        shortLabel = "عام",
        icon = Icons.Rounded.Description,
        containerColor = Color(0xFFEFF3E9),
        contentColor = Color(0xFF597B54),
        defaultTermsTemplate = ""
    );

    companion object {
        fun fromRaw(raw: String?): ContractType {
            return entries.firstOrNull { it.name == raw } ?: GENERAL
        }
    }
}

enum class ContractStatus(
    val displayLabel: String,
    val badgeBg: Color,
    val badgeFg: Color
) {
    DRAFT("مسودة", Color(0xFFF1F2ED), Color(0xFF777A73)),
    PENDING_APPROVALS("بانتظار الموافقات", Color(0xFFFFF0E4), Color(0xFFC47B3D)),
    SIGNED("موقع ومقفل", Color(0xFFE9F2E4), Color(0xFF3F6240)),
    COMPLETED("مكتمل", Color(0xFFE8F1E2), Color(0xFF597B54));

    val isLockedForEdits: Boolean
        get() = this == SIGNED || this == COMPLETED

    companion object {
        fun fromRaw(raw: String?): ContractStatus {
            return entries.firstOrNull { it.name == raw } ?: DRAFT
        }
    }
}

enum class PaymentMemoStatus(
    val displayLabel: String,
    val badgeBg: Color,
    val badgeFg: Color
) {
    PENDING("مستحق للدفع", Color(0xFFFFF0E4), Color(0xFFC47B3D)),
    PAID("تم السداد", Color(0xFFE9F2E4), Color(0xFF3F6240));

    companion object {
        fun fromRaw(raw: String?): PaymentMemoStatus {
            return entries.firstOrNull { it.name == raw } ?: PENDING
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    // Legacy phone / WhatsApp fields preserved read-only for backward compatibility
    val phoneNumber: String? = null,
    val phoneVerified: Boolean = false,
    val whatsappVerified: Boolean = false,
    val whatsappPhoneNumber: String? = null,
    val whatsappPhoneHash: String? = null,
    val whatsappVerifiedAt: Timestamp? = null,
    val verificationMethod: String? = null,
    // Honest identity verification fields (on-device ML Kit review, never claimed as gov KYC)
    val verificationStatus: String = "unverified",
    val verificationIdHash: String? = null,
    val identityDocType: String? = null,
    val identityDocumentDigest: String? = null,
    val identityReviewNote: String? = null,
    // Egy Cloud Secure ID state
    val totpEnabled: Boolean = false,
    val passkeyCount: Long = 0L,
    val securityEpoch: Long = 0L,
    val privacyConsentAccepted: Boolean = false,
    val privacyConsentVersion: String? = null,
    val privacyConsentAcceptedAtMs: Long? = null,
    val securityAuditRetentionDays: Long? = null,
    val recoveryHoldUntilMs: Long? = null,
    val lastRecoveryResetAtMs: Long? = null,
    val verifiedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val identityReviewStatusEnum: com.egycloud.secureid.model.IdentityReviewStatus
        get() = com.egycloud.secureid.model.IdentityReviewStatus.fromWire(verificationStatus)

    val isIdVerified: Boolean
        get() = verificationStatus == "verified_id_selfie" || verificationStatus == "manually_reviewed"

    val hasVerifiedPhone: Boolean get() = whatsappVerified || phoneVerified

    val effectiveVerifiedPhone: String?
        get() = whatsappPhoneNumber?.takeIf { whatsappVerified && it.isNotBlank() }
            ?: phoneNumber?.takeIf { phoneVerified && it.isNotBlank() }

    val phoneDisplayLabelAr: String
        get() = effectiveVerifiedPhone ?: "رقم الهاتف غير موثق"
}

@Keep
@IgnoreExtraProperties
data class SharedSpace(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val partyNames: List<String> = emptyList(),
    val partyEmails: List<String> = emptyList(),
    val lastContractTitle: String? = null,
    val documentCount: Long = 0L,
    val paymentMemoCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun partnerNameFor(currentUserId: String): String {
        val idx = memberUids.indexOf(currentUserId)
        return when {
            idx == 0 && partyNames.size > 1 -> partyNames[1]
            idx == 1 && partyNames.isNotEmpty() -> partyNames[0]
            else -> partyNames.firstOrNull { it.isNotBlank() }.orEmpty()
        }
    }

    fun myNameFor(currentUserId: String): String {
        val idx = memberUids.indexOf(currentUserId)
        return partyNames.getOrNull(idx).orEmpty().ifBlank { "أنا" }
    }

    fun partnerEmailFor(currentUserId: String): String {
        val idx = memberUids.indexOf(currentUserId)
        return when {
            idx == 0 && partyEmails.size > 1 -> partyEmails[1]
            idx == 1 && partyEmails.isNotEmpty() -> partyEmails[0]
            else -> partyEmails.firstOrNull { it.isNotBlank() }.orEmpty()
        }
    }

    fun partnerUidFor(currentUserId: String): String? {
        return memberUids.firstOrNull { it != currentUserId }
    }
}

@Keep
@IgnoreExtraProperties
data class SpaceDocument(
    @DocumentId val id: String = "",
    val spaceId: String = "",
    val uploadedByUid: String = "",
    val uploadedByName: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val sha256Hash: String = "",
    val previewBase64: String? = null,
    val extractedText: String? = null,
    val category: String = DocumentCategory.GENERAL.name,
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val categoryEnum: DocumentCategory
        get() = DocumentCategory.fromRaw(category) ?: DocumentTagHelper.suggestCategory(
            title = title,
            fileName = fileName,
            extractedText = extractedText
        )

    val effectiveCategoryEnum: DocumentCategory
        get() = categoryEnum
}

enum class SpaceActivityEventType(
    val displayLabel: String,
    val category: String
) {
    SPACE_CREATED("إنشاء المساحة المشتركة", "GENERAL"),
    SPACE_VIEWED("معاينة المساحة", "VIEWS"),
    CONTRACT_CREATED("إنشاء عقد جديد", "CONTRACTS"),
    PARTY_JOINED("انضمام طرف للمساحة", "CONTRACTS"),
    // Historical space activity was client-written and cannot prove a signature.
    SIGNATURE_ADDED("توقيع مبلّغ سابقًا (غير موثق)", "SIGNATURES"),
    DOCUMENT_UPLOADED("رفع مستند / مسح ضوئي", "DOCUMENTS"),
    DOCUMENT_VIEWED("عرض مستند", "VIEWS"),
    DOCUMENT_ANNOTATED("إضافة ملاحظة / تظليل / ختم", "DOCUMENTS"),
    DOCUMENT_DELETED("حذف مستند", "DOCUMENTS"),
    PAYMENT_MEMO_ADDED("إضافة مذكرة دفع", "PAYMENTS"),
    PAYMENT_MEMO_PAID("تأكيد سداد", "PAYMENTS"),
    REMINDER_SENT("إرسال تذكير سداد", "PAYMENTS");

    companion object {
        fun fromRaw(raw: String?): SpaceActivityEventType {
            return entries.firstOrNull { it.name == raw } ?: SPACE_VIEWED
        }
    }
}

@Keep
@IgnoreExtraProperties
data class SpaceActivityLog(
    @DocumentId val id: String = "",
    val spaceId: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val memberUids: List<String> = emptyList(),
    val eventType: String = SpaceActivityEventType.SPACE_VIEWED.name,
    val targetId: String? = null,
    val targetTitle: String? = null,
    val summary: String = "",
    val deviceInfo: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val eventTypeEnum: SpaceActivityEventType get() = SpaceActivityEventType.fromRaw(eventType)
}

enum class DocumentAnnotationType(val displayLabel: String) {
    NOTE("ملاحظة رقمية"),
    HIGHLIGHT("تظليل"),
    STAMP("ختم رسمي");

    companion object {
        fun fromRaw(raw: String?): DocumentAnnotationType {
            return entries.firstOrNull { it.name == raw } ?: NOTE
        }
    }
}

@Keep
@IgnoreExtraProperties
data class SpaceDocumentAnnotation(
    @DocumentId val id: String = "",
    val spaceId: String = "",
    val documentId: String = "",
    val memberUids: List<String> = emptyList(),
    val authorUid: String = "",
    val authorName: String = "",
    val annotationType: String = DocumentAnnotationType.NOTE.name,
    val colorHex: String = "#F59E0B",
    val xNorm: Double = 0.5,
    val yNorm: Double = 0.5,
    val widthNorm: Double? = null,
    val heightNorm: Double? = null,
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val annotationTypeEnum: DocumentAnnotationType get() = DocumentAnnotationType.fromRaw(annotationType)
}

@Keep
@IgnoreExtraProperties
data class PaymentMemo(
    @DocumentId val id: String = "",
    val spaceId: String = "",
    val createdByUid: String = "",
    val createdByName: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val amount: Double = 0.0,
    val currency: String = "جنيه",
    val payerUid: String = "",
    val payerName: String = "",
    val dueDate: String? = null,
    val status: String = PaymentMemoStatus.PENDING.name,
    val note: String? = null,
    val linkedContractId: String? = null,
    val paidAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: PaymentMemoStatus get() = PaymentMemoStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class SpacePaymentReminder(
    @DocumentId val id: String = "",
    val spaceId: String = "",
    val contractId: String? = null,
    val contractTitle: String = "",
    val dueDate: String? = null,
    val amount: Double? = null,
    val currency: String = "جنيه",
    val memberUids: List<String> = emptyList(),
    val triggeredByUid: String = "",
    val triggeredByName: String = "",
    val reminderType: String = "AUTO_DUE",
    val reminderKey: String = "",
    val message: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InviteLookup(
    @DocumentId val inviteCode: String = "",
    val contractId: String = "",
    val creatorId: String = "",
    val creatorName: String = "",
    val contractTitle: String = "",
    val contractType: String = ContractType.GENERAL.name,
    val invitedName: String = "",
    val invitedContact: String = "",
    val inviteChannel: String = "LINK",
    val shareLink: String = "",
    val status: String = "OPEN",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContractRecord(
    @DocumentId val id: String = "",
    val creatorId: String = "",
    val creatorName: String = "",
    val creatorEmail: String = "",
    val memberUids: List<String> = emptyList(),
    val spaceId: String? = null,
    val inviteCode: String = "",
    val invitedPartyName: String = "",
    val invitedPartyContact: String = "",
    val requirePhoneVerification: Boolean = false,
    val requireFreshApproval: Boolean = false,
    val contractType: String = ContractType.GENERAL.name,
    val title: String = "",
    val terms: String = "",
    val amount: Double? = null,
    val currency: String = "جنيه",
    val dueDate: String? = null,
    val status: String = ContractStatus.DRAFT.name,
    val snapshotHash: String = "",
    val version: Long = 1L,
    val attachmentHashes: List<String> = emptyList(),
    val authenticityRefCode: String? = null,
    val attachmentCount: Long = 0L,
    val signatureCount: Long = 0L,
    val category: String? = null,
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val typeEnum: ContractType get() = ContractType.fromRaw(contractType)
    val statusEnum: ContractStatus get() = ContractStatus.fromRaw(status)
    val effectiveCategoryEnum: DocumentCategory
        get() = DocumentCategory.fromRaw(category) ?: DocumentCategory.fromContractType(typeEnum)
    val effectiveVersion: Long get() = version.coerceAtLeast(1L)
}

@Keep
@IgnoreExtraProperties
data class ContractSignature(
    @DocumentId val id: String = "",
    val userId: String = "",
    val memberUids: List<String> = emptyList(),
    val signerName: String = "",
    val signerEmail: String = "",
    val verifiedPhone: String? = null,
    val phoneVerified: Boolean = false,
    val role: String = "COUNTERPARTY",
    val signatureSvgPath: String = "",
    val signatureImageBase64: String? = null,
    val signatureHash: String = "",
    val deviceModel: String = "",
    val verificationStatus: String = "google_verified",
    val verificationProofHash: String? = null,
    val contractHashAtSigning: String = "",
    val contractVersion: Long? = null,
    val acceptedTerms: Boolean = true,
    @ServerTimestamp val signedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContractAttachment(
    @DocumentId val id: String = "",
    val uploadedByUid: String = "",
    val uploadedByName: String = "",
    val memberUids: List<String> = emptyList(),
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val sha256Hash: String = "",
    val previewBase64: String? = null,
    val extractedText: String? = null,
    val category: String = DocumentCategory.GENERAL.name,
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val categoryEnum: DocumentCategory
        get() = DocumentCategory.fromRaw(category) ?: DocumentTagHelper.suggestCategory(
            fileName = fileName,
            extractedText = extractedText
        )

    val effectiveCategoryEnum: DocumentCategory
        get() = categoryEnum
}

@Keep
@IgnoreExtraProperties
data class ContractAuditLog(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val memberUids: List<String> = emptyList(),
    val action: String = "",
    val summary: String = "",
    val snapshotHash: String = "",
    val deviceInfo: String = "",
    val trustSource: String = com.egycloud.secureid.model.AuditTrustSource.LEGACY_UNCLASSIFIED,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val isLegacyReadOnly: Boolean
        get() = com.egycloud.secureid.model.AuditTrustSource.isLegacyReadOnly(trustSource)
}
