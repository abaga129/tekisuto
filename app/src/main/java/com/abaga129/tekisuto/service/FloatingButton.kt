package com.abaga129.tekisuto.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.prefs.AppSettings
import kotlin.math.abs

/**
 * The draggable floating button. Tap opens the menu; double tap translates the screen.
 * Its position is remembered across sessions.
 */
class FloatingButton(
    private val context: Context,
    private val windowManager: WindowManager,
    private val settings: AppSettings,
    private val onTap: () -> Unit,
    private val onDoubleTap: () -> Unit,
) {
    private var view: View? = null
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    val isShowing: Boolean get() = view != null

    fun show() {
        if (view != null) return
        val button = LayoutInflater.from(context).inflate(R.layout.minimized_indicator, null)
        button.setOnTouchListener(TouchHandler())
        params.x = settings.floatingButtonX
        params.y = settings.floatingButtonY
        clampToScreen()
        windowManager.addView(button, params)
        view = button
    }

    fun hide() {
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
    }

    private fun clampToScreen() {
        val metrics = windowManager.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        val size = (48 * context.resources.displayMetrics.density).toInt()
        params.x = params.x.coerceIn(0, metrics.bounds.width() - size)
        params.y = params.y.coerceIn(insets.top, metrics.bounds.height() - insets.bottom - size)
    }

    /** Separates drags from taps, and single taps from double taps. */
    private inner class TouchHandler : View.OnTouchListener {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var dragging = false
        private var lastTapTime = 0L
        private val singleTap = Runnable { onTap() }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        v.removeCallbacks(singleTap)
                    }
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        clampToScreen()
                        windowManager.updateViewLayout(v, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        settings.floatingButtonX = params.x
                        settings.floatingButtonY = params.y
                    } else {
                        handleTap(v)
                    }
                }
                MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return true
        }

        private fun handleTap(v: View) {
            val now = SystemClock.uptimeMillis()
            if (now - lastTapTime < doubleTapTimeout) {
                lastTapTime = 0
                v.removeCallbacks(singleTap)
                onDoubleTap()
            } else {
                lastTapTime = now
                v.postDelayed(singleTap, doubleTapTimeout)
            }
        }
    }
}
