package com.abaga129.tekisuto

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.actionOnItem
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.Fixtures.DICTIONARY_TITLE
import com.abaga129.tekisuto.support.Fixtures.FREQUENCY_TITLE
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import com.abaga129.tekisuto.support.clickChild
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.support.waitUntil
import com.abaga129.tekisuto.ui.dictionary.DictionaryManagerActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DictionaryManagerTest : AppTest() {

    @get:Rule
    val intents = IntentsRule()

    private fun titles(): List<String> = runBlocking { hooks.dictionaries().getAllDictionaries().map { it.title } }

    /** Answers the system file picker with [file], then taps Import. */
    private fun importThroughPicker(file: File) {
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
            ActivityResult(Activity.RESULT_OK, Intent().setData(Fixtures.uriFor(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)),
        )
        onView(withId(R.id.fab_import_dictionary)).perform(click())
    }

    private fun onItem(title: String, action: androidx.test.espresso.ViewAction) {
        onView(withId(R.id.dictionaries_recycler_view))
            .perform(actionOnItem<RecyclerView.ViewHolder>(hasDescendant(withText(title)), action))
    }

    @Test
    fun importsADictionaryFromTheFilePicker() {
        ActivityScenario.launch(DictionaryManagerActivity::class.java).use {
            onView(withId(R.id.empty_view)).check(matches(isDisplayed()))
            importThroughPicker(Fixtures.termDictionary())

            eventually(30_000) { onView(withText(DICTIONARY_TITLE)).check(matches(isDisplayed())) }
            runBlocking {
                val dictionary = hooks.dictionaries().getAllDictionaries().single()
                assertEquals(Fixtures.TERMS.size, hooks.dictionaries().entryCount(dictionary.id))
                assertEquals(Fixtures.TERMS.size, hooks.frequencies().count(dictionary.id))
                assertEquals("1", checkNotNull(hooks.pitchAccents().find("猫", "ねこ")).pitchAccent)
                assertTrue("new dictionaries join the active profile", hooks.dictionaries().isInProfile(TestApp.activeProfile().id, dictionary.id))
            }
        }
    }

    @Test
    fun rejectsAZipThatIsNotADictionary() {
        ActivityScenario.launch(DictionaryManagerActivity::class.java).use {
            importThroughPicker(Fixtures.notADictionary())
            eventually(15_000) { onView(withId(R.id.fab_import_dictionary)).check(matches(isEnabled())) }
            eventually { onView(withId(R.id.empty_view)).check(matches(isDisplayed())) }
            assertEquals(emptyList<String>(), titles())
        }
    }

    @Test
    fun reordersTogglesAndDeletesDictionaries() {
        TestApp.importDictionary(Fixtures.termDictionary())
        TestApp.importDictionary(Fixtures.frequencyDictionary())
        ActivityScenario.launch(DictionaryManagerActivity::class.java).use {
            eventually { onView(withText(FREQUENCY_TITLE)).check(matches(isDisplayed())) }
            val before = titles()
            assertEquals(setOf(DICTIONARY_TITLE, FREQUENCY_TITLE), before.toSet())

            // Move the top dictionary down one place.
            onItem(before[0], clickChild(R.id.btn_down))
            waitUntil(description = "the order to change") { titles() == before.reversed() }

            // Take the frequency list out of the active profile.
            val frequencyId = runBlocking { hooks.dictionaries().getAllDictionaries().first { it.title == FREQUENCY_TITLE }.id }
            onItem(FREQUENCY_TITLE, clickChild(R.id.profile_checkbox))
            waitUntil(description = "the dictionary to leave the profile") {
                runBlocking { !hooks.dictionaries().isInProfile(TestApp.activeProfile().id, frequencyId) }
            }

            // Delete the term dictionary, confirming the dialog.
            onItem(DICTIONARY_TITLE, clickChild(R.id.btn_delete))
            eventually { onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click()) }
            waitUntil(description = "the dictionary to be deleted") { titles() == listOf(FREQUENCY_TITLE) }
            assertEquals(0, runBlocking { hooks.dictionaries().entryCount() })
        }
    }
}
