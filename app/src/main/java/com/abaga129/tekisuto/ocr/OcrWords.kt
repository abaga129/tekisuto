package com.abaga129.tekisuto.ocr

import com.abaga129.tekisuto.text.Word

/**
 * A word found on screen.
 *
 * @param text the word as written
 * @param lookup the form to search dictionaries with (食べた → 食べる)
 * @param boxes one box per line or column the word sits on; a word can wrap
 * @param blockIndex the [OcrBlock] the word belongs to, for its sentence
 */
data class OcrWord(val text: String, val lookup: String, val boxes: List<Box>, val blockIndex: Int) {
    val bounds: Box get() = Box.union(boxes)!!

    fun contains(x: Int, y: Int): Boolean = boxes.any { it.contains(x, y) }
}

/** Finds where each word of an [OcrResult] is, so the overlay can make words tappable. */
object OcrWords {

    /**
     * @param separator what joins a block's lines before segmenting: "" for scripts written
     *   without spaces (Japanese, Chinese), so words that wrap stay whole; " " otherwise
     * @param segment splits text into words, in order
     */
    fun locate(result: OcrResult, separator: String, segment: (String) -> List<Word>): List<OcrWord> =
        result.blocks.flatMapIndexed { blockIndex, block -> locate(block, blockIndex, separator, segment) }

    private fun locate(block: OcrBlock, blockIndex: Int, separator: String, segment: (String) -> List<Word>): List<OcrWord> {
        // The block's text, and for each character the line it's on and its box (null for separators).
        val text = StringBuilder()
        val places = mutableListOf<Pair<Int, Box>?>()
        block.lines.forEachIndexed { lineIndex, line ->
            if (lineIndex > 0) {
                text.append(separator)
                repeat(separator.length) { places += null }
            }
            text.append(line.text)
            characterBoxes(line, block.isVertical).forEach { box -> places += box?.let { lineIndex to it } }
        }

        val words = mutableListOf<OcrWord>()
        var cursor = 0
        for (word in segment(text.toString())) {
            val start = text.indexOf(word.surface, cursor)
            if (start < 0) continue
            val end = start + word.surface.length
            cursor = end
            if (word.surface.none { it.isLetter() }) continue
            val boxes = (start until end)
                .mapNotNull { places[it] }
                .groupBy({ it.first }, { it.second })
                .values
                .map { Box.union(it)!! }
            if (boxes.isNotEmpty()) words += OcrWord(word.surface, word.lookup, boxes, blockIndex)
        }
        return words
    }

    /**
     * A box for each character of [line] (null for whitespace). Uses the engine's per-character
     * boxes when they line up with the text; otherwise divides the line evenly, along its
     * length for horizontal text or its height for vertical text.
     */
    fun characterBoxes(line: OcrLine, vertical: Boolean): List<Box?> {
        val text = line.text
        val visible = text.indices.filter { !text[it].isWhitespace() }
        val boxes = arrayOfNulls<Box>(text.length)
        val fromSymbols = line.symbols.flatMap { symbol -> List(symbol.text.length) { symbol.bounds } }

        if (line.symbols.isNotEmpty() && fromSymbols.size == visible.size) {
            visible.forEachIndexed { i, index -> boxes[index] = fromSymbols[i] }
        } else if (text.isNotEmpty()) {
            val b = line.bounds
            val alongHeight = vertical || b.height > b.width * 3 / 2
            val n = text.length
            for (i in text.indices) {
                if (text[i].isWhitespace()) continue
                boxes[i] = if (alongHeight) {
                    Box(b.left, b.top + b.height * i / n, b.right, b.top + b.height * (i + 1) / n)
                } else {
                    Box(b.left + b.width * i / n, b.top, b.left + b.width * (i + 1) / n, b.bottom)
                }
            }
        }
        return boxes.toList()
    }
}
