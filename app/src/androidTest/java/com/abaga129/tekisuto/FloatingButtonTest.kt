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
import com.abaga129.tekisuto.service.overlay.TranslationOverlayView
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
 * Lens-style translation overlay drawn over another screen.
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
        TestApp.context.startActivity(SampleTextActivity.intent(TestApp.context, "猫が好きです", "日本語を勉強する"))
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

    /** Waits for the overlay to finish recognizing and translating. Returns its blocks. */
    private fun awaitTranslatedOverlay(): List<UiObject2> {
        assertTrue("overlay didn't open", device.wait(Until.hasObject(res("overlay_toolbar")), 10_000))
        val hint = TestApp.context.getString(R.string.overlay_tap_hint)
        // The first run downloads the Japanese translation model.
        assertTrue("translation didn't finish", device.wait(Until.hasObject(res("overlay_status").text(hint)), 180_000))
        val blocks = device.findObjects(By.clazz(TranslationOverlayView::class.java.name))
        assertTrue("expected text blocks on the overlay", blocks.isNotEmpty())
        return blocks
    }

    private fun assertOverlayClosed() =
        assertTrue("overlay should close", device.wait(Until.gone(res("overlay_toolbar")), 10_000))

    // Tests

    @Test
    fun buttonShowsAndItsMenuOpensAndCloses() {
        openMenuItem("btn_close")
        assertTrue("menu should close", device.wait(Until.gone(res("btn_translate_screen")), 5_000))
        button()
    }

    @Test
    fun translateScreenCoversTextWithTranslations() {
        openMenuItem("btn_translate_screen")
        val blocks = awaitTranslatedOverlay()
        val texts = blocks.map { it.text.orEmpty() }
        assertTrue("translations should be English: $texts", texts.all { text -> text.any { it in 'a'..'z' || it in 'A'..'Z' } })
        assertTrue("expected 'cat' among $texts", texts.any { it.contains("cat", ignoreCase = true) })

        // "Original" shows the untranslated text again.
        device.findObject(res("overlay_toggle_original")).click()
        waitUntil(description = "original text") {
            device.findObjects(By.clazz(TranslationOverlayView::class.java.name)).any { it.text.orEmpty().contains("猫") }
        }
        device.findObject(res("overlay_toggle_original")).click()

        // The button stays out of the way while the overlay is up.
        assertFalse(device.hasObject(res("floating_button")))

        device.pressBack()
        assertOverlayClosed()
        button()
    }

    @Test
    fun tappingABlockShowsDetailsAndLooksUpItsWords() {
        openMenuItem("btn_translate_screen")
        val catBlock = awaitTranslatedOverlay().first { it.text.orEmpty().contains("cat", ignoreCase = true) }
        catBlock.click()

        val original = checkNotNull(device.wait(Until.findObject(res("overlay_detail_original")), 5_000)) { "no detail panel" }
        assertTrue("detail shows the original: ${original.text}", original.text.contains("猫"))
        assertTrue(device.findObject(res("overlay_detail_translation")).text.contains("cat", ignoreCase = true))
        device.findObject(res("overlay_copy")).click()

        device.findObject(res("overlay_look_up")).click()
        val lookup = TestApp.awaitActivity(LookupActivity::class.java)
        assertTrue(lookup.intent.getStringExtra(LookupActivity.EXTRA_TEXT).orEmpty().contains("猫"))
        assertOverlayClosed()
        assertTrue("word chips should appear", device.wait(Until.hasObject(By.text("猫")), 10_000))
    }

    @Test
    fun doubleTapTranslatesAndTheCloseButtonCloses() {
        doubleTap(button())
        awaitTranslatedOverlay()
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
        assertTrue("OCR should find 猫 on the screen", device.wait(Until.hasObject(By.text("猫")), 30_000))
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
        assertEquals(false, device.hasObject(res("btn_translate_screen")))
    }

    companion object {
        @JvmStatic
        @AfterClass
        fun turnOffService() = FloatingService.disable()
    }
}
