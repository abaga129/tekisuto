package com.abaga129.tekisuto.text

/**
 * The language a profile scans. [prefValue] is what profiles store; [script] picks the OCR
 * model; [code] is the BCP-47 code used for translation and speech.
 */
enum class OcrLanguage(val prefValue: String, val script: Script, val code: String) {
    ENGLISH("english", Script.LATIN, "en"),
    SPANISH("spanish", Script.LATIN, "es"),
    FRENCH("french", Script.LATIN, "fr"),
    GERMAN("german", Script.LATIN, "de"),
    ITALIAN("italian", Script.LATIN, "it"),
    PORTUGUESE("portuguese", Script.LATIN, "pt"),
    CHINESE("chinese", Script.CHINESE, "zh"),
    DEVANAGARI("devanagari", Script.DEVANAGARI, "hi"),
    JAPANESE("japanese", Script.JAPANESE, "ja"),
    KOREAN("korean", Script.KOREAN, "ko");

    enum class Script { LATIN, CHINESE, DEVANAGARI, JAPANESE, KOREAN }

    val isCjk: Boolean get() = script == Script.CHINESE || script == Script.JAPANESE || script == Script.KOREAN

    companion object {
        /** Older profiles stored "latin"; anything unknown is treated as English. */
        fun fromPref(value: String?): OcrLanguage = entries.firstOrNull { it.prefValue == value } ?: ENGLISH
    }
}
