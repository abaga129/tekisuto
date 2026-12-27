package com.abaga129.tekisuto

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.FloatingService
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.ui.anki.AnkiDroidConfigActivity
import com.abaga129.tekisuto.ui.dictionary.DictionaryBrowserActivity
import com.abaga129.tekisuto.ui.dictionary.DictionaryManagerActivity
import com.abaga129.tekisuto.ui.main.MainActivity
import com.abaga129.tekisuto.ui.profile.ProfileManagerActivity
import com.abaga129.tekisuto.ui.settings.SettingsActivity
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainScreenTest : AppTest() {

    private val context get() = TestApp.context

    @Test
    fun showsActiveProfileAndDictionarySize() {
        TestApp.importDictionary(Fixtures.termDictionary())
        ActivityScenario.launch(MainActivity::class.java).use {
            eventually {
                onView(withId(R.id.current_profile_text))
                    .check(matches(withText(context.getString(R.string.current_profile, "Default"))))
            }
            eventually {
                onView(withId(R.id.dictionary_info_text_view)).perform(scrollTo()).check(
                    matches(allOf(isDisplayed(), withText(context.getString(R.string.dictionary_entries_count, Fixtures.TERMS.size)))),
                )
            }
        }
    }

    @Test
    fun serviceStatusFollowsTheAccessibilityService() {
        FloatingService.disable()
        ActivityScenario.launch(MainActivity::class.java).use {
            eventually { onView(withId(R.id.status_text_view)).check(matches(withText(R.string.service_disabled))) }
            onView(withId(R.id.show_floating_button)).check(matches(not(isEnabled())))

            FloatingService.enable()
            eventually { onView(withId(R.id.status_text_view)).check(matches(withText(R.string.service_enabled))) }
            eventually { onView(withId(R.id.show_floating_button)).check(matches(isEnabled())) }

            onView(withId(R.id.show_floating_button)).perform(scrollTo(), click())
            assertTrue(TestApp.hooks.settings().floatingButtonVisible)
            TestApp.hooks.settings().floatingButtonVisible = false
        }
        FloatingService.disable()
    }

    @Test
    fun buttonsOpenTheirScreens() {
        ActivityScenario.launch(MainActivity::class.java).use {
            Intents.init()
            try {
                // Record the intents without actually opening the screens.
                intending(anyIntent()).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
                val targets = listOf(
                    R.id.manage_dictionaries_button to DictionaryManagerActivity::class.java,
                    R.id.browse_dictionary_button to DictionaryBrowserActivity::class.java,
                    R.id.ocr_settings_button to SettingsActivity::class.java,
                    R.id.configure_anki_button to AnkiDroidConfigActivity::class.java,
                    R.id.manage_profiles_button to ProfileManagerActivity::class.java,
                )
                targets.forEach { (button, screen) ->
                    onView(withId(button)).perform(scrollTo(), click())
                    intended(hasComponent(screen.name))
                }
                onView(withId(R.id.settings_button)).perform(scrollTo(), click())
                intended(hasAction(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } finally {
                Intents.release()
            }
        }
    }
}
