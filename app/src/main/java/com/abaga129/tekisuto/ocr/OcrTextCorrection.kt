package com.abaga129.tekisuto.ocr

/** Fixes common digit/letter mix-ups in Latin-script OCR output (0 vs O, 1 vs I). */
object OcrTextCorrection {
    private val ZERO_BETWEEN_LETTERS = Regex("(?<=[a-zA-Z])0(?=[a-zA-Z])")
    private val ZERO_STARTING_WORD = Regex("\\b0(?=[a-z])")
    private val ZERO_AFTER_CAPITAL = Regex("(?<=[A-Z])0")
    private val ONE_STARTING_WORD = Regex("\\b1(?=[a-z])")

    fun correctLatin(text: String): String = text
        .replace(ZERO_BETWEEN_LETTERS, "o")
        .replace(ZERO_STARTING_WORD, "O")
        .replace(ZERO_AFTER_CAPITAL, "O")
        .replace(ONE_STARTING_WORD, "I")
}
