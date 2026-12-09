package com.lhacenmed.sona.core.model

/**
 * Every language Sona's translator - Google Translate's free endpoint, `TextTranslator` - translates into, as BCP 47 codes:
 * its own list, read from `translate_a/l?client=gtx` in December 2026, with its old codes made standard ("he" for its "iw",
 * "jv" for "jw", "zh-Hans" and "zh-Hant" for "zh-CN" and "zh-TW"), all of which it takes. A code it does not know it refuses
 * outright, so only these are ever offered.
 */
val TranslationLanguages: List<String> = listOf(
    "ab", "ace", "ach", "aa", "af", "sq", "alz", "am", "ar", "hy", "as", "av", "awa", "ay", "az", "ban", "bal", "bm",
    "bci", "ba", "eu", "btx", "bts", "bbc", "be", "bem", "bn", "bew", "bho", "bik", "bs", "br", "bg", "bua", "yue",
    "ca", "ceb", "ch", "ce", "ny", "zh-Hans", "zh-Hant", "chk", "cv", "co", "crh", "crh-Latn", "hr", "cs", "da",
    "fa-AF", "dv", "din", "doi", "dov", "nl", "dyu", "dz", "en", "eo", "et", "ee", "fo", "fj", "tl", "fi", "fon", "fr",
    "fr-CA", "fy", "fur", "ff", "gaa", "gl", "ka", "de", "el", "gn", "gu", "ht", "cnh", "ha", "haw", "he", "hil", "hi",
    "hmn", "hu", "hrx", "iba", "is", "ig", "ilo", "id", "iu-Latn", "iu", "ga", "it", "jam", "ja", "jv", "kac", "kl",
    "kn", "kr", "pam", "kk", "kha", "km", "cgg", "kg", "rw", "ktu", "trp", "kv", "gom", "ko", "kri", "ku", "ckb", "ky",
    "lo", "ltg", "la", "lv", "lij", "li", "ln", "lt", "lmo", "lg", "luo", "lb", "mk", "mad", "mai", "mak", "mg", "ms",
    "ms-Arab", "ml", "mt", "mam", "gv", "mi", "mr", "mh", "mwr", "mfe", "chm", "mni-Mtei", "min", "lus", "mn", "my",
    "nhe", "ndc-ZW", "nr", "new", "ne", "bm-Nkoo", "no", "nus", "oc", "or", "om", "os", "pag", "pap", "ps", "fa", "pl",
    "pt", "pt-PT", "pa", "pa-Arab", "qu", "kek", "rom", "ro", "rn", "ru", "se", "sm", "sg", "sa", "sat-Latn", "sat",
    "gd", "nso", "sr", "st", "crs", "shn", "sn", "scn", "szl", "sd", "si", "sk", "sl", "so", "es", "su", "sus", "sw",
    "ss", "sv", "ty", "tg", "ber-Latn", "ber", "ta", "tt", "te", "tet", "th", "bo", "ti", "tiv", "tpi", "to", "lua",
    "ts", "tn", "tcy", "tum", "tr", "tk", "tyv", "ak", "udm", "uk", "ur", "ug", "uz", "ve", "vec", "vi", "war", "cy",
    "wo", "xh", "sah", "yi", "yo", "yua", "zap", "zu",
)
