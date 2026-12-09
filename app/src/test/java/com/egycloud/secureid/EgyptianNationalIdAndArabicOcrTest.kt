package com.egycloud.secureid

import com.egycloud.secureid.identity.EgyptianNationalIdParser
import com.egycloud.secureid.identity.IdentityVerificationManager
import com.egycloud.secureid.model.IdDocumentType
import com.egycloud.secureid.model.IdentityReviewStatus
import com.example.ocr.ArabicOcrEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class EgyptianNationalIdAndArabicOcrTest {

    private val fixedToday = LocalDate.of(2026, 6, 1)
    private val identityManager = IdentityVerificationManager(todayProvider = { fixedToday })
    private val parser = EgyptianNationalIdParser(identityManager = identityManager)

    @Test
    fun `parses Arabic-Indic Egyptian National ID front and back text accurately`() {
        val frontOcr = """
            جمهورية مصر العربية
            بطاقة تحقيق الشخصية
            محمد أحمد محمود
            على حسن إبراهيم
            ١٥ شارع التحرير - الدقي - الجيزة
            ٢٩٥٠٥١٥٠١٠١٢٣٤
        """.trimIndent()
        val backOcr = """
            وزارة الداخلية
            مصلحة الأحوال المدنية
            بطاقة سارية حتى ٢٠٢٩/٠٨/٣١
            ذكر - مسلم - متزوج
        """.trimIndent()

        val parsed = parser.parse(frontOcr, backOcr)
        assertEquals("29505150101234", parsed.nationalId14)
        assertEquals("1995-05-15", parsed.dobIso)
        assertEquals("01", parsed.governorateCode)
        assertEquals("ذكر", parsed.genderAr)
        assertEquals("2029-08-31", parsed.expiryIso)
        assertNotNull(parsed.fullNameArabic)
        assertTrue(parsed.fullNameArabic!!.contains("محمد أحمد محمود"))
        assertNotNull(parsed.addressArabic)
        assertTrue(parsed.addressArabic!!.contains("التحرير"))
        assertTrue(parsed.hasAnyExtractedField)
    }

    @Test
    fun `rejects expired Arabic ID and malformed numbers honestly`() {
        val expiredResult = identityManager.validateIdentityDocument(
            docType = IdDocumentType.EGYPT_NATIONAL_ID,
            ocrText = "سارية حتى ٢٠٢٥/٠١/٠١ الرقم القومي ٢٩٥٠٥١٥٠١٠١٢٣٤",
            manualIdNumberInput = "",
            faceMatched = true,
            quality = null
        )
        assertTrue(expiredResult.isExpired)
        assertEquals(IdentityReviewStatus.REJECTED, expiredResult.recommendedStatus)

        val invalidGovernorateNid = parser.extractValidEgyptNationalId("29505159901234")
        assertNull(identityManager.parseEgyptNationalId("29505159901234"))
        assertEquals("29505159901234", invalidGovernorateNid)
    }

    @Test
    fun `normalizes legacy EGYPTIAN_NATIONAL_ID wire type and merges Arabic plus Latin OCR cleanly`() {
        assertEquals(
            IdDocumentType.EGYPT_NATIONAL_ID,
            IdDocumentType.fromWire("EGYPTIAN_NATIONAL_ID")
        )
        assertTrue(ArabicOcrEngine.containsArabicLetters("عقد إيجار"))
        assertFalse(ArabicOcrEngine.containsArabicLetters("Contract 2026 EGP"))

        val merged = ArabicOcrEngine.mergeLatinAndArabicOcr(
            latinText = "29505150101234\n2029/08/31",
            arabicText = "محمد أحمد محمود\n2029/08/31"
        )
        assertNotNull(merged)
        assertTrue(merged!!.contains("محمد أحمد محمود"))
        assertTrue(merged.contains("29505150101234"))
        // Identical duplicate line "2029/08/31" should appear only once
        assertEquals(1, merged.lines().count { it == "2029/08/31" })
    }
}
