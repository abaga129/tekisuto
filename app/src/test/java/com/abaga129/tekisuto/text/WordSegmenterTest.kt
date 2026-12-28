package com.abaga129.tekisuto.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordSegmenterTest {
    private val segmenter = WordSegmenter()

    @Test
    fun `japanese keeps content words and drops particles`() {
        val surfaces = segmenter.segment("私は猫が好きです。", "ja").map { it.surface }
        assertTrue("私" in surfaces)
        assertTrue("猫" in surfaces)
        assertFalse("は" in surfaces)
        assertFalse("。" in surfaces)
    }

    @Test
    fun `japanese inflections look up the dictionary form`() {
        val words = segmenter.segment("毎日電車で会社に行きます", "ja")
        assertTrue(words.any { it.surface == "会社" })
        assertTrue(words.any { it.surface == "行きます" && it.lookup == "行く" })
    }

    @Test
    fun `japanese endings stay with their verb or adjective`() {
        fun only(text: String) = segmenter.segment(text, "ja").single()
        assertEquals(Word("食べた", "食べる"), only("食べた"))
        assertEquals(Word("食べている", "食べる"), only("食べている"))
        assertEquals(Word("読んで", "読む"), only("読んで"))
        assertEquals(Word("高くない", "高い"), only("高くない"))
    }

    @Test
    fun `endings only join inflectable words`() {
        // です after a noun is a separate (dropped) word, not part of 好き.
        assertEquals(listOf(Word("猫"), Word("好き")), segmenter.segment("猫が好きです", "ja"))
    }

    @Test
    fun `chinese is segmented into words`() {
        val words = segmenter.segment("北京是中国的首都，有着悠久的历史。", "zh").map { it.surface }
        assertTrue(words.any { "北京" in it })
        assertTrue(words.any { "首都" in it })
        assertFalse("的" in words)
    }

    @Test
    fun `latin text splits on separators`() {
        val words = segmenter.segment("Hello, world. (Again)", "en").map { it.surface }
        assertEquals(listOf("Hello", "world", "Again"), words)
    }

    @Test
    fun `language is guessed from characters when not given`() {
        assertEquals("ja", LanguageDetector.detectCjk("This is 日本語です mixed"))
        assertEquals("zh", LanguageDetector.detectCjk("这是中文"))
        assertEquals("ko", LanguageDetector.detectCjk("안녕하세요"))
        assertEquals(null, LanguageDetector.detectCjk("Hello world"))
    }
}
