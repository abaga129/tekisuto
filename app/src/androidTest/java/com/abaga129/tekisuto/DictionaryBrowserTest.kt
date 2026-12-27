package com.abaga129.tekisuto

import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.support.waitUntil
import com.abaga129.tekisuto.ui.dictionary.DictionaryBrowserActivity
import com.abaga129.tekisuto.ui.settings.SettingsActivity
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.containsString
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DictionaryBrowserTest : AppTest() {

    @get:Rule
    val intents = IntentsRule()

    @Before
    fun importFixture() {
        TestApp.importDictionary(Fixtures.termDictionary())
    }

    private fun search(query: String) {
        onView(withId(R.id.search_edit_text)).perform(replaceText(query))
    }

    @Test
    fun findsTermsWithReadingFrequencyAndPitch() {
        ActivityScenario.launch(DictionaryBrowserActivity::class.java).use {
            eventually { onView(withId(R.id.dictionary_stats)).check(matches(withText(containsString("${Fixtures.TERMS.size}")))) }

            search("猫")
            eventually { onView(withId(R.id.term_text)).check(matches(withText("猫"))) }
            onView(withId(R.id.reading_text)).check(matches(withText("ねこ")))
            onView(withId(R.id.definition_text)).check(matches(withText(containsString("cat"))))
            eventually(3_000) { onView(withId(R.id.shield_frequency_value)).check(matches(isDisplayed())) }
            onView(withId(R.id.pitch_accent_reading)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun findsTermsByReading() {
        ActivityScenario.launch(DictionaryBrowserActivity::class.java).use {
            search("たべる")
            eventually { onView(withId(R.id.term_text)).check(matches(withText("食べる"))) }
            onView(withId(R.id.part_of_speech_text)).check(matches(withText(containsString("v1"))))
        }
    }

    @Test
    fun saysWhenNothingMatches() {
        ActivityScenario.launch(DictionaryBrowserActivity::class.java).use {
            search("xyzzy")
            eventually { onView(withId(R.id.no_results_text_view)).check(matches(isDisplayed())) }
        }
    }

    @Test
    fun playingAudioWithoutAnAzureKeyOpensSettings() {
        ActivityScenario.launch(DictionaryBrowserActivity::class.java).use {
            search("猫")
            eventually { onView(withId(R.id.play_audio_button)).perform(click()) }
            eventually { intended(hasComponent(SettingsActivity::class.java.name)) }
        }
    }

    @Test
    fun exportingWithoutAnkiDroidSaysItIsNotInstalled() {
        ActivityScenario.launch(DictionaryBrowserActivity::class.java).use {
            search("猫")
            eventually { onView(withId(R.id.term_text)).check(matches(isDisplayed())) }
            // Toasts aren't in the view tree, but they announce themselves to accessibility.
            val message = TestApp.context.getString(R.string.anki_status_unavailable)
            TestApp.uiAutomation.executeAndWaitForEvent(
                { onView(withId(R.id.export_to_anki_button)).perform(click()) },
                { event ->
                    event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED &&
                        event.text.any { it.contains(message) }
                },
                5_000,
            )
            assertTrue(runBlocking { !hooks.database().exportedWordDao().isExported("猫") })
        }
    }

    @Test
    fun clearsAllDictionariesFromTheMenu() {
        ActivityScenario.launch(DictionaryBrowserActivity::class.java).use {
            openActionBarOverflowOrOptionsMenu(TestApp.context)
            onView(withText(R.string.clear_dictionary)).perform(click())
            eventually { onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click()) }
            waitUntil(description = "the dictionaries to be deleted") { runBlocking { hooks.dictionaries().entryCount() == 0 } }
        }
    }
}
