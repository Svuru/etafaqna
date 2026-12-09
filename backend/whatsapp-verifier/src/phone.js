// E.164 phone-number normalization & regional WhatsApp Cloud API availability rules.
// Default market: Egypt (+20), followed by all Arab League countries and Sweden (+46) for dev testing.

export const SUPPORTED_COUNTRIES = [
  { code: "EG", dialCode: "+20", nameEn: "Egypt", nameAr: "مصر", flag: "🇪🇬", minNsn: 10, maxNsn: 10, metaAvailable: true, mobileRegex: /^1[0125]\d{8}$/ },
  { code: "SA", dialCode: "+966", nameEn: "Saudi Arabia", nameAr: "السعودية", flag: "🇸🇦", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^5\d{8}$/ },
  { code: "AE", dialCode: "+971", nameEn: "United Arab Emirates", nameAr: "الإمارات", flag: "🇦🇪", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^5\d{8}$/ },
  { code: "KW", dialCode: "+965", nameEn: "Kuwait", nameAr: "الكويت", flag: "🇰🇼", minNsn: 8, maxNsn: 8, metaAvailable: true },
  { code: "QA", dialCode: "+974", nameEn: "Qatar", nameAr: "قطر", flag: "🇶🇦", minNsn: 8, maxNsn: 8, metaAvailable: true },
  { code: "BH", dialCode: "+973", nameEn: "Bahrain", nameAr: "البحرين", flag: "🇧🇭", minNsn: 8, maxNsn: 8, metaAvailable: true },
  { code: "OM", dialCode: "+968", nameEn: "Oman", nameAr: "عُمان", flag: "🇴🇲", minNsn: 8, maxNsn: 8, metaAvailable: true },
  { code: "JO", dialCode: "+962", nameEn: "Jordan", nameAr: "الأردن", flag: "🇯🇴", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^7\d{8}$/ },
  { code: "IQ", dialCode: "+964", nameEn: "Iraq", nameAr: "العراق", flag: "🇮🇶", minNsn: 10, maxNsn: 10, metaAvailable: true, mobileRegex: /^7\d{9}$/ },
  { code: "LB", dialCode: "+961", nameEn: "Lebanon", nameAr: "لبنان", flag: "🇱🇧", minNsn: 7, maxNsn: 8, metaAvailable: true },
  { code: "PS", dialCode: "+970", nameEn: "Palestine", nameAr: "فلسطين", flag: "🇵🇸", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^5\d{8}$/ },
  { code: "MA", dialCode: "+212", nameEn: "Morocco", nameAr: "المغرب", flag: "🇲🇦", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^[67]\d{8}$/ },
  { code: "DZ", dialCode: "+213", nameEn: "Algeria", nameAr: "الجزائر", flag: "🇩🇿", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^[567]\d{8}$/ },
  { code: "TN", dialCode: "+216", nameEn: "Tunisia", nameAr: "تونس", flag: "🇹🇳", minNsn: 8, maxNsn: 8, metaAvailable: true },
  { code: "LY", dialCode: "+218", nameEn: "Libya", nameAr: "ليبيا", flag: "🇱🇾", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^9\d{8}$/ },
  { code: "SD", dialCode: "+249", nameEn: "Sudan", nameAr: "السودان", flag: "🇸🇩", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^[19]\d{8}$/ },
  { code: "YE", dialCode: "+967", nameEn: "Yemen", nameAr: "اليمن", flag: "🇾🇪", minNsn: 9, maxNsn: 9, metaAvailable: true, mobileRegex: /^7\d{8}$/ },
  { code: "SY", dialCode: "+963", nameEn: "Syria", nameAr: "سوريا", flag: "🇸🇾", minNsn: 9, maxNsn: 9, metaAvailable: false, restrictionReason: "Meta WhatsApp Cloud API does not support Syrian (+963) numbers due to platform restrictions." },
  { code: "MR", dialCode: "+222", nameEn: "Mauritania", nameAr: "موريتانيا", flag: "🇲🇷", minNsn: 8, maxNsn: 8, metaAvailable: true },
  { code: "SO", dialCode: "+252", nameEn: "Somalia", nameAr: "الصومال", flag: "🇸🇴", minNsn: 8, maxNsn: 9, metaAvailable: true },
  { code: "DJ", dialCode: "+253", nameEn: "Djibouti", nameAr: "جيبوتي", flag: "🇩🇯", minNsn: 8, maxNsn: 8, metaAvailable: true },
  { code: "KM", dialCode: "+269", nameEn: "Comoros", nameAr: "جزر القمر", flag: "🇰🇲", minNsn: 7, maxNsn: 7, metaAvailable: true },
  { code: "SE", dialCode: "+46", nameEn: "Sweden", nameAr: "السويد", flag: "🇸🇪", minNsn: 7, maxNsn: 10, metaAvailable: true, mobileRegex: /^7\d{6,9}$/ }
];

const COUNTRY_BY_CODE = new Map(SUPPORTED_COUNTRIES.map((c) => [c.code, c]));

export function toWesternDigits(input) {
  if (typeof input !== "string") return "";
  return input
    .replace(/[\u0660-\u0669]/g, (ch) => String(ch.charCodeAt(0) - 0x0660))
    .replace(/[\u06F0-\u06F9]/g, (ch) => String(ch.charCodeAt(0) - 0x06f0));
}

export function detectEgyptianCarrier(nsn) {
  if (!nsn || nsn.length !== 10) return null;
  if (nsn.startsWith("10")) return "Vodafone Egypt";
  if (nsn.startsWith("11")) return "e& Egypt";
  if (nsn.startsWith("12")) return "Orange Egypt";
  if (nsn.startsWith("15")) return "WE Egypt";
  return null;
}

export function normalizePhoneToE164(countryCode, rawInput) {
  const code = String(countryCode || "EG").trim().toUpperCase();
  const country = COUNTRY_BY_CODE.get(code);
  if (!country) {
    return {
      ok: false,
      errorCode: "UNSUPPORTED_COUNTRY",
      errorMessage: "الدولة المختارة غير مدعومة."
    };
  }
  if (!country.metaAvailable) {
    return {
      ok: false,
      errorCode: "COUNTRY_UNAVAILABLE",
      errorMessage: "خدمة Meta WhatsApp Cloud API غير متاحة حاليًا لهذه الدولة."
    };
  }

  const western = toWesternDigits(String(rawInput || ""));
  let cleaned = western.replace(/[\s\-().\u200E\u200F\u202A-\u202E]/g, "");
  if (!cleaned) {
    return {
      ok: false,
      errorCode: "INVALID_PHONE",
      errorMessage: "أدخل رقم الهاتف."
    };
  }

  const dialDigits = country.dialCode.slice(1);
  if (cleaned.startsWith("+")) {
    cleaned = cleaned.slice(1);
    if (!/^\d+$/.test(cleaned)) {
      return { ok: false, errorCode: "INVALID_PHONE", errorMessage: "صيغة رقم الهاتف غير صحيحة." };
    }
    if (!cleaned.startsWith(dialDigits)) {
      return {
        ok: false,
        errorCode: "COUNTRY_CODE_MISMATCH",
        errorMessage: "رمز الدولة في الرقم لا يطابق الدولة المختارة."
      };
    }
    cleaned = cleaned.slice(dialDigits.length);
  } else if (cleaned.startsWith("00")) {
    cleaned = cleaned.slice(2);
    if (!/^\d+$/.test(cleaned) || !cleaned.startsWith(dialDigits)) {
      return {
        ok: false,
        errorCode: "COUNTRY_CODE_MISMATCH",
        errorMessage: "رمز الدولة في الرقم لا يطابق الدولة المختارة."
      };
    }
    cleaned = cleaned.slice(dialDigits.length);
  } else {
    if (!/^\d+$/.test(cleaned)) {
      return { ok: false, errorCode: "INVALID_PHONE", errorMessage: "يجب أن يحتوي رقم الهاتف على أرقام فقط." };
    }
    if (cleaned.startsWith(dialDigits) && cleaned.length > country.maxNsn) {
      cleaned = cleaned.slice(dialDigits.length);
    }
  }

  // Strip national trunk prefix "0" where applicable (e.g., Egypt 010..., SA 05..., SE 07...)
  if (cleaned.startsWith("0")) {
    cleaned = cleaned.replace(/^0+/, "");
  }

  if (!/^\d+$/.test(cleaned) || cleaned.length < country.minNsn || cleaned.length > country.maxNsn) {
    return {
      ok: false,
      errorCode: "INVALID_PHONE_LENGTH",
      errorMessage: "طول رقم الهاتف غير صحيح للدولة المختارة."
    };
  }

  if (country.mobileRegex && !country.mobileRegex.test(cleaned)) {
    return {
      ok: false,
      errorCode: "INVALID_MOBILE_PREFIX",
      errorMessage: "رقم الهاتف المحمول غير مطابق لنطاق الشبكات المدعومة في هذه الدولة."
    };
  }

  const e164 = `${country.dialCode}${cleaned}`;
  if (!/^\+[1-9]\d{6,14}$/.test(e164)) {
    return { ok: false, errorCode: "INVALID_E164", errorMessage: "صيغة الرقم الدولية غير صالحة." };
  }

  return {
    ok: true,
    e164,
    digitsOnly: e164.slice(1),
    countryCode: country.code,
    carrierHint: country.code === "EG" ? detectEgyptianCarrier(cleaned) : null
  };
}

export function normalizeWebhookSenderE164(waFrom) {
  const digits = toWesternDigits(String(waFrom || "")).replace(/[^\d]/g, "");
  if (!/^[1-9]\d{6,14}$/.test(digits)) {
    return null;
  }
  return `+${digits}`;
}

export function maskE164(e164) {
  if (!e164 || e164.length < 7) return "***";
  const prefix = e164.slice(0, 5);
  const suffix = e164.slice(-3);
  return `${prefix}****${suffix}`;
}
