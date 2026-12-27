package com.abaga129.tekisuto

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import com.abaga129.tekisuto.translation.ScreenTranslation
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** OCR engines and translation run for real on the device (models may download on first use). */
@LargeTest
@RunWith(AndroidJUnit4::class)
class OcrAndTranslationTest : AppTest() {

    private fun recognize(service: String, language: String, vararg lines: String): String = runBlocking {
        TestApp.updateProfile { it.copy(ocrService = service, ocrLanguage = language) }
        val image = Fixtures.bitmap(Fixtures.textImage("ocr-$service-$language.png", *lines))
        hooks.ocr().recognize(image, TestApp.activeProfile()).text
    }

    private fun assertContains(expected: String, actual: String) =
        assertTrue("expected \"$expected\" in \"$actual\"", actual.contains(expected, ignoreCase = true))

    @Test
    fun mlKitReadsLatinText() = assertContains("Hello", recognize("mlkit", "english", "Hello World"))

    @Test
    fun mlKitReadsJapaneseText() = assertContains("猫", recognize("mlkit", "japanese", "猫が好きです"))

    @Test
    fun mlKitKeepsLinesInReadingOrder() {
        val text = recognize("mlkit", "english", "First line", "Second line")
        assertTrue("lines out of order: $text", text.indexOf("First", ignoreCase = true) < text.indexOf("Second", ignoreCase = true))
    }

    @Test
    fun tesseractReadsLatinText() {
        // Downloads eng.traineddata (a few MB) the first time.
        assertContains("Hello", recognize("tesseract", "english", "Hello World"))
    }

    @Test
    fun translatesJapaneseToEnglish() = runBlocking {
        val translation = withTimeout(180_000) { hooks.translator().translate("猫が好きです", "en", "ja") }
        assertContains("cat", translation)
    }

    @Test
    fun translatesEveryBlockOnAScreenshot() = runBlocking {
        TestApp.updateProfile { it.copy(ocrService = "mlkit", ocrLanguage = "japanese", translateTargetLanguage = "en") }
        val screenshot = Fixtures.bitmap(Fixtures.textImage("screen.png", "猫が好きです", "", "日本語を勉強する"))
        val result: ScreenTranslation = withTimeout(180_000) { hooks.screenTranslator().translate(screenshot).last() }

        assertTrue("expected the translation to finish", result.isComplete)
        assertEquals("ja", result.sourceLanguage.code)
        assertTrue("expected at least two text blocks, got ${result.blocks.size}", result.blocks.size >= 2)
        result.blocks.forEach { block ->
            val translated = checkNotNull(block.translation) { "block \"${block.block.text}\" has no translation" }
            assertTrue("\"$translated\" should be English", translated.any { it in 'a'..'z' || it in 'A'..'Z' })
        }
    }
}
