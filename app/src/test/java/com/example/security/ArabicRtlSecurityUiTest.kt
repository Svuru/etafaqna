package com.example.security

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AuditTrustSource
import com.egycloud.secureid.model.AuthenticityVerdict
import com.egycloud.secureid.model.AuthenticityVerificationReport
import com.egycloud.secureid.model.SecurityAuditEvent
import com.example.data.ContractAuditLog
import com.example.ui.components.AgreementAuthenticityCheckerDialog
import com.example.ui.components.ContractAuditSeparatedSection
import com.example.ui.components.SecurityAuditSeparatedSection
import com.example.ui.theme.EtafaqnaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG")
class ArabicRtlSecurityUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleProof = AgreementAuthenticityProof(
        refCode = "EC-A1B2-C3D4-E5F6",
        contractId = "c_rtl_1",
        agreementTitle = "اتفاقية إيجار شقة",
        contractType = "RENTAL",
        snapshotHash = "a1b2c3d4e5f6".repeat(5) + "abcd",
        exportedPdfSha256 = "f6e5d4c3b2a1".repeat(5) + "dcba",
        version = 2L,
        status = "SIGNED",
        signatureCount = 2L,
        approvalCount = 2L,
        revoked = false
    )

    @Test
    fun `authenticity dialog displays RTL Arabic controls and triggers verify callback`() {
        var verifiedRef = ""
        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                AgreementAuthenticityCheckerDialog(
                    isBusy = false,
                    result = null,
                    report = null,
                    errorMessage = null,
                    onVerifyRef = { verifiedRef = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("authenticity_checker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("authenticity_pick_pdf_button").assertIsDisplayed()
        composeRule.onNodeWithTag("authenticity_ref_input")
            .assertIsDisplayed()
            .performTextReplacement("EC-A1B2-C3D4-E5F6")
        composeRule.onNodeWithTag("authenticity_verify_button")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        assertEquals("EC-A1B2-C3D4-E5F6", verifiedRef)
    }

    @Test
    fun `authenticity dialog renders DOCUMENT_MATCH verdict clearly in Arabic`() {
        val report = AuthenticityVerificationReport(
            verdict = AuthenticityVerdict.DOCUMENT_MATCH,
            refCode = sampleProof.refCode,
            proof = sampleProof,
            presentedDocumentSha256 = sampleProof.exportedPdfSha256,
            detailAr = "بصمة الملف تطابق السجل الموثق تمامًا."
        )
        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                AgreementAuthenticityCheckerDialog(
                    isBusy = false,
                    result = sampleProof,
                    report = report,
                    selectedDocumentName = "rental_signed.pdf",
                    selectedDocumentSha256 = sampleProof.exportedPdfSha256,
                    errorMessage = null,
                    onVerifyRef = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("authenticity_verdict_card").assertIsDisplayed()
        composeRule.onNodeWithTag("authenticity_verdict_title")
            .assertIsDisplayed()
            .assertTextContains(AuthenticityVerdict.DOCUMENT_MATCH.labelAr)
    }

    @Test
    fun `authenticity dialog renders DOCUMENT_MISMATCH_TAMPERED warning in Arabic`() {
        val report = AuthenticityVerificationReport(
            verdict = AuthenticityVerdict.DOCUMENT_MISMATCH_TAMPERED,
            refCode = sampleProof.refCode,
            proof = sampleProof,
            presentedDocumentSha256 = "0".repeat(64),
            detailAr = "تحذير: الملف المختار لا يطابق النسخة الموثقة."
        )
        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                AgreementAuthenticityCheckerDialog(
                    isBusy = false,
                    result = sampleProof,
                    report = report,
                    selectedDocumentName = "tampered.pdf",
                    selectedDocumentSha256 = "0".repeat(64),
                    errorMessage = null,
                    onVerifyRef = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("authenticity_verdict_title")
            .assertIsDisplayed()
            .assertTextContains(AuthenticityVerdict.DOCUMENT_MISMATCH_TAMPERED.labelAr)
    }

    @Test
    fun `authenticity dialog renders AGREEMENT_SUPERSEDED and AGREEMENT_REVOKED and error text`() {
        val report = AuthenticityVerificationReport(
            verdict = AuthenticityVerdict.AGREEMENT_REVOKED,
            refCode = sampleProof.refCode,
            proof = sampleProof.copy(revoked = true),
            detailAr = "تم سحب شهادة هذا الاتفاق."
        )
        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                AgreementAuthenticityCheckerDialog(
                    isBusy = false,
                    result = sampleProof.copy(revoked = true),
                    report = report,
                    errorMessage = "رسالة تنبيه اختبارية",
                    onVerifyRef = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("authenticity_error_text")
            .assertIsDisplayed()
            .assertTextContains("رسالة تنبيه اختبارية")
        composeRule.onNodeWithTag("authenticity_verdict_title")
            .assertIsDisplayed()
            .assertTextContains(AuthenticityVerdict.AGREEMENT_REVOKED.labelAr)
    }

    @Test
    fun `security audit UI separates server client and legacy read-only events`() {
        val sampleEvents = listOf(
            SecurityAuditEvent(
                eventId = "srv_1",
                uid = "u1",
                titleAr = "توقيع موثق بالخادم",
                detailAr = "تم توثيق التوقيع خادميًا.",
                trustSource = AuditTrustSource.SERVER_TRUSTED,
                createdAtMs = 1_700_000_003_000L
            ),
            SecurityAuditEvent(
                eventId = "cli_1",
                uid = "u1",
                titleAr = "فحص محلي من الجهاز",
                detailAr = "حدث محلي غير موثق خادميًا.",
                trustSource = AuditTrustSource.CLIENT_REPORTED,
                createdAtMs = 1_700_000_002_000L
            ),
            SecurityAuditEvent(
                eventId = "leg_1",
                uid = "u1",
                titleAr = "سجل تاريخي قديم",
                detailAr = "من المجموعة القديمة securityAudit.",
                trustSource = AuditTrustSource.LEGACY_UNCLASSIFIED,
                createdAtMs = 1_700_000_001_000L
            )
        )

        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SecurityAuditSeparatedSection(events = sampleEvents)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("legacy_audit_readonly_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("audit_tier_header_server_trusted").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("audit_tier_header_client_reported").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("audit_tier_header_legacy_unclassified").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("legacy_audit_readonly_flag").onFirst().performScrollTo().assertTextContains("للقراءة فقط")

        composeRule.onNodeWithTag("audit_filter_legacy_readonly").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("security_audit_item_server_trusted").assertCountEquals(0)
        composeRule.onAllNodesWithTag("security_audit_item_client_reported").assertCountEquals(0)
        composeRule.onAllNodesWithTag("security_audit_item_legacy_unclassified").assertCountEquals(1)
        composeRule.onNodeWithTag("security_audit_item_legacy_unclassified").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `contract audit UI separates tiers and shows read-only flag for legacy auditLogs`() {
        val sampleLogs = listOf(
            ContractAuditLog(
                id = "t1",
                actorUid = "u1",
                actorName = "أحمد",
                action = "CONTRACT_SIGNED",
                summary = "توقيع خادمي موثق",
                deviceInfo = "Server",
                trustSource = AuditTrustSource.SERVER_TRUSTED
            ),
            ContractAuditLog(
                id = "l1",
                actorUid = "u1",
                actorName = "أحمد",
                action = "OLD_EDIT",
                summary = "تعديل تاريخي قديم",
                deviceInfo = "LegacyApp",
                trustSource = AuditTrustSource.LEGACY_UNCLASSIFIED
            )
        )

        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ContractAuditSeparatedSection(logs = sampleLogs)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("legacy_audit_readonly_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("contract_audit_item_server_trusted").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("contract_audit_item_legacy_unclassified").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("legacy_audit_readonly_flag").onFirst().performScrollTo().assertTextContains("للقراءة فقط")

        composeRule.onNodeWithTag("audit_filter_server_trusted").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("contract_audit_item_server_trusted").assertCountEquals(1)
        composeRule.onAllNodesWithTag("contract_audit_item_legacy_unclassified").assertCountEquals(0)
    }
}
