package com.example.phone

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil

sealed class PhoneNormalizationResult {
    data class Valid(
        val e164: String,
        val nationalDisplay: String,
        val country: PhoneCountry,
        val carrierHintAr: String? = null
    ) : PhoneNormalizationResult()

    data class Invalid(
        val errorCode: String,
        val messageAr: String
    ) : PhoneNormalizationResult()
}

object PhoneNormalizer {
    private val phoneUtil: PhoneNumberUtil by lazy { PhoneNumberUtil.getInstance() }

    fun toWesternDigits(input: String): String {
        if (input.isEmpty()) return input
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - '\u0660'.code)).toChar())
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - '\u06F0'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun sanitizePhoneInput(raw: String): String {
        val western = toWesternDigits(raw)
        val filtered = buildString {
            western.forEachIndexed { idx, ch ->
                if (ch.isDigit() || (ch == '+' && idx == 0) || ch == ' ') {
                    append(ch)
                }
            }
        }
        return filtered.take(22)
    }

    fun detectEgyptianCarrierLabelAr(e164: String): String? {
        if (!e164.startsWith("+20") || e164.length != 13) return null
        val prefix = e164.substring(3, 5)
        return when (prefix) {
            "10" -> "فودافون مصر (Vodafone)"
            "11" -> "إي آند مصر (e&)"
            "12" -> "أورنج مصر (Orange)"
            "15" -> "المصرية للاتصالات (WE)"
            else -> null
        }
    }

    fun normalize(country: PhoneCountry, rawInput: String): PhoneNormalizationResult {
        if (!country.metaAvailable) {
            return PhoneNormalizationResult.Invalid(
                errorCode = "COUNTRY_UNAVAILABLE",
                messageAr = country.availabilityNoteAr
                    ?: "تنسيق أرقام هذه الدولة غير متاح حاليًا."
            )
        }

        val cleaned = toWesternDigits(rawInput)
            .replace(Regex("[\\s\\-().\\u200E\\u200F\\u202A-\\u202E]"), "")
        if (cleaned.isBlank()) {
            return PhoneNormalizationResult.Invalid(
                errorCode = "EMPTY",
                messageAr = "أدخل رقم الهاتف للتنسيق الدولي E.164."
            )
        }

        val candidate = when {
            cleaned.startsWith("+") -> cleaned
            cleaned.startsWith("00") -> "+${cleaned.substring(2)}"
            else -> cleaned
        }

        if (candidate.startsWith("+") && !candidate.startsWith(country.dialCode)) {
            return PhoneNormalizationResult.Invalid(
                errorCode = "COUNTRY_MISMATCH",
                messageAr = "رمز الدولة المكتوب لا يطابق الدولة المختارة (${country.nameAr} ${country.dialCode})."
            )
        }

        val parsed = try {
            phoneUtil.parse(candidate, country.isoCode)
        } catch (_: NumberParseException) {
            return PhoneNormalizationResult.Invalid(
                errorCode = "PARSE_ERROR",
                messageAr = "صيغة رقم الهاتف غير صحيحة للدولة المختارة."
            )
        }

        if (parsed.countryCode.toString() != country.dialDigits) {
            return PhoneNormalizationResult.Invalid(
                errorCode = "COUNTRY_MISMATCH",
                messageAr = "رمز الدولة لا يطابق ${country.nameAr} (${country.dialCode})."
            )
        }

        if (!phoneUtil.isValidNumberForRegion(parsed, country.isoCode)) {
            return PhoneNormalizationResult.Invalid(
                errorCode = "INVALID_NUMBER",
                messageAr = "رقم الهاتف غير صالح لدولة ${country.nameAr}. مثال: ${country.exampleLocal}"
            )
        }

        val e164 = phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)

        // Egypt strict mobile network verification (Vodafone 010, e& 011, Orange 012, WE 015)
        if (country.isoCode == "EG") {
            val nsn = e164.removePrefix("+20")
            if (nsn.length != 10 || !nsn.startsWith("1") || nsn[1] !in charArrayOf('0', '1', '2', '5')) {
                return PhoneNormalizationResult.Invalid(
                    errorCode = "EG_MOBILE_ONLY",
                    messageAr = "أدخل رقم محمول مصري صحيح يبدأ بـ 010 أو 011 أو 012 أو 015."
                )
            }
        }

        val national = phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.NATIONAL)
        val carrierHint = if (country.isoCode == "EG") detectEgyptianCarrierLabelAr(e164) else null

        return PhoneNormalizationResult.Valid(
            e164 = e164,
            nationalDisplay = national,
            country = country,
            carrierHintAr = carrierHint
        )
    }
}
