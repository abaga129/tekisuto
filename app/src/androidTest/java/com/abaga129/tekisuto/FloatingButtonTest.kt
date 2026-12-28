package com.abaga129.tekisuto

import android.Manifest
import android.graphics.Point
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.abaga129.tekisuto.data.repository.AppWhitelistRepository
import com.abaga129.tekisuto.debug.SampleTextActivity
import com.abaga129.tekisuto.service.overlay.ScreenOverlayView
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.FloatingService
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import com.abaga129.tekisuto.support.waitUntil
import com.abaga129.tekisuto.ui.capture.CameraCaptureActivity
import com.abaga129.tekisuto.ui.lookup.LookupActivity
import com.yalantis.ucrop.UCropActivity
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End to end through the accessibility service: the floating button, its menu, and the
 * screen overlay (tappable words, dictionary card, "Translate all") drawn over another screen.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class FloatingButtonTest : AppTest() {

    @get:Rule
    val camera: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    private lateinit var device: UiDevice
    private val pkg get() = TestApp.packageName
    private val settings get() = hooks.settings()

    private fun res(id: String): BySelector = By.res(pkg, id)

    @Before
    fun setUp() {
        device = TestApp.device()
        TestApp.importDictionary(Fixtures.termDictionary())
        TestApp.updateProfile {
            it.copy(ocrService = "mlkit", ocrLanguage = "japanese", translateOcrText = false, translateTargetLanguage = "en")
        }
        FloatingService.enable()
        TestApp.context.startActivity(SampleTextActivity.intent(TestApp.context, "猫が好きです", "日本語を勉強する", "パンを食べた"))
        assertTrue("sample text not shown", device.wait(Until.hasObject(By.text("猫が好きです")), 10_000))
        settings.floatingButtonVisible = true
    }

    @After
    fun tearDown() {
        settings.floatingButtonVisible = false
        // Close an overlay a failed test may have left open.
        if (device.hasObject(res("overlay_toolbar"))) device.pressBack()
    }

    // Helpers

    private fun button(): UiObject2 =
        checkNotNull(device.wait(Until.findObject(res("floating_button")), 10_000)) { "the floating button isn't showing" }

    private fun assertButtonGone() =
        assertTrue("the floating button should be hidden", device.wait(Until.gone(res("floating_button")), 10_000))

    private fun openMenuItem(id: String) {
        button().click()
        checkNotNull(device.wait(Until.findObject(res(id)), 5_000)) { "menu item $id didn't appear" }.click()
    }

    /** Two taps inside the double-tap timeout; UiAutomator's own clicks are too slow for that. */
    private fun doubleTap(target: UiObject2) {
        val center = target.visibleCenter
        val start = SystemClock.uptimeMillis()
        listOf(0L to MotionEvent.ACTION_DOWN, 40L to MotionEvent.ACTION_UP, 120L to MotionEvent.ACTION_DOWN, 160L to MotionEvent.ACTION_UP)
            .forEach { (offset, action) ->
                val downTime = if (offset < 100) start else start + 120
                val event = MotionEvent.obtain(downTime, start + offset, action, center.x.toFloat(), center.y.toFloat(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                TestApp.uiAutomation.injectInputEvent(event, true)
                event.recycle()
            }
    }

    private val overlayItems: BySelector get() = By.clazz(ScreenOverlayView::class.java.name)

    /** Opens the overlay from the menu and waits for the words to be read. Returns them. */
    private fun openOverlay(): List<UiObject2> {
        openMenuItem("btn_read_screen")
        return awaitWords()
    }

    private fun awaitWords(): List<UiObject2> {
        assertTrue("overlay didn't open", device.wait(Until.hasObject(res("overlay_toolbar")), 10_000))
        val hint = TestApp.context.getString(R.string.overlay_word_hint)
        assertTrue("words weren't read", device.wait(Until.hasObject(res("overlay_status").text(hint)), 30_000))
        val words = device.findObjects(overlayItems)
        assertTrue("expected words on the overlay", words.isNotEmpty())
        return words
    }

    private fun word(text: String): UiObject2 =
        checkNotNull(device.findObject(overlayItems.text(text))) { "no word \"$text\" in ${device.findObjects(overlayItems).map { it.text }}" }

    /** Waits for the word card to show a dictionary entry whose definition contains [meaning]. */
    private fun assertCardShows(meaning: String) {
        val found = device.wait(Until.hasObject(res("definition_text").textContains(meaning)), 10_000)
        assertTrue("word card should show \"$meaning\"", found)
    }

    private fun assertOverlayClosed() =
        assertTrue("overlay should close", device.wait(Until.gone(res("overlay_toolbar")), 10_000))

    // Tests

    @Test
    fun buttonShowsAndItsMenuOpensAndCloses() {
        openMenuItem("btn_close")
        assertTrue("menu should close", device.wait(Until.gone(res("btn_read_screen")), 5_000))
        button()
    }

    @Test
    fun readScreenOutlinesEachWordWithoutTranslatingIt() {
        val words = openOverlay().map { it.text }
        assertTrue("expected the original words, got $words", listOf("猫", "好き", "日本語", "勉強").all { it in words })
        assertTrue("particles aren't words: $words", "が" !in words && "を" !in words)
        // Nothing is translated until asked.
        assertFalse(device.hasObject(res("overlay_word_card")))
        // The button stays out of the way while the overlay is up.
        assertFalse(device.hasObject(res("floating_button")))

        device.pressBack()
        assertOverlayClosed()
        button()
    }

    @Test
    fun tappingAWordShowsItsDictionaryCard() {
        openOverlay()
        word("猫").click()
        assertTrue(device.wait(Until.hasObject(res("overlay_word").text("猫")), 5_000))
        assertCardShows("cat")
        assertTrue("the word is selected", word("猫").isSelected)

        // Tapping another word switches the card.
        word("好き").click()
        assertTrue(device.wait(Until.hasObject(res("overlay_word").text("好き")), 5_000))
        assertCardShows("fond of")

        // The card's close button hides it.
        device.findObject(res("overlay_word_close")).click()
        assertTrue(device.wait(Until.gone(res("overlay_word_card")), 5_000))
    }

    @Test
    fun inflectedWordsAreLookedUpByTheirDictionaryForm() {
        openOverlay()
        val eat = checkNotNull(device.findObject(overlayItems.textStartsWith("食べ"))) { "食べ… not found" }
        eat.click()
        assertTrue(device.wait(Until.hasObject(res("overlay_word_base").textContains("食べる")), 5_000))
        assertCardShows("to eat")
    }

    @Test
    fun theWordCardTranslatesTheSentenceOnRequest() {
        openOverlay()
        word("猫").click()
        assertCardShows("cat")
        assertFalse("no translation before asking", device.hasObject(res("overlay_sentence_translation")))
        device.findObject(res("overlay_translate_sentence")).click()
        // The first run downloads the Japanese translation model.
        val translated = device.wait(Until.hasObject(res("overlay_sentence_translation").textContains("cat")), 180_000)
        assertTrue("sentence translation should mention cats", translated)
    }

    @Test
    fun theWordCardOpensTheLookupScreenWithTheSentence() {
        openOverlay()
        word("猫").click()
        assertCardShows("cat")
        device.findObject(res("overlay_open_lookup")).click()
        val lookup = TestApp.awaitActivity(LookupActivity::class.java)
        // OCR may group the sample lines into one block; the sentence starts with the tapped word's line.
        assertTrue(lookup.intent.getStringExtra(LookupActivity.EXTRA_TEXT).orEmpty().startsWith("猫が好きです"))
        assertOverlayClosed()
    }

    @Test
    fun translateAllSwitchesToTranslatedBlocksAndBack() {
        openOverlay()
        device.findObject(res("overlay_mode")).click()
        val done = TestApp.context.getString(R.string.overlay_block_hint)
        assertTrue("translation didn't finish", device.wait(Until.hasObject(res("overlay_status").text(done)), 180_000))
        val blocks = device.findObjects(overlayItems).map { it.text.orEmpty() }
        assertTrue("translations should be English: $blocks", blocks.all { text -> text.any { it in 'a'..'z' || it in 'A'..'Z' } })
        assertTrue("expected 'cat' among $blocks", blocks.any { it.contains("cat", ignoreCase = true) })

        // A translated block's card can open the lookup screen.
        device.findObject(overlayItems.textContains("cat")).click()
        assertTrue(device.wait(Until.hasObject(res("overlay_detail_original").textContains("猫")), 5_000))

        // "Words" goes back to the outlined original words.
        device.findObject(res("overlay_mode")).click()
        assertTrue(device.wait(Until.hasObject(overlayItems.text("猫")), 5_000))
    }

    @Test
    fun doubleTapOpensTheOverlayAndTheCloseButtonCloses() {
        doubleTap(button())
        awaitWords()
        device.findObject(res("overlay_close")).click()
        assertOverlayClosed()
        button()
    }

    @Test
    fun scanAndLookUpCropsTheScreenThenLooksUpItsWords() {
        openMenuItem("btn_ocr")
        TestApp.awaitActivity(UCropActivity::class.java)
        checkNotNull(device.wait(Until.findObject(res("menu_crop")), 10_000)) { "crop screen has no confirm button" }.click()
        TestApp.awaitActivity(LookupActivity::class.java, timeoutMs = 20_000)
        // Any of the sample words: one misread character (猫 → 描) shouldn't fail the flow.
        val sample = java.util.regex.Pattern.compile("好き|日本語|勉強|猫")
        assertTrue("OCR should find the sample words on the screen", device.wait(Until.hasObject(By.text(sample)), 30_000))
    }

    @Test
    fun cameraScanOpensTheCamera() {
        openMenuItem("btn_camera_ocr")
        TestApp.awaitActivity(CameraCaptureActivity::class.java)
    }

    @Test
    fun exitHidesTheButtonUntilTheAppShowsItAgain() {
        openMenuItem("btn_exit_tekisuto")
        assertButtonGone()
        assertFalse(settings.floatingButtonVisible)

        settings.floatingButtonVisible = true
        button()
    }

    @Test
    fun whitelistLimitsWhereTheButtonAppears() {
        button()
        settings.whitelistEnabled = true
        assertButtonGone()

        hooks.whitelist().setSelected(AppWhitelistRepository.App(pkg, "Tekisuto"), true)
        button()
    }

    @Test
    fun draggingTheButtonRemembersItsPosition() {
        val before = Point(settings.floatingButtonX, settings.floatingButtonY)
        button().drag(Point(device.displayWidth / 2, device.displayHeight / 2), 800)
        waitUntil(description = "the new position to be saved") {
            Point(settings.floatingButtonX, settings.floatingButtonY) != before
        }
        assertNotEquals(before, Point(settings.floatingButtonX, settings.floatingButtonY))
        // A drag isn't a tap: the menu stays closed.
        assertEquals(false, device.hasObject(res("btn_read_screen")))
    }

    companion object {
        @JvmStatic
        @AfterClass
        fun turnOffService() = FloatingService.disable()
    }
}
