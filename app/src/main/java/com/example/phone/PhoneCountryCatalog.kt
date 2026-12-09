package com.example.phone

data class PhoneCountry(
    val isoCode: String,
    val dialCode: String,
    val nameAr: String,
    val nameEn: String,
    val flagEmoji: String,
    val exampleLocal: String,
    val metaAvailable: Boolean = true,
    val availabilityNoteAr: String? = null,
    val isDevTesting: Boolean = false
) {
    val dialDigits: String get() = dialCode.removePrefix("+")
}

object PhoneCountryCatalog {
    val DEFAULT_COUNTRY = PhoneCountry(
        isoCode = "EG",
        dialCode = "+20",
        nameAr = "مصر",
        nameEn = "Egypt",
        flagEmoji = "🇪🇬",
        exampleLocal = "01012345678",
        metaAvailable = true
    )

    val ALL_COUNTRIES: List<PhoneCountry> = listOf(
        DEFAULT_COUNTRY,
        PhoneCountry("SA", "+966", "السعودية", "Saudi Arabia", "🇸🇦", "0501234567"),
        PhoneCountry("AE", "+971", "الإمارات", "United Arab Emirates", "🇦🇪", "0501234567"),
        PhoneCountry("KW", "+965", "الكويت", "Kuwait", "🇰🇼", "50123456"),
        PhoneCountry("QA", "+974", "قطر", "Qatar", "🇶🇦", "33123456"),
        PhoneCountry("BH", "+973", "البحرين", "Bahrain", "🇧🇭", "36001234"),
        PhoneCountry("OM", "+968", "عُمان", "Oman", "🇴🇲", "92123456"),
        PhoneCountry("JO", "+962", "الأردن", "Jordan", "🇯🇴", "0791234567"),
        PhoneCountry("IQ", "+964", "العراق", "Iraq", "🇮🇶", "07701234567"),
        PhoneCountry("LB", "+961", "لبنان", "Lebanon", "🇱🇧", "03123456"),
        PhoneCountry("PS", "+970", "فلسطين", "Palestine", "🇵🇸", "0591234567"),
        PhoneCountry("MA", "+212", "المغرب", "Morocco", "🇲🇦", "0612345678"),
        PhoneCountry("DZ", "+213", "الجزائر", "Algeria", "🇩🇿", "0551234567"),
        PhoneCountry("TN", "+216", "تونس", "Tunisia", "🇹🇳", "20123456"),
        PhoneCountry("LY", "+218", "ليبيا", "Libya", "🇱🇾", "0912345678"),
        PhoneCountry(
            isoCode = "SD",
            dialCode = "+249",
            nameAr = "السودان",
            nameEn = "Sudan",
            flagEmoji = "🇸🇩",
            exampleLocal = "0912345678",
            metaAvailable = true,
            availabilityNoteAr = "يخضع لتوافر شبكات الاتصالات المحلية وامتثال مزود الخدمة"
        ),
        PhoneCountry("YE", "+967", "اليمن", "Yemen", "🇾🇪", "771234567"),
        PhoneCountry(
            isoCode = "SY",
            dialCode = "+963",
            nameAr = "سوريا",
            nameEn = "Syria",
            flagEmoji = "🇸🇾",
            exampleLocal = "0931234567",
            metaAvailable = false,
            availabilityNoteAr = "تنسيق أو التحقق من أرقام هذه الدولة مقيد إقليميًا حاليًا."
        ),
        PhoneCountry("MR", "+222", "موريتانيا", "Mauritania", "🇲🇷", "22123456"),
        PhoneCountry("SO", "+252", "الصومال", "Somalia", "🇸🇴", "611234567"),
        PhoneCountry("DJ", "+253", "جيبوتي", "Djibouti", "🇩🇯", "77123456"),
        PhoneCountry("KM", "+269", "جزر القمر", "Comoros", "🇰🇲", "3212345"),
        PhoneCountry(
            isoCode = "SE",
            dialCode = "+46",
            nameAr = "السويد (اختبار وتطوير)",
            nameEn = "Sweden (Dev Testing)",
            flagEmoji = "🇸🇪",
            exampleLocal = "0701234567",
            metaAvailable = true,
            isDevTesting = true
        )
    )

    fun findByIso(isoCode: String?): PhoneCountry {
        val code = isoCode?.trim()?.uppercase() ?: return DEFAULT_COUNTRY
        return ALL_COUNTRIES.firstOrNull { it.isoCode == code } ?: DEFAULT_COUNTRY
    }

    fun search(query: String): List<PhoneCountry> {
        val q = PhoneNormalizer.toWesternDigits(query).trim().lowercase()
        if (q.isEmpty()) return ALL_COUNTRIES
        return ALL_COUNTRIES.filter { country ->
            country.nameAr.lowercase().contains(q) ||
                country.nameEn.lowercase().contains(q) ||
                country.dialCode.contains(q) ||
                country.dialDigits.contains(q) ||
                country.isoCode.lowercase().contains(q)
        }
    }
}
