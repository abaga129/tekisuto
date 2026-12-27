package com.abaga129.tekisuto.translation

import android.graphics.Bitmap
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.ocr.OcrBlock
import com.abaga129.tekisuto.ocr.OcrResult
import com.abaga129.tekisuto.ocr.OcrService
import com.abaga129.tekisuto.text.OcrLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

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

/** OCR plus translation for a whole screenshot, as used by the Lens-style overlay. */
class ScreenTranslator @Inject constructor(
    private val profiles: ProfileRepository,
    private val ocr: OcrService,
    private val translator: TextTranslator,
) {
    /**
     * Emits the OCR result first (blocks without translations), then again each time a
     * block is translated. Blocks are translated in reading order.
     */
    fun translate(bitmap: Bitmap): Flow<ScreenTranslation> = flow {
        val profile = profiles.requireActive()
        val source = OcrLanguage.fromPref(profile.ocrLanguage)
        val target = profile.translateTargetLanguage
        val result = ocr.recognize(bitmap, profile)

        var state = ScreenTranslation(result, result.blocks.map { TranslatedBlock(it) }, source, target)
        emit(state)
        result.blocks.forEachIndexed { index, block ->
            val translation = translator.translate(paragraph(block, source), target, source.code)
            state = state.copy(blocks = state.blocks.toMutableList().also { it[index] = TranslatedBlock(block, translation) })
            emit(state)
        }
    }

    /** Line breaks inside a block are layout, not meaning: join lines into one paragraph. */
    private fun paragraph(block: OcrBlock, language: OcrLanguage): String =
        block.lines.joinToString(if (language.isCjk) "" else " ") { it.text.trim() }
}
