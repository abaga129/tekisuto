package com.abaga129.tekisuto.translation

import android.graphics.Bitmap
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.ocr.OcrBlock
import com.abaga129.tekisuto.ocr.OcrResult
import com.abaga129.tekisuto.ocr.OcrService
import com.abaga129.tekisuto.ocr.OcrWord
import com.abaga129.tekisuto.ocr.OcrWords
import com.abaga129.tekisuto.text.OcrLanguage
import com.abaga129.tekisuto.text.WordSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What was read on a screenshot: the OCR result and where each word is. */
data class ScreenScan(
    val ocr: OcrResult,
    val words: List<OcrWord>,
    val language: OcrLanguage,
    /** The profile's translation language, for "Translate all" and sentence translations. */
    val targetLanguage: String,
) {
    /** The paragraph [block] forms: line breaks inside a block are layout, not meaning. */
    fun sentence(block: Int): String = ocr.blocks.getOrNull(block)?.let { paragraph(it, language) }.orEmpty()
}

/** Reads a screenshot for the screen overlay: OCR, then words with their positions. */
class ScreenReader @Inject constructor(
    private val profiles: ProfileRepository,
    private val ocr: OcrService,
    private val segmenter: WordSegmenter,
) {
    suspend fun read(bitmap: Bitmap): ScreenScan {
        val profile = profiles.requireActive()
        val language = OcrLanguage.fromPref(profile.ocrLanguage)
        val result = ocr.recognize(bitmap, profile)
        // Japanese and Chinese are written without spaces, so wrapped words join back up.
        val separator = if (language.code == "ja" || language.code == "zh") "" else " "
        val words = withContext(Dispatchers.Default) {
            OcrWords.locate(result, separator) { segmenter.segment(it, language.code) }
        }
        return ScreenScan(result, words, language, profile.translateTargetLanguage)
    }
}

/** A recognized block and, once ready, its translation. */
data class TranslatedBlock(val block: OcrBlock, val translation: String? = null)

/** The state of one screen translation; [blocks] fill in their translations progressively. */
data class ScreenTranslation(
    val ocr: OcrResult,
    val blocks: List<TranslatedBlock>,
    val sourceLanguage: OcrLanguage,
    val targetLanguage: String,
) {
    val isComplete: Boolean get() = blocks.all { it.translation != null }
}

/** Machine translation of what a [ScreenScan] read, for the overlay's "Translate all" view. */
class ScreenTranslator @Inject constructor(
    private val translator: TextTranslator,
) {
    /**
     * Emits the blocks without translations first, then again each time a block is
     * translated. Blocks are translated in reading order.
     */
    fun translate(scan: ScreenScan): Flow<ScreenTranslation> = flow {
        val result = scan.ocr
        var state = ScreenTranslation(result, result.blocks.map { TranslatedBlock(it) }, scan.language, scan.targetLanguage)
        emit(state)
        result.blocks.forEachIndexed { index, block ->
            val translation = translator.translate(paragraph(block, scan.language), scan.targetLanguage, scan.language.code)
            state = state.copy(blocks = state.blocks.toMutableList().also { it[index] = TranslatedBlock(block, translation) })
            emit(state)
        }
    }

    /** Translates the sentence (block) a word belongs to. */
    suspend fun translateSentence(scan: ScreenScan, block: Int): String =
        translator.translate(scan.sentence(block), scan.targetLanguage, scan.language.code)
}

/** Joins a block's lines into one paragraph: without spaces for CJK scripts. */
private fun paragraph(block: OcrBlock, language: OcrLanguage): String =
    block.lines.joinToString(if (language.isCjk) "" else " ") { it.text.trim() }
