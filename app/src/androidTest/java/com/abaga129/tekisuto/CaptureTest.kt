package com.abaga129.tekisuto

import android.Manifest
import androidx.camera.view.PreviewView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.support.waitUntil
import com.abaga129.tekisuto.ui.capture.CameraCaptureActivity
import com.abaga129.tekisuto.ui.capture.ImageCropActivity
import com.abaga129.tekisuto.ui.lookup.LookupActivity
import com.yalantis.ucrop.UCropActivity
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Getting images in: the crop screen (used after a screen scan) and the camera. */
@RunWith(AndroidJUnit4::class)
class CaptureTest : AppTest() {

    @get:Rule
    val camera: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    @Before
    fun setUp() {
        TestApp.importDictionary(Fixtures.termDictionary())
        TestApp.updateProfile { it.copy(ocrService = "mlkit", ocrLanguage = "japanese", translateOcrText = false) }
    }

    @Test
    fun croppingAScreenshotOpensTheLookup() {
        val screenshot = Fixtures.textImage("screenshot.jpg", "猫が好きです")
        ActivityScenario.launch<ImageCropActivity>(ImageCropActivity.intent(TestApp.context, screenshot)).use {
            TestApp.awaitActivity(UCropActivity::class.java)
            eventually(15_000) {
                onView(withId(com.yalantis.ucrop.R.id.menu_crop)).perform(click())
                TestApp.awaitActivity(LookupActivity::class.java, timeoutMs = 3_000)
            }
            eventually(30_000) {
                onView(allOf(withText("猫"), isDescendantOfA(withId(R.id.words)))).check(matches(isDisplayed()))
            }
        }
    }

    @Test
    fun aMissingScreenshotClosesTheCropScreen() {
        val missing = File(TestApp.context.cacheDir, "does-not-exist.jpg")
        ActivityScenario.launch<ImageCropActivity>(ImageCropActivity.intent(TestApp.context, missing)).use { scenario ->
            waitUntil(description = "the crop screen to close") {
                scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED
            }
        }
    }

    @Test
    fun takingAPhotoOpensTheLookup() {
        ActivityScenario.launch(CameraCaptureActivity::class.java).use { scenario ->
            waitUntil(20_000, "the camera preview to start") {
                var streaming = false
                scenario.onActivity {
                    val preview = it.findViewById<PreviewView>(R.id.viewFinder)
                    streaming = preview.previewStreamState.value == PreviewView.StreamState.STREAMING
                }
                streaming
            }
            onView(withId(R.id.zoom_in_button)).perform(click())
            onView(withId(R.id.image_capture_button)).perform(click())
            val lookup = TestApp.awaitActivity(LookupActivity::class.java, timeoutMs = 20_000)
            val photo = lookup.intent.getStringExtra(LookupActivity.EXTRA_SCREENSHOT)?.let(::File)
            assertTrue("expected the photo to be saved", photo?.exists() == true && photo.length() > 0)
        }
    }
}
