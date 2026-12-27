package com.abaga129.tekisuto

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.DrawerMatchers
import androidx.test.espresso.contrib.NavigationViewActions
import com.google.android.material.navigation.NavigationView
import com.abaga129.tekisuto.support.waitUntil
import org.junit.Assert.assertFalse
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

    /** Opens the drawer and reports whether its "Show Floating Button" item is enabled. */
    private fun showButtonItemEnabled(scenario: ActivityScenario<MainActivity>): Boolean {
        var enabled = false
        scenario.onActivity {
            enabled = it.findViewById<NavigationView>(R.id.nav_view).menu.findItem(R.id.nav_show_floating_button).isEnabled
        }
        return enabled
    }

    @Test
    fun serviceStatusFollowsTheAccessibilityService() {
        FloatingService.disable()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            eventually { onView(withId(R.id.status_text_view)).check(matches(withText(R.string.service_disabled))) }
            assertFalse(showButtonItemEnabled(scenario))

            FloatingService.enable()
            eventually { onView(withId(R.id.status_text_view)).check(matches(withText(R.string.service_enabled))) }
            waitUntil(description = "the menu item to be enabled") { showButtonItemEnabled(scenario) }

            onView(withId(R.id.drawer_layout)).perform(DrawerActions.open())
            onView(withId(R.id.nav_view)).perform(NavigationViewActions.navigateTo(R.id.nav_show_floating_button))
            waitUntil(description = "the button to be turned on") { TestApp.hooks.settings().floatingButtonVisible }
            TestApp.hooks.settings().floatingButtonVisible = false
        }
        FloatingService.disable()
    }

    private val destinations = listOf(
        Triple(R.id.nav_manage_dictionaries, R.string.manage_dictionaries, DictionaryManagerActivity::class.java),
        Triple(R.id.nav_browse_dictionary, R.string.browse_dictionary, DictionaryBrowserActivity::class.java),
        Triple(R.id.nav_ocr_settings, R.string.ocr_settings, SettingsActivity::class.java),
        Triple(R.id.nav_configure_anki, R.string.configure_anki, AnkiDroidConfigActivity::class.java),
        Triple(R.id.nav_manage_profiles, R.string.manage_profiles, ProfileManagerActivity::class.java),
    )

    /** Records intents without opening the screens, for the duration of [block]. */
    private fun recordingIntents(block: () -> Unit) {
        Intents.init()
        try {
            intending(anyIntent()).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
            block()
        } finally {
            Intents.release()
        }
    }

    @Test
    fun drawerOpensEveryScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            recordingIntents {
                destinations.forEach { (item, _, screen) ->
                    onView(withId(R.id.drawer_layout)).perform(DrawerActions.open())
                    onView(withId(R.id.nav_view)).perform(NavigationViewActions.navigateTo(item))
                    intended(hasComponent(screen.name))
                }
                onView(withId(R.id.drawer_layout)).perform(DrawerActions.open())
                onView(withId(R.id.nav_view)).perform(NavigationViewActions.navigateTo(R.id.nav_accessibility_settings))
                intended(hasAction(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
    }

    @Test
    fun overflowMenuOpensEveryScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            recordingIntents {
                destinations.forEach { (_, title, screen) ->
                    openActionBarOverflowOrOptionsMenu(TestApp.context)
                    onView(withText(title)).perform(click())
                    intended(hasComponent(screen.name))
                }
            }
        }
    }

    @Test
    fun backClosesTheDrawerFirst() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.drawer_layout)).perform(DrawerActions.open())
            pressBack()
            onView(withId(R.id.drawer_layout)).check(matches(DrawerMatchers.isClosed()))
            assertTrue(scenario.state.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        }
    }
}
