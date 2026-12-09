package com.example.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNormalizerAndCatalogTest {

    @Test
    fun catalog_defaultsToEgypt_andContainsAll22ArabCountriesPlusSweden() {
        assertEquals("EG", PhoneCountryCatalog.DEFAULT_COUNTRY.isoCode)
        assertEquals("+20", PhoneCountryCatalog.DEFAULT_COUNTRY.dialCode)

        val isoCodes = PhoneCountryCatalog.ALL_COUNTRIES.map { it.isoCode }.toSet()
        val expectedArabLeague = setOf(
            "EG", "SA", "AE", "KW", "QA", "BH", "OM", "JO", "IQ", "LB", "PS",
            "MA", "DZ", "TN", "LY", "SD", "YE", "SY", "MR", "SO", "DJ", "KM"
        )
        assertTrue(isoCodes.containsAll(expectedArabLeague))
        assertTrue(isoCodes.contains("SE"))

        val sweden = PhoneCountryCatalog.findByIso("SE")
        assertTrue(sweden.isDevTesting)
        assertEquals("+46", sweden.dialCode)
        assertTrue(sweden.metaAvailable)

        val syria = PhoneCountryCatalog.findByIso("SY")
        assertFalse(syria.metaAvailable)
    }

    @Test
    fun normalize_egyptFourCarriers_westernAndArabicNumerals() {
        val egypt = PhoneCountryCatalog.findByIso("EG")

        val vodafone = PhoneNormalizer.normalize(egypt, "٠١٠١٢٣٤٥٦٧٨")
        assertTrue(vodafone is PhoneNormalizationResult.Valid)
        vodafone as PhoneNormalizationResult.Valid
        assertEquals("+201012345678", vodafone.e164)
        assertTrue(vodafone.carrierHintAr!!.contains("Vodafone"))

        val etisalat = PhoneNormalizer.normalize(egypt, "00201112345678")
        assertTrue(etisalat is PhoneNormalizationResult.Valid)
        etisalat as PhoneNormalizationResult.Valid
        assertEquals("+201112345678", etisalat.e164)
        assertTrue(etisalat.carrierHintAr!!.contains("e&"))

        val orange = PhoneNormalizer.normalize(egypt, "+20 12 2345 6789")
        assertTrue(orange is PhoneNormalizationResult.Valid)
        orange as PhoneNormalizationResult.Valid
        assertEquals("+201223456789", orange.e164)
        assertTrue(orange.carrierHintAr!!.contains("Orange"))

        val we = PhoneNormalizer.normalize(egypt, "01551234567")
        assertTrue(we is PhoneNormalizationResult.Valid)
        we as PhoneNormalizationResult.Valid
        assertEquals("+201551234567", we.e164)
        assertTrue(we.carrierHintAr!!.contains("WE"))
    }

    @Test
    fun normalize_rejectsEgyptLandlineAndInvalidPrefixes() {
        val egypt = PhoneCountryCatalog.findByIso("EG")

        val landline = PhoneNormalizer.normalize(egypt, "0223456789")
        assertTrue(landline is PhoneNormalizationResult.Invalid)

        val wrongPrefix = PhoneNormalizer.normalize(egypt, "+201312345678")
        assertTrue(wrongPrefix is PhoneNormalizationResult.Invalid)
    }

    @Test
    fun normalize_supportsSaudiUaeSweden_andBlocksSyriaAndDialCodeMismatch() {
        val sa = PhoneCountryCatalog.findByIso("SA")
        val saValid = PhoneNormalizer.normalize(sa, "0501234567")
        assertTrue(saValid is PhoneNormalizationResult.Valid)
        assertEquals("+966501234567", (saValid as PhoneNormalizationResult.Valid).e164)

        val se = PhoneCountryCatalog.findByIso("SE")
        val seValid = PhoneNormalizer.normalize(se, "0701234567")
        assertTrue(seValid is PhoneNormalizationResult.Valid)
        assertEquals("+46701234567", (seValid as PhoneNormalizationResult.Valid).e164)

        val syria = PhoneCountryCatalog.findByIso("SY")
        val syBlocked = PhoneNormalizer.normalize(syria, "0931234567")
        assertTrue(syBlocked is PhoneNormalizationResult.Invalid)
        assertEquals("COUNTRY_UNAVAILABLE", (syBlocked as PhoneNormalizationResult.Invalid).errorCode)

        val mismatch = PhoneNormalizer.normalize(sa, "+201012345678")
        assertTrue(mismatch is PhoneNormalizationResult.Invalid)
        assertEquals("COUNTRY_MISMATCH", (mismatch as PhoneNormalizationResult.Invalid).errorCode)
    }

    @Test
    fun search_matchesArabicEnglishAndDialCode() {
        assertTrue(PhoneCountryCatalog.search("السويد").any { it.isoCode == "SE" })
        assertTrue(PhoneCountryCatalog.search("971").any { it.isoCode == "AE" })
        assertTrue(PhoneCountryCatalog.search("egypt").any { it.isoCode == "EG" })
    }
}
