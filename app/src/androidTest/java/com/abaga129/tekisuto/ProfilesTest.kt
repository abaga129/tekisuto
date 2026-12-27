package com.abaga129.tekisuto

import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.actionOnItem
import androidx.test.espresso.matcher.RootMatchers.isPlatformPopup
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.Visibility
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import com.abaga129.tekisuto.support.clickChild
import com.abaga129.tekisuto.support.eventually
import com.abaga129.tekisuto.support.waitUntil
import com.abaga129.tekisuto.ui.profile.ProfileManagerActivity
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfilesTest : AppTest() {

    private fun names() = runBlocking { hooks.profiles().getAll().map { it.name }.toSet() }

    private fun activeName() = TestApp.activeProfile().name

    private fun onProfile(name: String, action: androidx.test.espresso.ViewAction) {
        onView(withId(R.id.profile_recycler_view))
            .perform(actionOnItem<RecyclerView.ViewHolder>(hasDescendant(withText(name)), action))
    }

    private fun addProfile(name: String, switchTo: Boolean) {
        onView(withId(R.id.add_profile_button)).perform(click())
        onView(withId(R.id.profile_name_input)).perform(replaceText(name))
        if (switchTo) onView(withId(R.id.default_profile_checkbox)).perform(click())
        onView(withId(R.id.save_button)).perform(click())
    }

    @Test
    fun createsAndSwitchesToANewProfile() {
        TestApp.importDictionary(Fixtures.termDictionary())
        ActivityScenario.launch(ProfileManagerActivity::class.java).use {
            eventually { onView(withText("Default")).check(matches(isDisplayed())) }

            addProfile("Manga", switchTo = true)
            waitUntil(description = "Manga to become active") { activeName() == "Manga" }
            eventually { onView(withId(R.id.profile_recycler_view)).check(matches(hasDescendant(activeRow("Manga")))) }
            // A new profile starts with the same dictionaries as the one it was created from.
            val manga = TestApp.activeProfile()
            assertEquals(1, runBlocking { hooks.dictionaries().dictionariesForProfile(manga.id).size })

            addProfile("Novels", switchTo = false)
            waitUntil(description = "Novels to be created") { "Novels" in names() }
            assertEquals("creating without switching keeps the active profile", "Manga", activeName())
        }
    }

    @Test
    fun tappingAProfileMakesItActive() {
        runBlocking { hooks.profiles().create("Games") }
        ActivityScenario.launch(ProfileManagerActivity::class.java).use {
            eventually { onProfile("Games", click()) }
            waitUntil(description = "Games to become active") { activeName() == "Games" }
            onProfile("Default", click())
            waitUntil(description = "Default to become active again") { activeName() == "Default" }
        }
    }

    @Test
    fun renamesAndDeletesProfiles() {
        runBlocking { hooks.profiles().create("Games") }
        ActivityScenario.launch(ProfileManagerActivity::class.java).use {
            eventually { onProfile("Games", clickChild(R.id.profile_options_button)) }
            onView(withText(R.string.edit_profile)).inRoot(isPlatformPopup()).perform(click())
            onView(withId(R.id.profile_name_input)).perform(replaceText("Visual Novels"))
            onView(withId(R.id.save_button)).perform(click())
            waitUntil(description = "the rename") { names() == setOf("Default", "Visual Novels") }

            eventually { onProfile("Visual Novels", clickChild(R.id.profile_options_button)) }
            onView(withText(R.string.delete_profile)).inRoot(isPlatformPopup()).perform(click())
            eventually { onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click()) }
            waitUntil(description = "the delete") { names() == setOf("Default") }
            assertTrue(activeName() == "Default")
        }
    }

    @Test
    fun deletingTheActiveProfileFallsBackToAnother() {
        val games = runBlocking { hooks.profiles().create("Games").also { hooks.profiles().setActive(it) } }
        ActivityScenario.launch(ProfileManagerActivity::class.java).use {
            eventually { onProfile("Games", clickChild(R.id.profile_options_button)) }
            onView(withText(R.string.delete_profile)).inRoot(isPlatformPopup()).perform(click())
            eventually { onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click()) }
            waitUntil(description = "the delete") { runBlocking { hooks.profiles().get(games) == null } }
            waitUntil(description = "Default to become active") { activeName() == "Default" }
        }
    }

    /** A list row showing [name] with its "Active" chip visible. */
    private fun activeRow(name: String) = allOf(
        hasDescendant(withText(name)),
        hasDescendant(allOf(withId(R.id.profile_default_chip), withEffectiveVisibility(Visibility.VISIBLE))),
    )
}
