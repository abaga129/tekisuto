package com.abaga129.tekisuto.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.abaga129.tekisuto.text.OcrLanguage
import com.abaga129.tekisuto.text.OcrLanguage.Script
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Google ML Kit text recognition (bundled models, fully on-device). */
@Singleton
class MlKitOcrEngine @Inject constructor() : OcrEngine {

    private val recognizers = ConcurrentHashMap<Script, TextRecognizer>()

    override suspend fun recognize(bitmap: Bitmap, language: OcrLanguage): List<List<OcrLine>> {
        val text = recognizer(language.script).process(InputImage.fromBitmap(bitmap, 0)).await()
        return text.textBlocks.map { block ->
            block.lines.mapNotNull { line ->
                line.boundingBox?.let { bounds ->
                    val symbols = line.elements.flatMap { element ->
                        element.symbols.mapNotNull { symbol -> symbol.boundingBox?.let { OcrSymbol(symbol.text, it.toBox()) } }
                    }
                    OcrLine(line.text, bounds.toBox(), symbols)
                }
            }
        }
    }

    override fun close() {
        recognizers.values.forEach { it.close() }
        recognizers.clear()
    }

    private fun recognizer(script: Script): TextRecognizer = recognizers.getOrPut(script) {
        TextRecognition.getClient(
            when (script) {
                Script.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
                Script.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
                Script.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
                Script.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
                Script.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
            },
        )
    }
}

internal fun Rect.toBox() = Box(left, top, right, bottom)
