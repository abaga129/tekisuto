package com.abaga129.tekisuto.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.WindowManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.PopupMenuBinding

/** The menu the floating button opens. Tapping outside closes it. */
@SuppressLint("ClickableViewAccessibility")
class FloatingMenu(
    context: Context,
    private val windowManager: WindowManager,
    actions: Actions,
) {
    interface Actions {
        fun translateScreen()
        fun scanAndLookUp()
        fun cameraScan()
        fun hideButton()
    }

    private val binding = PopupMenuBinding.inflate(LayoutInflater.from(ContextThemeWrapper(context, R.style.Theme_Tekisuto)))
    private var showing = false

    val isShowing: Boolean get() = showing

    init {
        fun item(action: () -> Unit) = { _: android.view.View -> hide(); action() }
        binding.btnTranslateScreen.setOnClickListener(item(actions::translateScreen))
        binding.btnOcr.setOnClickListener(item(actions::scanAndLookUp))
        binding.btnCameraOcr.setOnClickListener(item(actions::cameraScan))
        binding.btnExitTekisuto.setOnClickListener(item(actions::hideButton))
        binding.btnClose.setOnClickListener { hide() }
        // Only watches for touches outside the menu, so there's no click to perform.
        binding.root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) hide()
            false
        }
    }

    fun toggle() = if (showing) hide() else show()

    fun show() {
        if (showing) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        windowManager.addView(binding.root, params)
        showing = true
    }

    fun hide() {
        if (!showing) return
        runCatching { windowManager.removeView(binding.root) }
        showing = false
    }
}
