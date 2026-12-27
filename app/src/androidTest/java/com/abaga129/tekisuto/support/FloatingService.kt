package com.abaga129.tekisuto.support

import com.abaga129.tekisuto.service.AccessibilityOcrService

/** Turns the app's accessibility service (the floating button) on and off. */
object FloatingService {

    private val component: String
        get() = "${TestApp.packageName}/${AccessibilityOcrService::class.java.name}"

    val isConnected: Boolean get() = TestApp.hooks.serviceState().isConnected.value

    fun enable() {
        if (isConnected) return
        TestApp.shell("settings put secure enabled_accessibility_services $component")
        TestApp.shell("settings put secure accessibility_enabled 1")
        waitUntil(20_000, "the accessibility service to connect") { isConnected }
    }

    fun disable() {
        TestApp.shell("settings delete secure enabled_accessibility_services")
        waitUntil(20_000, "the accessibility service to stop") { !isConnected }
    }
}
