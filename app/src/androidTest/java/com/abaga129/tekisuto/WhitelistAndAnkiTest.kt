package com.abaga129.tekisuto

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.actionOnItem
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.support.waitUntil
import com.abaga129.tekisuto.ui.anki.AnkiDroidConfigActivity
import com.abaga129.tekisuto.ui.anki.AnkiPackageImportActivity
import com.abaga129.tekisuto.ui.dictionary.DictionaryBrowserActivity
import com.abaga129.tekisuto.ui.whitelist.AppWhitelistActivity
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WhitelistAndAnkiTest : AppTest() {

    @get:Rule
    val intents = IntentsRule()

    @Test
    fun whitelistListsInstalledAppsAndSavesTheChoice() {
        val apps = runBlocking { hooks.whitelist().installedApps() }
        assertTrue("expected some launcher apps on the device", apps.isNotEmpty())
        val app = apps.first()

        ActivityScenario.launch(AppWhitelistActivity::class.java).use {
            eventually { onView(withText(app.appName)).check(matches(isDisplayed())) }
            onView(withId(R.id.app_list))
                .perform(actionOnItem<RecyclerView.ViewHolder>(hasDescendant(withText(app.packageName)), click()))
            waitUntil(description = "the app to be whitelisted") { app.packageName in hooks.whitelist().selectedPackages() }

            onView(withId(R.id.app_list))
                .perform(actionOnItem<RecyclerView.ViewHolder>(hasDescendant(withText(app.packageName)), click()))
            waitUntil(description = "the app to be removed") { app.packageName !in hooks.whitelist().selectedPackages() }
        }
    }

    @Test
    fun ankiSettingsExplainThatAnkiDroidIsMissing() {
        ActivityScenario.launch(AnkiDroidConfigActivity::class.java).use {
            eventually { onView(withId(R.id.anki_status_text)).check(matches(withText(R.string.anki_status_unavailable))) }
            onView(withId(R.id.deck_spinner)).check(matches(not(isEnabled())))
            onView(withId(R.id.model_spinner)).check(matches(not(isEnabled())))
        }
    }

    @Test
    fun ankiSettingsOpenThePackageImporter() {
        ActivityScenario.launch(AnkiDroidConfigActivity::class.java).use {
            intending(anyIntent()).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
            onView(withId(R.id.import_anki_package_button)).perform(scrollTo(), click())
            intended(hasComponent(AnkiPackageImportActivity::class.java.name))
        }
    }

    @Test
    fun importsWordsFromAnAnkiPackage() {
        val deck = Fixtures.ankiPackage("猫", "勉強")
        ActivityScenario.launch(AnkiPackageImportActivity::class.java).use {
            intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
                ActivityResult(Activity.RESULT_OK, Intent().setData(Fixtures.uriFor(deck)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)),
            )
            onView(withId(R.id.select_apkg_button)).perform(click())
            eventually(15_000) { onView(withId(R.id.status_text)).check(matches(withText(R.string.file_processed))) }

            onView(withId(R.id.field_spinner)).perform(click())
            onData(allOf(instanceOf(String::class.java), equalTo("Front"))).perform(click())
            onView(withId(R.id.import_button)).perform(click())

            waitUntil(15_000, "the words to be marked as exported") {
                runBlocking { hooks.database().exportedWordDao().isExported("猫") && hooks.database().exportedWordDao().isExported("勉強") }
            }
        }
    }

    @Test
    fun importedAnkiWordsAreMarkedInSearchResults() {
        TestApp.importDictionary(Fixtures.termDictionary())
        val deck = Fixtures.ankiPackage("猫")
        runBlocking { hooks.ankiImporter().importWords(Fixtures.uriFor(deck), fieldIndex = 0) }
        ActivityScenario.launch(DictionaryBrowserActivity::class.java).use {
            onView(withId(R.id.search_edit_text)).perform(replaceText("猫"))
            eventually { onView(withId(R.id.term_text)).check(matches(withText("猫 ✓"))) }
        }
    }
}
