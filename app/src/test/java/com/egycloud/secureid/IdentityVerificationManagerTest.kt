package com.egycloud.secureid

import android.graphics.Bitmap
import android.graphics.Color
import com.egycloud.secureid.identity.IdentityVerificationManager
import com.egycloud.secureid.model.IdDocumentType
import com.egycloud.secureid.model.IdentityQualityEvaluation
import com.egycloud.secureid.model.IdentityReviewStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class IdentityVerificationManagerTest {

    private val fixedToday = LocalDate.of(2026, 6, 1)
    private val manager = IdentityVerificationManager(todayProvider = { fixedToday })

    @Test
    fun `parses valid egyptian national id with arabic-indic numerals and rejects invalid`() {
        val latin = manager.normalizeDigits("٢٩٥٠٥١٢٠١٠١٢٣٤")
        assertEquals("29505120101234", latin)

        val parsed = manager.parseEgyptNationalId(latin)
        assertNotNull(parsed)
        assertEquals("1995-05-12", parsed!!.dobIso)
        assertEquals("01", parsed.governorateCode)
        assertEquals("MALE", parsed.gender) // digit 13 ('3') is odd -> MALE

        val parsedFemale = manager.parseEgyptNationalId("30101010201249")
        assertNotNull(parsedFemale)
        assertEquals("2001-01-01", parsedFemale!!.dobIso)
        assertEquals("FEMALE", parsedFemale.gender) // digit 13 ('4') is even -> FEMALE

        // Invalid governorate "99", impossible date "31/02", wrong century, and future DOB (2029 > fixedToday 2026-06-01)
        assertNull(manager.parseEgyptNationalId("29505129901234"))
        assertNull(manager.parseEgyptNationalId("29502310101234"))
        assertNull(manager.parseEgyptNationalId("12345678901234"))
        assertNull(manager.parseEgyptNationalId("32901010101234"))
    }

    @Test
    fun `quality evaluator rejects low resolution dark flat and high glare bitmaps and accepts sharp textured`() {
        val tiny = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        assertFalse(manager.evaluateBitmapQuality(tiny).acceptable)

        val dark = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(10, 10, 10))
        }
        assertFalse(manager.evaluateBitmapQuality(dark).acceptable)

        val glare = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(252, 252, 252))
        }
        assertFalse(manager.evaluateBitmapQuality(glare).acceptable)

        // Crisp checkerboard textured bitmap -> acceptable brightness & high sharpness
        val crisp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        for (y in 0 until 480) {
            for (x in 0 until 640) {
                val darkStripe = ((x / 8) + (y / 8)) % 2 == 0
                crisp.setPixel(x, y, if (darkStripe) Color.rgb(60, 60, 60) else Color.rgb(190, 190, 190))
            }
        }
        val crispEval = manager.evaluateBitmapQuality(crisp)
        assertTrue(crispEval.acceptable)
    }

    @Test
    fun `document validation rejects expired detects duplicates and approves valid local inspection`() {
        val goodQuality = IdentityQualityEvaluation(
            acceptable = true,
            widthPx = 1280,
            heightPx = 720,
            meanLuminance = 130.0,
            glareRatio = 0.02,
            sharpnessScore = 14.0
        )

        val valid = manager.validateIdentityDocument(
            docType = IdDocumentType.EGYPT_NATIONAL_ID,
            ocrText = "البطاقة القومية 29505120101234 سارية حتى 2030-05-12",
            manualIdNumberInput = "",
            faceMatched = true,
            quality = goodQuality
        )
        assertEquals(IdentityReviewStatus.VERIFIED_ID_SELFIE, valid.recommendedStatus)
        assertEquals("1995-05-12", valid.extractedDobIso)
        assertEquals("2030-05-12", valid.extractedExpiryIso)
        assertFalse(valid.isExpired)
        assertTrue(valid.summaryAr.contains("محليًا"))

        val expired = manager.validateIdentityDocument(
            docType = IdDocumentType.EGYPT_NATIONAL_ID,
            ocrText = "29505120101234 سارية حتى 2024-01-01",
            manualIdNumberInput = "",
            faceMatched = true,
            quality = goodQuality
        )
        assertTrue(expired.isExpired)
        assertEquals(IdentityReviewStatus.REJECTED, expired.recommendedStatus)

        val duplicate = manager.validateIdentityDocument(
            docType = IdDocumentType.EGYPT_NATIONAL_ID,
            ocrText = "29505120101234 سارية حتى 2030-05-12",
            manualIdNumberInput = "",
            faceMatched = true,
            quality = goodQuality,
            knownExistingDigests = setOf(valid.documentDigestHash!!)
        )
        assertTrue(duplicate.hasDuplicateDigest)
        assertEquals(IdentityReviewStatus.PENDING_REVIEW, duplicate.recommendedStatus)
    }
}
