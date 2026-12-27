package com.abaga129.tekisuto.ocr

/**
 * Turns raw engine output into blocks in reading order. Engines report geometry only;
 * this decides whether text is vertical and how blocks and lines should be ordered.
 */
object OcrLayout {
    private val CJK = Regex("[぀-ヿ一-鿿가-힣]")

    /**
     * @param rawBlocks each block's lines, in whatever order the engine produced them
     * @param cjk whether the scanned language uses a CJK script (only CJK is laid out vertically)
     */
    fun arrange(rawBlocks: List<List<OcrLine>>, cjk: Boolean): List<OcrBlock> {
        val blocks = rawBlocks
            .map { lines -> lines.filter { it.text.isNotBlank() } }
            .filter { it.isNotEmpty() }
            .map { lines ->
                val vertical = cjk && isVertical(lines)
                val ordered = if (vertical) {
                    lines.sortedByDescending { it.bounds.centerX }
                } else {
                    lines.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
                }
                OcrBlock(ordered, Box.union(ordered.map { it.bounds })!!, vertical)
            }
        return orderBlocks(blocks)
    }

    /** A block is vertical when its lines are tall, narrow columns containing CJK text. */
    fun isVertical(lines: List<OcrLine>): Boolean {
        val columns = lines.count { it.bounds.height > it.bounds.width * 1.5 && CJK.containsMatchIn(it.text) }
        return columns * 2 > lines.size
    }

    /**
     * Mostly-vertical pages read right to left; otherwise top to bottom, with blocks that
     * share a row read left to right.
     */
    private fun orderBlocks(blocks: List<OcrBlock>): List<OcrBlock> {
        if (blocks.count { it.isVertical } * 2 > blocks.size) {
            return blocks.sortedWith(compareByDescending<OcrBlock> { it.bounds.right }.thenBy { it.bounds.top })
        }
        val rows = mutableListOf<MutableList<OcrBlock>>()
        for (block in blocks.sortedBy { it.bounds.top }) {
            val row = rows.lastOrNull()
            if (row != null && overlapsVertically(row.last().bounds, block.bounds)) row += block else rows += mutableListOf(block)
        }
        return rows.flatMap { row -> row.sortedBy { it.bounds.left } }
    }

    private fun overlapsVertically(a: Box, b: Box): Boolean {
        val overlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        return overlap > minOf(a.height, b.height) / 2
    }
}
