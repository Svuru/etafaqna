package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentCategorizationTest {

    @Test
    fun `normalizes tags deduplicates case-insensitively and enforces max limit`() {
        val parsed = DocumentTagHelper.parseTagsInput("#إيجار،  عاجل , إيجار , Rental, rental, مالي ; #PDF")
        assertEquals(listOf("إيجار", "عاجل", "Rental", "مالي", "PDF"), parsed)

        val many = (1..15).map { "Tag_$it" }
        val normalized = DocumentTagHelper.normalizeTags(many)
        assertEquals(DocumentTagHelper.MAX_TAGS, normalized.size)
    }

    @Test
    fun `suggests accurate categories across arabic and english contract content`() {
        assertEquals(
            DocumentCategory.RENTAL,
            DocumentTagHelper.suggestCategory(
                title = "عقد إيجار شقة سكنية",
                extractedText = "اتفق المؤجر والمستأجر على تأجير العين المؤجرة"
            )
        )
        assertEquals(
            DocumentCategory.EMPLOYMENT,
            DocumentTagHelper.suggestCategory(
                title = "Job Offer & Employment Contract",
                extractedText = "monthly salary and employee benefits"
            )
        )
        assertEquals(
            DocumentCategory.LEGAL,
            DocumentTagHelper.suggestCategory(
                title = "توكيل رسمي عام",
                extractedText = "مكتب الشهر العقاري - رقم قومي"
            )
        )
        assertEquals(
            DocumentCategory.FINANCIAL,
            DocumentTagHelper.suggestCategory(
                title = "كمبيالة سداد",
                extractedText = "إيصال فاتورة وسداد مبلغ مستحق"
            )
        )
        assertEquals(
            DocumentCategory.PERSONAL,
            DocumentTagHelper.suggestCategory(
                title = "أمانة شخصية لصديق",
                contractType = ContractType.BORROW
            )
        )
        // Fallback to contractType when text is empty/neutral
        assertEquals(
            DocumentCategory.RENTAL,
            DocumentTagHelper.suggestCategory(
                title = "مستند رقم ١",
                contractType = ContractType.RENTAL
            )
        )
    }

    @Test
    fun `contract attachment and space document resolve effective categories cleanly`() {
        val contract = ContractRecord(
            contractType = ContractType.WORK.name,
            title = "اتفاق برمجة",
            category = DocumentCategory.EMPLOYMENT.name,
            tags = listOf("توظيف", "عمل حر")
        )
        assertEquals(DocumentCategory.EMPLOYMENT, contract.effectiveCategoryEnum)

        val fallbackContract = ContractRecord(
            contractType = ContractType.LOAN.name,
            title = "سلفة"
        )
        assertEquals(DocumentCategory.FINANCIAL, fallbackContract.effectiveCategoryEnum)

        val attachment = ContractAttachment(
            fileName = "lease_apartment.pdf",
            category = DocumentCategory.RENTAL.name,
            tags = listOf("إيجار", "PDF")
        )
        assertEquals(DocumentCategory.RENTAL, attachment.categoryEnum)
        assertTrue(DocumentTagHelper.suggestTags(DocumentCategory.RENTAL, fileName = "lease.pdf").contains("PDF"))
    }
}
