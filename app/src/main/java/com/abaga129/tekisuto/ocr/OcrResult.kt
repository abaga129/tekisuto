package com.abaga129.tekisuto.ocr

/** An axis-aligned rectangle in image pixels. A plain class so layout logic is JVM-testable. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2

    fun offset(dx: Int, dy: Int) = Box(left + dx, top + dy, right + dx, bottom + dy)

    fun contains(x: Int, y: Int) = x in left..right && y in top..bottom

    fun union(other: Box) = Box(
        minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom),
    )

    companion object {
        fun union(boxes: List<Box>): Box? = boxes.reduceOrNull(Box::union)
    }
}

/** One recognized character (or a few, for ligatures) and where it is. */
data class OcrSymbol(val text: String, val bounds: Box)

/**
 * One line of text (for vertical text, one column).
 *
 * @param symbols the line's characters with their boxes, in reading order, when the engine
 *   reports them; [OcrWords] estimates character positions when it doesn't
 */
data class OcrLine(val text: String, val bounds: Box, val symbols: List<OcrSymbol> = emptyList()) {
    fun offset(dx: Int, dy: Int) = OcrLine(text, bounds.offset(dx, dy), symbols.map { it.copy(bounds = it.bounds.offset(dx, dy)) })
}

/**
 * A paragraph-like group of lines, in reading order.
 *
 * @param isVertical true for top-to-bottom columns read right to left (vertical CJK)
 */
data class OcrBlock(val lines: List<OcrLine>, val bounds: Box, val isVertical: Boolean = false) {
    /** Lines joined in reading order. Vertical columns and CJK lines join without spaces. */
    val text: String
        get() = lines.joinToString(if (isVertical) "" else "\n") { it.text }
}

/** Everything recognized in one image, with blocks in reading order. */
data class OcrResult(val blocks: List<OcrBlock>, val imageWidth: Int, val imageHeight: Int) {
    val text: String get() = blocks.joinToString("\n\n") { it.text }
    val isEmpty: Boolean get() = blocks.all { it.text.isBlank() }

    /** Shifts every box, for results computed on a crop of a larger image. */
    fun offset(dx: Int, dy: Int, fullWidth: Int, fullHeight: Int) = OcrResult(
        blocks = blocks.map { block ->
            block.copy(
                bounds = block.bounds.offset(dx, dy),
                lines = block.lines.map { it.offset(dx, dy) },
            )
        },
        imageWidth = fullWidth,
        imageHeight = fullHeight,
    )

    companion object {
        fun empty(width: Int, height: Int) = OcrResult(emptyList(), width, height)
    }
}
