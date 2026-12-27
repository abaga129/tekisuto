package com.abaga129.tekisuto.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrLayoutTest {
    private fun line(text: String, left: Int, top: Int, right: Int, bottom: Int) =
        OcrLine(text, Box(left, top, right, bottom))

    @Test
    fun `horizontal lines read top to bottom`() {
        val blocks = OcrLayout.arrange(
            listOf(listOf(line("second", 0, 50, 200, 80), line("first", 0, 0, 200, 30))),
            cjk = false,
        )
        assertEquals("first\nsecond", blocks.single().text)
        assertFalse(blocks.single().isVertical)
    }

    @Test
    fun `vertical japanese columns read right to left without separators`() {
        val blocks = OcrLayout.arrange(
            listOf(listOf(line("日本語", 0, 0, 30, 120), line("縦書き", 40, 0, 70, 120))),
            cjk = true,
        )
        val block = blocks.single()
        assertTrue(block.isVertical)
        assertEquals("縦書き日本語", block.text)
    }

    @Test
    fun `vertical pages order blocks from the right`() {
        val left = listOf(line("左です", 0, 0, 30, 120))
        val right = listOf(line("右です", 200, 0, 230, 120))
        val blocks = OcrLayout.arrange(listOf(left, right), cjk = true)
        assertEquals(listOf("右です", "左です"), blocks.map { it.text })
    }

    @Test
    fun `blocks on one row read left to right`() {
        val blocks = OcrLayout.arrange(
            listOf(
                listOf(line("right", 300, 10, 400, 40)),
                listOf(line("left", 0, 0, 100, 40)),
                listOf(line("below", 0, 100, 100, 130)),
            ),
            cjk = false,
        )
        assertEquals(listOf("left", "right", "below"), blocks.map { it.text })
    }

    @Test
    fun `blank lines and empty blocks are dropped`() {
        val blocks = OcrLayout.arrange(listOf(listOf(line("  ", 0, 0, 10, 10)), emptyList()), cjk = false)
        assertTrue(blocks.isEmpty())
    }

    @Test
    fun `latin correction fixes digit letter confusion`() {
        assertEquals("code Open Is", OcrTextCorrection.correctLatin("c0de 0pen 1s"))
    }
}
