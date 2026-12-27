package com.abaga129.tekisuto.support

import android.content.ComponentName
import com.abaga129.tekisuto.service.AccessibilityOcrService

/**
 * Turns the app's accessibility service (the floating button) on and off.
 *
 * Only this app's entry in the device's list of enabled services is added or removed, so
 * other services the device's owner relies on (password managers, screen readers) keep
 * running. Once the app's service is gone again, the master accessibility switch goes back
 * to what it was before the tests touched it.
 */
object FloatingService {

    private const val SERVICES = "enabled_accessibility_services"
    private const val MASTER_SWITCH = "accessibility_enabled"

    private val component: ComponentName
        get() = ComponentName(TestApp.packageName, AccessibilityOcrService::class.java.name)

    /** The master switch as found before the first change; null until then. */
    private var originalMasterSwitch: String? = null

    val isConnected: Boolean get() = TestApp.hooks.serviceState().isConnected.value

    fun enable() {
        if (isConnected) return
        rememberMasterSwitch()
        writeServices(otherServices() + component.flattenToString())
        TestApp.shell("settings put secure $MASTER_SWITCH 1")
        waitUntil(20_000, "the accessibility service to connect") { isConnected }
    }

    fun disable() {
        val others = otherServices()
        writeServices(others)
        if (others.isEmpty()) originalMasterSwitch?.let { TestApp.shell("settings put secure $MASTER_SWITCH $it") }
        waitUntil(20_000, "the accessibility service to stop") { !isConnected }
    }

    private fun rememberMasterSwitch() {
        if (originalMasterSwitch == null) {
            originalMasterSwitch = read(MASTER_SWITCH)?.takeIf { it == "0" || it == "1" } ?: "0"
        }
    }

    /** Enabled services other than this app's, as stored (`package/class` entries). */
    private fun otherServices(): List<String> =
        read(SERVICES).orEmpty().split(':').filter { it.isNotBlank() && !isOurs(it) }

    private fun isOurs(entry: String): Boolean = ComponentName.unflattenFromString(entry) == component

    private fun writeServices(entries: List<String>) {
        if (entries.isEmpty()) {
            TestApp.shell("settings delete secure $SERVICES")
        } else {
            TestApp.shell("settings put secure $SERVICES ${entries.joinToString(":")}")
        }
    }

    private fun read(name: String): String? =
        TestApp.shell("settings get secure $name").trim().takeUnless { it.isEmpty() || it == "null" }
}
