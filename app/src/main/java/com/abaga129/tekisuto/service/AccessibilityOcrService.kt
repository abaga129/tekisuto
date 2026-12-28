package com.abaga129.tekisuto.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.prefs.AppSettings
import com.abaga129.tekisuto.data.repository.AppWhitelistRepository
import com.abaga129.tekisuto.service.overlay.ScreenOverlayController
import com.abaga129.tekisuto.ui.capture.CameraCaptureActivity
import com.abaga129.tekisuto.ui.capture.ImageCropActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider

/**
 * Hosts the floating button, its menu and the screen overlay. The class name is
 * referenced by users' accessibility settings, so it must not change.
 */
@AndroidEntryPoint
class AccessibilityOcrService : AccessibilityService(), FloatingMenu.Actions {

    @Inject lateinit var settings: AppSettings
    @Inject lateinit var whitelist: AppWhitelistRepository
    @Inject lateinit var serviceState: ServiceState
    @Inject lateinit var overlays: Provider<ScreenOverlayController>
    @Inject lateinit var screenshots: ScreenshotStore

    private val scope = MainScope()
    private lateinit var windowManager: WindowManager
    private lateinit var button: FloatingButton
    private lateinit var menu: FloatingMenu
    private lateinit var capture: ScreenCapture

    /** Package of the app in front, used for the whitelist. */
    private val foregroundPackage = MutableStateFlow("")

    /** True while we capture the screen or show the overlay; the button hides meanwhile. */
    private val busy = MutableStateFlow(false)

    private var overlay: ScreenOverlayController? = null
    private var reading = false
    private var ignoredPackages = emptySet<String>()

    override fun onServiceConnected() {
        windowManager = getSystemService(WindowManager::class.java)
        capture = ScreenCapture(this)
        button = FloatingButton(this, windowManager, settings, onTap = { menu.toggle() }, onDoubleTap = ::readScreen)
        menu = FloatingMenu(this, windowManager, this)
        ignoredPackages = setOf("android", "com.android.systemui") +
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
        serviceState.setConnected(true)

        scope.launch {
            combine(
                settings.observe(AppSettings.Keys.FLOATING_BUTTON_VISIBLE) { floatingButtonVisible },
                whitelist.whitelist,
                foregroundPackage,
                busy,
            ) { visible, whitelist, foreground, busy -> visible && !busy && whitelist.allows(foreground) }
                .distinctUntilChanged()
                .collect { show ->
                    if (show) {
                        button.show()
                    } else {
                        button.hide()
                        menu.hide()
                    }
                }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        if (packageName !in ignoredPackages) foregroundPackage.value = packageName
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (overlay != null && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) closeOverlay()
            return true
        }
        return false
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        serviceState.setConnected(false)
        closeOverlay()
        if (::button.isInitialized) button.hide()
        if (::menu.isInitialized) menu.hide()
        scope.cancel()
        super.onDestroy()
    }

    // Menu actions

    /**
     * Captures the screen and shows it frozen with every word outlined: tap a word to look it
     * up, or switch to "Translate all".
     */
    override fun readScreen() {
        if (reading || overlay != null) return
        reading = true
        scope.launch {
            val bitmap = captureWithoutOverlays()
            reading = false
            if (bitmap == null) {
                busy.value = false
                toast(R.string.overlay_capture_failed)
                return@launch
            }
            overlay = overlays.get().also {
                it.open(this@AccessibilityOcrService, windowManager, bitmap) {
                    overlay = null
                    busy.value = false
                }
            }
        }
    }

    /** Captures the screen and opens the crop screen, then the dictionary lookup. */
    override fun scanAndLookUp() {
        scope.launch {
            val bitmap = captureWithoutOverlays()
            busy.value = false
            if (bitmap == null) {
                toast(R.string.overlay_capture_failed)
                return@launch
            }
            val file = screenshots.save(bitmap)
            startActivity(ImageCropActivity.intent(this@AccessibilityOcrService, file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun cameraScan() {
        startActivity(Intent(this, CameraCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun hideButton() {
        settings.floatingButtonVisible = false
        toast(R.string.floating_button_hidden)
    }

    // Helpers

    /** Hides our windows, waits for them to leave the screen, then takes a screenshot. */
    private suspend fun captureWithoutOverlays(): Bitmap? {
        busy.value = true
        menu.hide()
        button.hide()
        delay(WINDOW_REMOVAL_DELAY_MS)
        return capture.capture()
    }

    private fun closeOverlay() {
        overlay?.close()
        overlay = null
        busy.value = false
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        /** Time for removed overlay windows to disappear before a screenshot. */
        const val WINDOW_REMOVAL_DELAY_MS = 150L
    }
}
