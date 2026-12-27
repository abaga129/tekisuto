package com.abaga129.tekisuto.ocr

import android.graphics.Bitmap
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.text.OcrLanguage
import javax.inject.Inject
import javax.inject.Singleton

/** Runs OCR with the active profile's backend and language and returns laid-out blocks. */
@Singleton
class OcrService @Inject constructor(
    private val profiles: ProfileRepository,
    private val mlKit: MlKitOcrEngine,
    private val tesseract: TesseractOcrEngine,
) {
    suspend fun recognize(bitmap: Bitmap, profile: ProfileEntity? = null): OcrResult {
        val settings = profile ?: profiles.requireActive()
        val language = OcrLanguage.fromPref(settings.ocrLanguage)
        val engine = when (OcrBackend.fromPref(settings.ocrService)) {
            OcrBackend.ML_KIT -> mlKit
            OcrBackend.TESSERACT -> tesseract
        }
        val raw = engine.recognize(bitmap, language)
        val corrected = if (language.script == OcrLanguage.Script.LATIN) {
            raw.map { block -> block.map { it.copy(text = OcrTextCorrection.correctLatin(it.text)) } }
        } else {
            raw
        }
        return OcrResult(OcrLayout.arrange(corrected, language.isCjk), bitmap.width, bitmap.height)
    }
}
