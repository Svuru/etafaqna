package com.example.util

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.data.ContractType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrMetadataAndPdfConverterTest {

    @Test
    fun `parseContractMetadata extracts English parties, normalized due date, amount, and type`() {
        val sample = """
            Rental Lease Agreement - Unit 4B
            Contract Date: 2026-01-10
            Landlord: Tarek Mansour
            Tenant: Nadia El-Masry
            Phone: +20 100 555 8899
            Monthly Rent Amount: 12,500.50 EGP
            Due Date: 15 Jun 2026
            Tenant agrees to pay the rent before the due date each month.
        """.trimIndent()

        val extracted = DocumentOcrHelper.parseContractMetadata(sample)

        assertEquals("Rental Lease Agreement - Unit 4B", extracted.suggestedTitle)
        assertEquals(ContractType.RENTAL, extracted.suggestedType)
        assertEquals("Nadia El-Masry", extracted.partyName)
        assertEquals("+20 100 555 8899", extracted.partyContact)
        assertEquals("12500.5", extracted.amountText)
        assertEquals("2026-06-15", extracted.dueDateIso)
        assertTrue(extracted.hasAnyField)
        assertTrue(extracted.buildSummaryArabic().contains("2026-06-15"))
    }

    @Test
    fun `parseContractMetadata normalizes Arabic numerals, Arabic months, and counterparty`() {
        val sample = """
            كمبيالة إقرار دين مستحق
            تاريخ التحرير: ٠١/٠٣/٢٠٢٦
            الطرف الثاني: كريم محمود حسن
            البريد: kareem@example.com
            المبلغ: ٢٥,٠٠٠ جنيه
            تاريخ الاستحقاق: ٢٠ أغسطس ٢٠٢٦
        """.trimIndent()

        val extracted = DocumentOcrHelper.parseContractMetadata(sample)

        assertEquals(ContractType.PROMISSORY_NOTE, extracted.suggestedType)
        assertEquals("كريم محمود حسن", extracted.partyName)
        assertEquals("kareem@example.com", extracted.partyContact)
        assertEquals("25000", extracted.amountText)
        assertEquals("2026-08-20", extracted.dueDateIso)
    }

    @Test
    fun `parseContractMetadata prioritizes due date and ignores year as amount`() {
        val sample = """
            Consulting Service Agreement
            Dated: 02/02/2026
            Client: Mona Zaki
            Payment Due Date: 30/09/2026
            Total Fee: 8500 USD
        """.trimIndent()

        val extracted = DocumentOcrHelper.parseContractMetadata(sample)

        assertEquals(ContractType.WORK, extracted.suggestedType)
        assertEquals("Mona Zaki", extracted.partyName)
        assertEquals("8500", extracted.amountText)
        assertEquals("2026-09-30", extracted.dueDateIso)
    }

    @Test
    fun `parseContractMetadata returns empty fields cleanly on blank input`() {
        val extracted = DocumentOcrHelper.parseContractMetadata("   \n  ")
        assertEquals("", extracted.rawText)
        assertEquals(false, extracted.hasAnyField)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateScannedImagesPdf rejects empty page list`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CryptoAndPdfUtils.generateScannedImagesPdf(
            context = context,
            title = "Empty",
            pages = emptyList()
        )
    }

    @Test
    fun `processScannedPdfFile hashes PDF file and formats attachment metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempPdf = File(context.cacheDir, "sample_contract.pdf").apply {
            writeBytes("%PDF-1.4\n%MockBody\n".toByteArray(Charsets.US_ASCII))
        }

        val processed = CryptoAndPdfUtils.processScannedPdfFile(
            context = context,
            pdfFile = tempPdf,
            title = "عقد إيجار موحد",
            extractedText = "Rent 12500 EGP"
        )

        assertEquals("application/pdf", processed.mimeType)
        assertEquals("عقد إيجار موحد.pdf", processed.fileName)
        assertEquals(tempPdf.length(), processed.sizeBytes)
        assertEquals(64, processed.sha256Hash.length)
        assertEquals("Rent 12500 EGP", processed.extractedText)

        tempPdf.delete()
    }
}
