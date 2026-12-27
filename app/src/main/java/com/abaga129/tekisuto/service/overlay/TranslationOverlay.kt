package com.abaga129.tekisuto.service.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.view.isVisible
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.OverlayTranslationBinding
import com.abaga129.tekisuto.translation.ScreenTranslation
import java.util.Locale

/**
 * The full-screen window that shows a translated screenshot. It covers the whole display
 * (including the system bars) so screenshot pixels line up with screen pixels.
 *
 * Back, the close button, or [dismiss] removes it.
 */
class TranslationOverlay(
    context: Context,
    private val windowManager: WindowManager,
    private val onClose: () -> Unit,
    private val onLookUp: (text: String) -> Unit,
) {
    private val themed = ContextThemeWrapper(context, R.style.Theme_Tekisuto)
    private val root = BackHandlingLayout(themed) { onClose() }
    private val binding = OverlayTranslationBinding.inflate(LayoutInflater.from(themed), root, true)
    private val canvas = TranslationOverlayView(themed)
    private var translation: ScreenTranslation? = null
    private var attached = false

    init {
        binding.overlayCanvas.addView(canvas)
        binding.overlayClose.setOnClickListener { onClose() }
        binding.overlayToggleOriginal.setOnClickListener {
            canvas.showOriginal = !canvas.showOriginal
            binding.overlayToggleOriginal.setText(
                if (canvas.showOriginal) R.string.overlay_show_translation else R.string.overlay_show_original,
            )
        }
        canvas.onBlockTapped = ::select
    }

    fun show(screenshot: Bitmap) {
        canvas.setScreenshot(screenshot)
        setStatus(themed.getString(R.string.overlay_recognizing))
        binding.overlayLanguages.text = ""
        if (!attached) {
            windowManager.addView(root, layoutParams())
            attached = true
            root.requestFocus()
        }
    }

    fun update(state: ScreenTranslation) {
        translation = state
        canvas.setTranslation(state)
        binding.overlayLanguages.text = themed.getString(
            R.string.overlay_languages,
            displayName(state.sourceLanguage.code),
            displayName(state.targetLanguage),
        )
        setStatus(
            when {
                state.blocks.isEmpty() -> themed.getString(R.string.overlay_no_text)
                !state.isComplete -> themed.getString(R.string.overlay_translating)
                else -> themed.getString(R.string.overlay_tap_hint)
            },
        )
        if (canvas.selectedIndex >= 0) select(canvas.selectedIndex)
    }

    fun setStatus(message: String?) {
        binding.overlayStatus.text = message
        binding.overlayStatus.isVisible = message != null && !binding.overlayDetail.isVisible
    }

    fun dismiss() {
        if (attached) {
            runCatching { windowManager.removeView(root) }
            attached = false
        }
    }

    private fun select(index: Int) {
        val block = translation?.blocks?.getOrNull(index)
        canvas.selectedIndex = if (block != null) index else -1
        binding.overlayDetail.isVisible = block != null
        binding.overlayStatus.isVisible = block == null && binding.overlayStatus.text.isNotEmpty()
        if (block == null) return

        val original = block.block.text
        binding.overlayDetailOriginal.text = original
        binding.overlayDetailTranslation.text = block.translation ?: themed.getString(R.string.overlay_translating)
        binding.overlayCopy.setOnClickListener {
            val clip = listOfNotNull(original, block.translation).joinToString("\n\n")
            themed.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Tekisuto", clip))
            Toast.makeText(themed, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
        }
        binding.overlayLookUp.setOnClickListener { onLookUp(original) }
    }

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // Focusable (no FLAG_NOT_FOCUSABLE) so the Back key reaches us.
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.OPAQUE,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }

    private fun displayName(code: String): String =
        Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault()).ifBlank { code }

    /** Root view that closes the overlay on Back. */
    private class BackHandlingLayout(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
        init {
            isFocusableInTouchMode = true
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) onBack()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }
}
