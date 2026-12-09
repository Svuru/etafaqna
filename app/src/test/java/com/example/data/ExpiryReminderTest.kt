package com.example.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.util.DocumentOcrHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExpiryReminderTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("etafaqna_expiry_reminders", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `extractExpiryDatesFromText prioritizes English expiry date over signed and birth dates`() {
        val ocrText = """
            Commercial Lease Agreement
            Date of Birth: 14/05/1988
            Signed Date: 2026-01-10
            Contract Expiry Date: 31 Dec 2027
            Monthly Rent: 15,000 EGP
        """.trimIndent()

        val candidates = DocumentOcrHelper.extractExpiryDatesFromText(ocrText)

        assertTrue(candidates.isNotEmpty())
        assertEquals("2027-12-31", candidates.first().isoDate)
        assertTrue(candidates.first().isExplicitExpiry)

        val meta = DocumentOcrHelper.parseContractMetadata(ocrText)
        assertEquals("2027-12-31", meta.expiryDateIso)
    }

    @Test
    fun `extractExpiryDatesFromText extracts Arabic expiry clauses with Arabic digits and months`() {
        val ocrText = """
            عقد إيجار شقة سكنية
            تاريخ التحرير: ١٠/٠٢/٢٠٢٦
            تاريخ انتهاء العقد: ٣٠ نوفمبر ٢٠٢٧
            الإيجار الشهري: ٨٠٠٠ جنيه
        """.trimIndent()

        val candidates = DocumentOcrHelper.extractExpiryDatesFromText(ocrText)

        assertTrue(candidates.isNotEmpty())
        assertEquals("2027-11-30", candidates.first().isoDate)
        assertTrue(candidates.first().isExplicitExpiry)
    }

    @Test
    fun `extractExpiryDatesFromText prefers end date in date range lines`() {
        val ocrText = """
            اتفاقية تقديم خدمات صيانة
            مدة العقد: من 2026-03-01 إلى 2028-02-29
        """.trimIndent()

        val candidates = DocumentOcrHelper.extractExpiryDatesFromText(ocrText)

        assertTrue(candidates.isNotEmpty())
        assertEquals("2028-02-29", candidates.first().isoDate)
    }

    @Test
    fun `repository persists updates and deletes expiry reminders across instances`() {
        val repo1 = ExpiryReminderRepository(context)
        val id = ExpiryReminderRepository.buildReminderId(
            contractId = "contract_42",
            spaceId = "space_9",
            documentId = "att_7"
        )

        repo1.upsertReminder(
            ContractExpiryReminder(
                id = id,
                contractId = "contract_42",
                spaceId = "space_9",
                documentId = "att_7",
                documentName = "lease_scan.jpg",
                expiryDateIso = "2027-12-31",
                leadDays = 14,
                sourceSnippet = "Contract Expiry Date: 31 Dec 2027"
            )
        )

        val repo2 = ExpiryReminderRepository(context)
        val loaded = repo2.getReminderById(id)
        assertNotNull(loaded)
        assertEquals("2027-12-31", loaded?.expiryDateIso)
        assertEquals(14, loaded?.leadDays)
        assertEquals("lease_scan.jpg", loaded?.documentName)

        repo2.markNotified(id, "2027-12-17")
        assertEquals("2027-12-17", repo2.getReminderById(id)?.lastNotifiedDateIso)

        repo2.deleteReminder(id)
        assertNull(ExpiryReminderRepository(context).getReminderById(id))
    }

    @Test
    fun `trigger date and notification window logic respect leadDays and duplicate suppression`() {
        val triggerDate = ExpiryReminderRepository.calculateTriggerDate("2027-06-15", leadDays = 7)
        assertEquals(LocalDate.of(2027, 6, 8), triggerDate)

        val reminder = ContractExpiryReminder(
            id = "rem_1",
            documentName = "عقد صيانة",
            expiryDateIso = "2027-06-15",
            leadDays = 7,
            isEnabled = true
        )

        // Too early (10 days before expiry, leadDays is 7)
        assertFalse(
            ExpiryReminderRepository.shouldNotifyOnDate(
                reminder,
                today = LocalDate.of(2027, 6, 5)
            )
        )

        // Exact lead window boundary (7 days before expiry)
        assertTrue(
            ExpiryReminderRepository.shouldNotifyOnDate(
                reminder,
                today = LocalDate.of(2027, 6, 8)
            )
        )

        // Already notified on that date
        assertFalse(
            ExpiryReminderRepository.shouldNotifyOnDate(
                reminder.copy(lastNotifiedDateIso = "2027-06-08"),
                today = LocalDate.of(2027, 6, 8)
            )
        )

        // Disabled reminder should never notify
        assertFalse(
            ExpiryReminderRepository.shouldNotifyOnDate(
                reminder.copy(isEnabled = false),
                today = LocalDate.of(2027, 6, 14)
            )
        )
    }
}
