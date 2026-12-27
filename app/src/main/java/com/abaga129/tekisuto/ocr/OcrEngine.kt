package com.abaga129.tekisuto.ocr

import android.graphics.Bitmap
import com.abaga129.tekisuto.text.OcrLanguage

/** A text recognizer. Implementations return raw lines grouped into blocks, with boxes. */
interface OcrEngine {
    /** Recognizes text in [bitmap]. Runs off the main thread; may be slow on first use. */
    suspend fun recognize(bitmap: Bitmap, language: OcrLanguage): List<List<OcrLine>>

    fun close()
}

/** The OCR backends a profile can choose, by the value stored in the profile. */
enum class OcrBackend(val prefValue: String) {
    ML_KIT("mlkit"),
    TESSERACT("tesseract");

    companion object {
        /** Removed backends ("cloud", "glens") fall back to ML Kit. */
        fun fromPref(value: String?): OcrBackend = entries.firstOrNull { it.prefValue == value } ?: ML_KIT
    }
}
