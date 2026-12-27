package com.abaga129.tekisuto

import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.actionOnItem
import androidx.test.espresso.contrib.RecyclerViewActions.scrollTo
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.support.waitUntil
import com.abaga129.tekisuto.ui.profile.ProfileManagerActivity
import com.abaga129.tekisuto.ui.settings.SettingsActivity
import com.abaga129.tekisuto.ui.whitelist.AppWhitelistActivity
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matcher
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.startsWith
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.view.View

/** The settings screen edits the active profile directly. */
@RunWith(AndroidJUnit4::class)
class SettingsTest : AppTest() {

    @get:Rule
    val intents = IntentsRule()

    private val list: Matcher<View> = withId(androidx.preference.R.id.recycler_view)

    private fun onPreference(title: Int, action: ViewAction) = onPreference(TestApp.context.getString(title), action)

    private fun onPreference(title: String, action: ViewAction) {
        val row = hasDescendant(withText(title))
        onView(list).perform(scrollTo<RecyclerView.ViewHolder>(row))
        onView(list).perform(actionOnItem<RecyclerView.ViewHolder>(row, action))
    }

    private fun profile() = TestApp.activeProfile()

    private fun launch() = ActivityScenario.launch(SettingsActivity::class.java).also {
        eventually { onView(list).check(matches(isDisplayed())) }
    }

    @Test
    fun choosingTheOcrLanguageSavesItToTheProfile() {
        launch().use {
            onPreference(R.string.ocr_language_title, click())
            onView(withText("Japanese")).inRoot(isDialog()).perform(click())
            waitUntil(description = "the language to be saved") { profile().ocrLanguage == "japanese" }
        }
    }

    @Test
    fun choosingTheOcrServiceSavesItToTheProfile() {
        launch().use {
            onPreference(R.string.ocr_service_title, click())
            onView(withText(startsWith("Tesseract"))).inRoot(isDialog()).perform(click())
            waitUntil(description = "the service to be saved") { profile().ocrService == "tesseract" }
        }
    }

    @Test
    fun togglingAutoTranslateSavesItToTheProfile() {
        val before = profile().translateOcrText
        launch().use {
            onPreference(R.string.translate_ocr_title, click())
            waitUntil(description = "the switch to be saved") { profile().translateOcrText == !before }
        }
    }

    @Test
    fun theAzureKeyIsSavedAndShownMasked() {
        launch().use {
            onPreference(R.string.azure_speech_key_title, click())
            onView(withId(android.R.id.edit)).inRoot(isDialog()).perform(replaceText("secret-key-1234"))
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
            waitUntil(description = "the key to be saved") { profile().azureSpeechKey == "secret-key-1234" }
            eventually { onView(list).check(matches(hasDescendant(withText("••••1234")))) }
        }
    }

    @Test
    fun linksOpenProfilesAndTheWhitelist() {
        // The app list is only editable while the whitelist is switched on.
        hooks.settings().whitelistEnabled = true
        launch().use {
            intending(anyIntent()).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
            onPreference("Manage Profiles", click())
            intended(hasComponent(ProfileManagerActivity::class.java.name))
            onPreference("Manage App Whitelist", click())
            intended(hasComponent(AppWhitelistActivity::class.java.name))
        }
    }

    @Test
    fun switchingProfilesReloadsTheScreen() {
        launch().use {
            val other = runBlocking { hooks.profiles().create("Reading") }
            runBlocking { hooks.profiles().setActive(other) }
            eventually {
                onView(list).check(matches(hasDescendant(allOf(withText(TestApp.context.getString(R.string.current_profile, "Reading")), isDisplayed()))))
            }
        }
    }
}
