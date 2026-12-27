package com.abaga129.tekisuto.dictionary.yomitan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows are in the shapes Moshi's streaming reader produces (numbers as Double). */
class YomitanRowsTest {

    @Test
    fun `term row in format 3`() {
        val row = listOf("食べる", "たべる", "v1 vt", "v1", 100.0, listOf("to eat", "to consume"), 1234.0, "P")
        val entry = YomitanRows.term(row, dictionaryId = 7)!!
        assertEquals("食べる", entry.term)
        assertEquals("たべる", entry.reading)
        assertEquals("v1, vt", entry.partOfSpeech)
        assertEquals(listOf("v1", "vt", "P"), entry.tags)
        assertTrue("to eat" in entry.definition && "to consume" in entry.definition)
        assertEquals(7, entry.dictionaryId)
    }

    @Test
    fun `term row with list tags and structured content`() {
        val glossary = listOf(mapOf("type" to "structured-content", "content" to mapOf("tag" to "span", "content" to "study")))
        val entry = YomitanRows.term(listOf("勉強", "べんきょう", listOf("n", "vs"), "", 0.0, glossary, 1.0, ""), 1)!!
        assertEquals("n, vs", entry.partOfSpeech)
        assertTrue(entry.isHtmlContent)
        assertTrue("study" in entry.definition)
    }

    @Test
    fun `term row without a term is skipped`() {
        assertNull(YomitanRows.term(listOf("", "よみ", "", "", 0.0, listOf("x"), 0.0, ""), 1))
        assertNull(YomitanRows.term(listOf(null), 1))
    }

    @Test
    fun `frequency as number, string and value objects`() {
        assertEquals(500, YomitanRows.frequency(listOf("水", "freq", 500.0), 1)!!.frequency)
        assertEquals(456, YomitanRows.frequency(listOf("空", "freq", "456"), 1)!!.frequency)

        val withDisplay = YomitanRows.frequency(listOf("山", "freq", mapOf("value" to 789.0, "displayValue" to "789㋕")), 1)!!
        assertEquals(789, withDisplay.frequency)
        assertEquals("789㋕", withDisplay.displayValue)

        val withReading = YomitanRows.frequency(
            listOf("川", "freq", mapOf("reading" to "かわ", "frequency" to mapOf("value" to 1024.0))),
            1,
        )!!
        assertEquals("かわ", withReading.reading)
        assertEquals(1024, withReading.frequency)
    }

    @Test
    fun `non-frequency rows are not frequencies`() {
        assertNull(YomitanRows.frequency(listOf("猫", "pitch", mapOf("reading" to "ねこ")), 1))
        assertNull(YomitanRows.frequency(listOf("猫", "freq", "common"), 1))
    }

    @Test
    fun `pitch accent in the standard format keeps every position`() {
        val row = listOf("今日", "pitch", mapOf("reading" to "きょう", "pitches" to listOf(mapOf("position" to 1.0), mapOf("position" to 0.0))))
        val accent = YomitanRows.pitchAccent(row, 3)!!
        assertEquals("きょう", accent.reading)
        assertEquals("1,0", accent.pitchAccent)
    }

    @Test
    fun `older pitch rows are accepted`() {
        assertEquals("2", YomitanRows.pitchAccent(listOf("卵", "pitch", "たまご", 2.0), 1)!!.pitchAccent)
        assertFalse(YomitanRows.pitchAccent(listOf("卵", "freq", 2.0), 1) != null)
    }
}
