package com.egycloud.secureid.agreement

import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AgreementCanonicalInput
import com.egycloud.secureid.model.AuthenticityVerdict
import com.egycloud.secureid.model.AuthenticityVerificationReport
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer

/**
 * Computes deterministic canonical SHA-256 agreement snapshots across terms, metadata,
 * version, and sorted attachment hashes using Unicode NFC normalization and
 * unambiguous length-prefixed framing (`v3-nfc-lp`) to prevent delimiter injection.
 */
object AgreementIntegrityEngine {

    private fun nfc(value: String): String = Normalizer.normalize(value.trim(), Normalizer.Form.NFC)

    private fun lengthPrefixedField(value: String): String {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        return "${bytes.size}:$value"
    }

    fun computeCanonicalSnapshotHash(input: AgreementCanonicalInput): String {
        val normalizedAmount = input.amount?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty()
        val sortedAttachments = input.attachmentHashes
            .map { nfc(it).lowercase() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        val fields = listOf(
            "v3-nfc-lp",
            nfc(input.contractType),
            nfc(input.title),
            nfc(input.terms),
            normalizedAmount,
            nfc(input.currency),
            nfc(input.dueDate.orEmpty()),
            input.version.toString(),
            sortedAttachments
        )
        val canonicalPayload = fields.joinToString("|") { lengthPrefixedField(it) }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalPayload.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateAuthenticityRefCode(contractId: String, snapshotHash: String): String {
        val seed = "EC-REF|${nfc(contractId)}|${snapshotHash.take(24)}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(seed.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02X".format(it) }
        return "EC-${digest.take(4)}-${digest.substring(4, 8)}-${digest.substring(8, 12)}"
    }

    fun isApprovalValidForCurrentContract(
        approval: AgreementApprovalRecord,
        currentSnapshotHash: String,
        currentVersion: Long
    ): Boolean {
        return approval.status == "ACTIVE" &&
            approval.snapshotHash == currentSnapshotHash &&
            approval.version == currentVersion
    }

    fun detectTamperingOrDrift(
        expectedSnapshotHash: String,
        currentInput: AgreementCanonicalInput
    ): Boolean {
        val recomputed = computeCanonicalSnapshotHash(currentInput)
        return !recomputed.equals(expectedSnapshotHash, ignoreCase = true)
    }

    fun buildAuthenticityProof(
        contractId: String,
        agreementTitle: String,
        contractType: String,
        snapshotHash: String,
        version: Long,
        status: String,
        signatureCount: Long,
        approvalCount: Long,
        existingRefCode: String? = null,
        exportedPdfSha256: String? = null,
        exportedPdfSha256History: List<String> = emptyList(),
        revoked: Boolean = false,
        updatedAtMs: Long = System.currentTimeMillis()
    ): AgreementAuthenticityProof {
        val refCode = existingRefCode?.takeIf { it.isNotBlank() }
            ?: generateAuthenticityRefCode(contractId, snapshotHash)
        val cleanLatestPdf = exportedPdfSha256?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        val normalizedHistory = (exportedPdfSha256History + listOfNotNull(cleanLatestPdf))
            .map { it.trim().lowercase() }
            .filter { it.matches(Regex("^[a-f0-9]{64}$")) }
            .distinct()
            .takeLast(10)
        return AgreementAuthenticityProof(
            refCode = refCode,
            contractId = contractId,
            agreementTitle = agreementTitle,
            contractType = contractType,
            snapshotHash = snapshotHash,
            exportedPdfSha256 = cleanLatestPdf,
            exportedPdfSha256History = normalizedHistory,
            version = version,
            status = status,
            signatureCount = signatureCount,
            approvalCount = approvalCount,
            revoked = revoked,
            updatedAtMs = updatedAtMs
        )
    }

    fun evaluateAuthenticity(
        proof: AgreementAuthenticityProof?,
        presentedRefCode: String,
        presentedSnapshotHash: String? = null,
        presentedVersion: Long? = null,
        selectedDocumentSha256: String? = null,
        isOffline: Boolean = false
    ): AuthenticityVerificationReport {
        val cleanRef = presentedRefCode.trim().uppercase()
        if (isOffline && proof == null) {
            return AuthenticityVerificationReport(
                verdict = AuthenticityVerdict.UNAVAILABLE_OFFLINE,
                refCode = cleanRef,
                proof = null,
                presentedDocumentSha256 = selectedDocumentSha256,
                detailAr = "تعذر الاتصال بالسجل الموثق — يرجى التحقق من اتصال الإنترنت ثم إعادة المحاولة."
            )
        }
        if (proof == null) {
            return AuthenticityVerificationReport(
                verdict = AuthenticityVerdict.NOT_FOUND,
                refCode = cleanRef,
                proof = null,
                presentedDocumentSha256 = selectedDocumentSha256,
                detailAr = "لم يتم العثور على شهادة وثوقية للمرجع ($cleanRef)."
            )
        }
        val cleanDocHash = selectedDocumentSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val cleanPresentedSnap = presentedSnapshotHash?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val isRevoked = proof.revoked ||
            proof.status.equals("CANCELLED", ignoreCase = true) ||
            proof.status.equals("REVOKED", ignoreCase = true)
        if (isRevoked) {
            return AuthenticityVerificationReport(
                verdict = AuthenticityVerdict.AGREEMENT_REVOKED,
                refCode = proof.refCode,
                proof = proof,
                presentedDocumentSha256 = cleanDocHash,
                detailAr = "تم إلغاء أو سحب شهادة هذا الاتفاق من السجل الرسمي."
            )
        }

        val storedHash = proof.snapshotHash.lowercase()
        val isPartial = cleanPresentedSnap != null && cleanPresentedSnap.matches(Regex("[a-f0-9]{12}")) &&
            storedHash.length == 64 && constantTimeHexEquals(storedHash.take(12), cleanPresentedSnap)
        val isSuperseded = (presentedVersion != null && proof.version > presentedVersion) ||
            (cleanPresentedSnap != null && !isPartial && !constantTimeHexEquals(storedHash, cleanPresentedSnap))
        if (isSuperseded) {
            return AuthenticityVerificationReport(
                verdict = AuthenticityVerdict.AGREEMENT_SUPERSEDED,
                refCode = proof.refCode, proof = proof, presentedDocumentSha256 = cleanDocHash,
                detailAr = "تم تحديث العقد أو بصمة الرابط مختلفة عن السجل."
            )
        }
        if (cleanDocHash != null) {
            return AuthenticityVerificationReport(
                verdict = AuthenticityVerdict.DOCUMENT_UNVERIFIED,
                refCode = proof.refCode, proof = proof, presentedDocumentSha256 = cleanDocHash,
                detailAr = "بصمات PDF مبلّغ عنها من الجهاز ولا تثبت صحة الملف."
            )
        }
        if (isPartial) {
            return AuthenticityVerificationReport(
                verdict = AuthenticityVerdict.PARTIAL_SNAPSHOT_MATCH,
                refCode = proof.refCode, proof = proof,
                detailAr = "الرابط القديم يحتوي على جزء من البصمة فقط ولا يثبت تطابق العقد."
            )
        }

        return AuthenticityVerificationReport(
            verdict = AuthenticityVerdict.RECORD_VERIFIED,
            refCode = proof.refCode,
            proof = proof,
            presentedDocumentSha256 = null,
            detailAr = "سجل الشهادة موجود وموثق (الإصدار v${proof.version}، ${proof.signatureCount} توقيعات). لا يمكن إثبات صحة ملف PDF من بصمة أرسلها الجهاز."
        )
    }

    private fun constantTimeHexEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}
