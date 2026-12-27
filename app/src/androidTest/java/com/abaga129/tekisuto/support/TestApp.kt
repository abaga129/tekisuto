package com.abaga129.tekisuto.support

import android.app.Activity
import android.app.UiAutomation
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.prefs.AppSettings
import com.abaga129.tekisuto.debug.TestHooks
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import java.io.File

/** Access to the app under test and helpers shared by every test. */
object TestApp {

    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext
    val packageName: String get() = context.packageName

    /** The app's own singletons (debug builds only). */
    val hooks: TestHooks by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, TestHooks::class.java)
    }

    /**
     * UiAutomation that leaves other accessibility services running. Without the flag,
     * connecting UiAutomation would switch off the app's own floating-button service.
     */
    val uiAutomation: UiAutomation
        get() = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    fun device(): UiDevice {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        return UiDevice.getInstance(instrumentation)
    }

    /** Runs a shell command as the shell user (which may change secure settings). */
    fun shell(command: String): String {
        val output = uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
    }

    /**
     * Wipes the database and app settings so each test starts like a fresh install with a
     * single "Default" profile. The floating button starts hidden so it can't cover views
     * Espresso clicks; tests of the button turn it on.
     */
    fun reset() = runBlocking {
        hooks.database().clearAllTables()
        with(hooks.settings()) {
            currentProfileId = AppSettings.NO_PROFILE
            floatingButtonVisible = false
            whitelistEnabled = false
            whitelistJson = "[]"
            floatingButtonX = 60
            floatingButtonY = 400
        }
        hooks.profiles().requireActive()
        File(context.cacheDir, "screenshots").deleteRecursively()
    }

    fun activeProfile(): ProfileEntity = runBlocking { hooks.profiles().requireActive() }

    fun updateProfile(change: (ProfileEntity) -> ProfileEntity) = runBlocking { hooks.profiles().updateActive(change) }

    /** Imports a dictionary fixture into the active profile, as the import screen would. */
    fun importDictionary(file: File) = runBlocking {
        hooks.importer().import(Fixtures.uriFor(file), hooks.profiles().requireActive().id)
    }

    /** The activity currently in the RESUMED state, if any. */
    fun resumedActivity(): Activity? {
        var activity: Activity? = null
        instrumentation.runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
        }
        return activity
    }

    /** Waits for an activity of [type] to be resumed and returns it. */
    fun <T : Activity> awaitActivity(type: Class<T>, timeoutMs: Long = 15_000): T {
        var found: T? = null
        waitUntil(timeoutMs, "${type.simpleName} to open") {
            found = resumedActivity()?.takeIf(type::isInstance)?.let(type::cast)
            found != null
        }
        return found!!
    }

    /** Finishes every open activity of the app, so the next test starts clean. */
    fun finishAllActivities() {
        instrumentation.runOnMainSync {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            listOf(Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.CREATED, Stage.STARTED)
                .flatMap { monitor.getActivitiesInStage(it) }
                .forEach { it.finish() }
        }
        instrumentation.waitForIdleSync()
    }
}
