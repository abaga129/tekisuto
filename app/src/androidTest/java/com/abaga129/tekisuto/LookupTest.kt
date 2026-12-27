package com.abaga129.tekisuto

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.pressImeActionButton
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.ui.lookup.LookupActivity
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The lookup screen: OCR on a screenshot, word chips, dictionary search and translation. */
@RunWith(AndroidJUnit4::class)
class LookupTest : AppTest() {

    @Before
    fun setUp() {
        TestApp.importDictionary(Fixtures.termDictionary())
        TestApp.updateProfile { it.copy(ocrService = "mlkit", ocrLanguage = "japanese", translateOcrText = false) }
    }

    private fun chip(text: String) = onView(allOf(withText(text), isDescendantOfA(withId(R.id.words))))

    @Test
    fun scansAScreenshotIntoWordsAndLooksThemUp() {
        val image = Fixtures.textImage("lookup.png", "猫が好きです")
        ActivityScenario.launch<LookupActivity>(LookupActivity.intent(TestApp.context, image)).use {
            eventually(30_000) { chip("猫").check(matches(isDisplayed())) }
            chip("好き").check(matches(isDisplayed()))

            chip("猫").perform(click())
            eventually { onView(withId(R.id.term_text)).check(matches(withText("猫"))) }
            onView(withId(R.id.definition_text)).check(matches(withText(containsString("cat"))))
        }
    }

    @Test
    fun usesTextPassedInWithoutRunningOcr() {
        // A blank image: any words shown must come from the text passed in.
        val blank = Fixtures.textImage("blank.png")
        ActivityScenario.launch<LookupActivity>(LookupActivity.intent(TestApp.context, blank, "日本語を勉強する")).use {
            eventually { chip("日本語").check(matches(isDisplayed())) }
            // Kuromoji splits 勉強する into 勉強 + する; the chip shows the surface form.
            chip("勉強").check(matches(isDisplayed()))
        }
    }

    @Test
    fun searchesTypedText() {
        val blank = Fixtures.textImage("blank.png")
        ActivityScenario.launch<LookupActivity>(LookupActivity.intent(TestApp.context, blank, "")).use {
            eventually { onView(withId(R.id.status)).check(matches(withText(R.string.no_text_found))) }
            onView(withId(R.id.search)).perform(replaceText("べんきょう"), pressImeActionButton())
            eventually { onView(withId(R.id.term_text)).check(matches(withText("勉強"))) }
        }
    }

    @Test
    fun translatesScannedText() {
        TestApp.updateProfile { it.copy(translateOcrText = true, translateTargetLanguage = "en") }
        val image = Fixtures.textImage("translate.png", "猫が好きです")
        ActivityScenario.launch<LookupActivity>(LookupActivity.intent(TestApp.context, image)).use {
            // The first run downloads the Japanese translation model.
            eventually(180_000) { onView(withId(R.id.translation_card)).check(matches(isDisplayed())) }
            onView(withId(R.id.translation)).check(matches(withText(containsString("cat"))))
        }
    }
}
