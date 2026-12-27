package com.abaga129.tekisuto.service.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.abaga129.tekisuto.ocr.Box
import com.abaga129.tekisuto.translation.ScreenTranslation

/**
 * Draws a frozen screenshot with each recognized block covered by its translation, matched
 * to the background colour underneath, the way Google Lens does. Tapping a block reports it.
 *
 * Each block is also an accessibility node carrying the text it shows, so screen readers
 * (and UI tests) can read and tap the translations.
 */
class TranslationOverlayView(context: Context) : View(context) {

    var onBlockTapped: ((index: Int) -> Unit)? = null

    /** When true the translations are hidden and only outlines show, to compare with the original. */
    var showOriginal: Boolean = false
        set(value) {
            field = value
            invalidate()
            accessibility.invalidateRoot()
        }

    var selectedIndex: Int = -1
        set(value) {
            field = value
            invalidate()
        }

    private var screenshot: Bitmap? = null
    private var translation: ScreenTranslation? = null
    private val styles = mutableMapOf<Int, BlockStyle>()
    private val layouts = mutableMapOf<Int, StaticLayout>()

    private val density = resources.displayMetrics.density
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val pendingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 66, 133, 244) }
    /** Where this view sits on screen; screenshot pixels map 1:1 to screen pixels. */
    private val screenOffset = IntArray(2)

    private val minTextSize = sp(9f)
    private val padding = 2 * density
    private val corner = 4 * density

    private val accessibility = BlockAccessibility().also { ViewCompat.setAccessibilityDelegate(this, it) }

    private val gestures = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                onBlockTapped?.invoke(blockAt(e.x, e.y))
                return true
            }
        },
    )

    fun setScreenshot(bitmap: Bitmap) {
        screenshot = bitmap
        styles.clear()
        layouts.clear()
        invalidate()
        accessibility.invalidateRoot()
    }

    fun setTranslation(value: ScreenTranslation) {
        val previous = translation
        translation = value
        // Only rebuild text layouts for blocks whose translation changed.
        value.blocks.forEachIndexed { i, block ->
            if (previous?.blocks?.getOrNull(i)?.translation != block.translation) layouts.remove(i)
        }
        invalidate()
        accessibility.invalidateRoot()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event)

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        accessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        getLocationOnScreen(screenOffset)
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = screenshot ?: return
        canvas.drawBitmap(bitmap, -screenOffset[0].toFloat(), -screenOffset[1].toFloat(), bitmapPaint)

        val state = translation ?: return
        state.blocks.forEachIndexed { index, block ->
            val rect = toView(block.block.bounds).apply { inset(-padding, -padding) }
            val style = styles.getOrPut(index) { BlockStyle.sample(bitmap, block.block.bounds) }
            val text = block.translation

            when {
                text == null -> canvas.drawRoundRect(rect, corner, corner, pendingPaint)
                showOriginal -> {
                    outlinePaint.color = Color.argb(160, 66, 133, 244)
                    canvas.drawRoundRect(rect, corner, corner, outlinePaint)
                }
                else -> {
                    fillPaint.color = style.background
                    canvas.drawRoundRect(rect, corner, corner, fillPaint)
                    val layout = layouts.getOrPut(index) { fitText(text, rect, style.text, block.block.lines.size) }
                    canvas.save()
                    canvas.clipRect(rect)
                    canvas.translate(rect.left, rect.top + ((rect.height() - layout.height) / 2).coerceAtLeast(0f))
                    layout.draw(canvas)
                    canvas.restore()
                }
            }
            if (index == selectedIndex) {
                outlinePaint.color = Color.rgb(66, 133, 244)
                canvas.drawRoundRect(rect, corner, corner, outlinePaint)
            }
        }
    }

    /**
     * The largest text size, up to about the original line height, at which the wrapped
     * translation fits the block. Falls back to the minimum size (clipped) for long text.
     */
    private fun fitText(text: String, rect: RectF, color: Int, originalLines: Int): StaticLayout {
        textPaint.color = color
        val width = rect.width().toInt().coerceAtLeast(1)
        var low = minTextSize
        var high = (rect.height() / originalLines.coerceAtLeast(1) * 0.8f).coerceIn(minTextSize, sp(28f))
        var best = build(text, width, low)
        repeat(8) {
            val mid = (low + high) / 2
            val layout = build(text, width, mid)
            if (layout.height <= rect.height()) {
                best = layout
                low = mid
            } else {
                high = mid
            }
        }
        return best
    }

    private fun build(text: String, width: Int, size: Float): StaticLayout {
        textPaint.textSize = size
        return StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.95f)
            .build()
    }

    private fun blockAt(x: Float, y: Float): Int =
        translation?.blocks?.indexOfLast { toView(it.block.bounds).apply { inset(-padding, -padding) }.contains(x, y) } ?: -1

    /** Maps screenshot (screen) pixels to this view's coordinates. */
    private fun toView(box: Box): RectF {
        val dx = screenOffset[0].toFloat()
        val dy = screenOffset[1].toFloat()
        return RectF(box.left - dx, box.top - dy, box.right - dx, box.bottom - dy)
    }

    /** Exposes each block as a virtual view whose text is what the block currently shows. */
    private inner class BlockAccessibility : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int = blockAt(x, y).takeIf { it >= 0 } ?: INVALID_ID

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            translation?.blocks?.indices?.let(virtualViewIds::addAll)
        }

        // ExploreByTouchHelper still requires bounds in parent coordinates.
        @Suppress("DEPRECATION")
        override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
            val block = translation?.blocks?.getOrNull(virtualViewId)
            if (block == null) {
                // The framework requires bounds and some text even for a stale id.
                node.text = ""
                node.setBoundsInParent(Rect())
                return
            }
            val translated = block.translation
            node.text = if (showOriginal || translated == null) block.block.text else translated
            node.className = TranslationOverlayView::class.java.name
            node.isClickable = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            val bounds = Rect()
            toView(block.block.bounds).roundOut(bounds)
            node.setBoundsInParent(bounds)
        }

        override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            onBlockTapped?.invoke(virtualViewId)
            return true
        }
    }

    private fun sp(value: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    /** Background and text colours for one block, sampled from the screenshot. */
    private data class BlockStyle(val background: Int, val text: Int) {
        companion object {
            /** Uses the median colour along the block's border, which is usually the page or bubble. */
            fun sample(bitmap: Bitmap, box: Box): BlockStyle {
                val left = box.left.coerceIn(0, bitmap.width - 1)
                val right = (box.right - 1).coerceIn(0, bitmap.width - 1)
                val top = box.top.coerceIn(0, bitmap.height - 1)
                val bottom = (box.bottom - 1).coerceIn(0, bitmap.height - 1)
                val samples = buildList {
                    val steps = 24
                    for (i in 0..steps) {
                        val x = left + (right - left) * i / steps
                        val y = top + (bottom - top) * i / steps
                        add(bitmap.getPixel(x, top))
                        add(bitmap.getPixel(x, bottom))
                        add(bitmap.getPixel(left, y))
                        add(bitmap.getPixel(right, y))
                    }
                }
                fun median(channel: (Int) -> Int) = samples.map(channel).sorted()[samples.size / 2]
                val background = Color.rgb(median(Color::red), median(Color::green), median(Color::blue))
                val text = if (ColorUtils.calculateLuminance(background) > 0.5) Color.rgb(20, 20, 20) else Color.WHITE
                return BlockStyle(background, text)
            }
        }
    }
}
