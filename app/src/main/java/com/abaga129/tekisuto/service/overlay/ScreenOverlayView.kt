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
import com.abaga129.tekisuto.ocr.OcrWord
import com.abaga129.tekisuto.translation.ScreenTranslation

/**
 * Draws a frozen screenshot and what was read on it, in one of two modes:
 * - [Mode.WORDS]: each word gets a light outline and can be tapped; the tapped word is
 *   highlighted. The original text stays exactly as it looked.
 * - [Mode.TRANSLATION]: each block is covered by its translation, on the colour sampled from
 *   underneath, the way Google Lens does.
 *
 * Words and blocks are also accessibility nodes carrying their text, so screen readers (and UI
 * tests) can read and tap them.
 */
class ScreenOverlayView(context: Context) : View(context) {

    enum class Mode { WORDS, TRANSLATION }

    var onWordTapped: ((index: Int) -> Unit)? = null
    var onBlockTapped: ((index: Int) -> Unit)? = null

    var mode: Mode = Mode.WORDS
        set(value) {
            field = value
            changed()
        }

    var selectedWord: Int = -1
        set(value) {
            field = value
            invalidate()
        }

    var selectedBlock: Int = -1
        set(value) {
            field = value
            invalidate()
        }

    private var screenshot: Bitmap? = null
    private var words: List<OcrWord> = emptyList()
    private var translation: ScreenTranslation? = null
    private val styles = mutableMapOf<Int, BlockStyle>()
    private val layouts = mutableMapOf<Int, StaticLayout>()

    private val density = resources.displayMetrics.density
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wordOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Color.argb(150, 66, 133, 244)
    }
    private val selectedOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = Color.rgb(66, 133, 244)
    }
    private val selectedFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 66, 133, 244) }
    private val pendingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 66, 133, 244) }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    /** Where this view sits on screen; screenshot pixels map 1:1 to screen pixels. */
    private val screenOffset = IntArray(2)

    private val minTextSize = sp(9f)
    private val padding = 2 * density
    private val corner = 4 * density

    private val accessibility = Nodes().also { ViewCompat.setAccessibilityDelegate(this, it) }

    private val gestures = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                tap(itemAt(e.x, e.y))
                return true
            }
        },
    )

    fun setScreenshot(bitmap: Bitmap) {
        screenshot = bitmap
        styles.clear()
        layouts.clear()
        changed()
    }

    fun setWords(value: List<OcrWord>) {
        words = value
        changed()
    }

    fun setTranslation(value: ScreenTranslation) {
        val previous = translation
        translation = value
        // Only rebuild text layouts for blocks whose translation changed.
        value.blocks.forEachIndexed { i, block ->
            if (previous?.blocks?.getOrNull(i)?.translation != block.translation) layouts.remove(i)
        }
        changed()
    }

    /** Where a word is in this view's coordinates, for placing the card. */
    fun wordBounds(index: Int): RectF? = words.getOrNull(index)?.let { toView(it.bounds) }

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
        when (mode) {
            Mode.WORDS -> drawWords(canvas)
            Mode.TRANSLATION -> drawTranslation(canvas, bitmap)
        }
    }

    private fun drawWords(canvas: Canvas) {
        words.forEachIndexed { index, word ->
            val selected = index == selectedWord
            word.boxes.forEach { box ->
                val rect = toView(box).apply { inset(-padding, -padding) }
                if (selected) canvas.drawRoundRect(rect, corner, corner, selectedFill)
                canvas.drawRoundRect(rect, corner, corner, if (selected) selectedOutline else wordOutline)
            }
        }
    }

    private fun drawTranslation(canvas: Canvas, bitmap: Bitmap) {
        val state = translation ?: return
        state.blocks.forEachIndexed { index, block ->
            val rect = toView(block.block.bounds).apply { inset(-padding, -padding) }
            val text = block.translation
            if (text == null) {
                canvas.drawRoundRect(rect, corner, corner, pendingPaint)
            } else {
                val style = styles.getOrPut(index) { BlockStyle.sample(bitmap, block.block.bounds) }
                fillPaint.color = style.background
                canvas.drawRoundRect(rect, corner, corner, fillPaint)
                val layout = layouts.getOrPut(index) { fitText(text, rect, style.text, block.block.lines.size) }
                canvas.save()
                canvas.clipRect(rect)
                canvas.translate(rect.left, rect.top + ((rect.height() - layout.height) / 2).coerceAtLeast(0f))
                layout.draw(canvas)
                canvas.restore()
            }
            if (index == selectedBlock) canvas.drawRoundRect(rect, corner, corner, selectedOutline)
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

    // Items are words in WORDS mode and blocks in TRANSLATION mode.

    private val itemCount: Int
        get() = if (mode == Mode.WORDS) words.size else translation?.blocks?.size ?: 0

    private fun itemBoxes(index: Int): List<Box> = when (mode) {
        Mode.WORDS -> words.getOrNull(index)?.boxes.orEmpty()
        Mode.TRANSLATION -> listOfNotNull(translation?.blocks?.getOrNull(index)?.block?.bounds)
    }

    private fun itemText(index: Int): String = when (mode) {
        Mode.WORDS -> words.getOrNull(index)?.text.orEmpty()
        Mode.TRANSLATION -> translation?.blocks?.getOrNull(index)?.let { it.translation ?: it.block.text }.orEmpty()
    }

    private fun itemAt(x: Float, y: Float): Int = (itemCount - 1 downTo 0).firstOrNull { index ->
        itemBoxes(index).any { toView(it).apply { inset(-padding, -padding) }.contains(x, y) }
    } ?: -1

    private fun tap(index: Int) = when (mode) {
        Mode.WORDS -> onWordTapped?.invoke(index)
        Mode.TRANSLATION -> onBlockTapped?.invoke(index)
    }

    private fun changed() {
        invalidate()
        accessibility.invalidateRoot()
    }

    /** Maps screenshot (screen) pixels to this view's coordinates. */
    private fun toView(box: Box): RectF {
        val dx = screenOffset[0].toFloat()
        val dy = screenOffset[1].toFloat()
        return RectF(box.left - dx, box.top - dy, box.right - dx, box.bottom - dy)
    }

    private fun sp(value: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    /** Exposes each word (or block) as a virtual view whose text is what it shows. */
    private inner class Nodes : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int = itemAt(x, y).takeIf { it >= 0 } ?: INVALID_ID

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            virtualViewIds.addAll(0 until itemCount)
        }

        // ExploreByTouchHelper still requires bounds in parent coordinates.
        @Suppress("DEPRECATION")
        override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
            val boxes = itemBoxes(virtualViewId)
            node.text = itemText(virtualViewId)
            val bounds = Rect()
            Box.union(boxes)?.let { toView(it).roundOut(bounds) }
            node.setBoundsInParent(bounds)
            if (boxes.isEmpty()) return
            node.className = ScreenOverlayView::class.java.name
            node.isClickable = true
            node.isSelected = virtualViewId == (if (mode == Mode.WORDS) selectedWord else selectedBlock)
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        }

        override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            tap(virtualViewId)
            return true
        }
    }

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
