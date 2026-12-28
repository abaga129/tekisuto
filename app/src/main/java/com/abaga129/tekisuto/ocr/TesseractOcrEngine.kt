package com.abaga129.tekisuto.ocr

import android.content.Context
import android.graphics.Bitmap
import com.abaga129.tekisuto.text.OcrLanguage
import com.googlecode.tesseract.android.TessBaseAPI
import com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tesseract OCR. Language data comes from the app's assets if bundled, otherwise it's
 * downloaded once from the tessdata_fast repository into app storage.
 */
@Singleton
class TesseractOcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : OcrEngine {

    private val lock = Mutex()
    private var api: TessBaseAPI? = null
    private var loadedLanguage: String? = null

    override suspend fun recognize(bitmap: Bitmap, language: OcrLanguage): List<List<OcrLine>> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val api = engineFor(tesseractCode(language))
                val scale = downscaleFactor(bitmap)
                val input = if (scale < 1f) {
                    Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
                } else {
                    bitmap
                }
                try {
                    api.setImage(input)
                    api.utF8Text // runs recognition
                    readBlocks(api, 1f / scale)
                } finally {
                    api.clear()
                    if (input !== bitmap) input.recycle()
                }
            }
        }

    override fun close() {
        api?.recycle()
        api = null
        loadedLanguage = null
    }

    /** Groups text lines under the block whose box contains each line's center. */
    private fun readBlocks(api: TessBaseAPI, scale: Float): List<List<OcrLine>> {
        fun scaled(box: Box) = Box(
            (box.left * scale).toInt(), (box.top * scale).toInt(),
            (box.right * scale).toInt(), (box.bottom * scale).toInt(),
        )

        val blockBoxes = mutableListOf<Box>()
        val lines = mutableListOf<OcrLine>()
        val symbols = mutableListOf<OcrSymbol>()
        api.resultIterator?.let { iterator ->
            try {
                iterator.begin()
                do {
                    blockBoxes += scaled(iterator.getBoundingRect(PageIteratorLevel.RIL_BLOCK).toBox())
                } while (iterator.next(PageIteratorLevel.RIL_BLOCK))
                iterator.begin()
                do {
                    val text = iterator.getUTF8Text(PageIteratorLevel.RIL_TEXTLINE)?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        lines += OcrLine(text, scaled(iterator.getBoundingRect(PageIteratorLevel.RIL_TEXTLINE).toBox()))
                    }
                } while (iterator.next(PageIteratorLevel.RIL_TEXTLINE))
                iterator.begin()
                do {
                    val text = iterator.getUTF8Text(PageIteratorLevel.RIL_SYMBOL)?.trim().orEmpty()
                    if (text.isNotEmpty()) symbols += OcrSymbol(text, scaled(iterator.getBoundingRect(PageIteratorLevel.RIL_SYMBOL).toBox()))
                } while (iterator.next(PageIteratorLevel.RIL_SYMBOL))
            } finally {
                iterator.delete()
            }
        }
        // Each character goes to the line containing its center (both lists are in reading order).
        val symbolsByLine = symbols.groupBy { symbol ->
            lines.indexOfFirst { it.bounds.contains(symbol.bounds.centerX, symbol.bounds.centerY) }
        }
        for (i in lines.indices) lines[i] = lines[i].copy(symbols = symbolsByLine[i].orEmpty())
        val grouped = lines.groupBy { line ->
            blockBoxes.indexOfFirst { it.contains(line.bounds.centerX, line.bounds.centerY) }
        }
        return grouped.entries.sortedBy { it.key }.flatMap { (block, blockLines) ->
            // Lines outside every block become blocks of their own.
            if (block >= 0) listOf(blockLines) else blockLines.map { listOf(it) }
        }
    }

    private suspend fun engineFor(code: String): TessBaseAPI {
        api?.takeIf { loadedLanguage == code }?.let { return it }
        close()
        val dataDir = context.getExternalFilesDir(null) ?: context.filesDir
        ensureLanguageData(File(dataDir, "tessdata"), code)
        val engine = TessBaseAPI()
        if (!engine.init(dataDir.absolutePath, code)) {
            engine.recycle()
            throw IOException("Tesseract couldn't load language data for $code")
        }
        engine.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        api = engine
        loadedLanguage = code
        return engine
    }

    private fun ensureLanguageData(dir: File, code: String) {
        dir.mkdirs()
        val file = File(dir, "$code.traineddata")
        if (file.length() > 0) return
        val partial = File(dir, "$code.traineddata.part")
        val asset = "tessdata/$code.traineddata"
        val source = if (context.assets.list("tessdata")?.contains("$code.traineddata") == true) {
            context.assets.open(asset)
        } else {
            URL("https://github.com/tesseract-ocr/tessdata_fast/raw/main/$code.traineddata").openStream()
        }
        source.use { input -> partial.outputStream().use { input.copyTo(it) } }
        if (!partial.renameTo(file)) throw IOException("Couldn't save Tesseract data for $code")
    }

    private companion object {
        const val MAX_DIMENSION = 2000

        fun downscaleFactor(bitmap: Bitmap): Float =
            minOf(1f, MAX_DIMENSION.toFloat() / maxOf(bitmap.width, bitmap.height))

        fun tesseractCode(language: OcrLanguage) = when (language) {
            OcrLanguage.ENGLISH -> "eng"
            OcrLanguage.SPANISH -> "spa"
            OcrLanguage.FRENCH -> "fra"
            OcrLanguage.GERMAN -> "deu"
            OcrLanguage.ITALIAN -> "ita"
            OcrLanguage.PORTUGUESE -> "por"
            OcrLanguage.CHINESE -> "chi_sim"
            OcrLanguage.DEVANAGARI -> "hin"
            OcrLanguage.JAPANESE -> "jpn"
            OcrLanguage.KOREAN -> "kor"
        }
    }
}
