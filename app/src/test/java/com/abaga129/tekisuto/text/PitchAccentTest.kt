package com.abaga129.tekisuto.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PitchAccentTest {
    @Test
    fun `small kana join the previous mora`() {
        assertEquals(listOf("きゃ", "く"), PitchAccent.splitMorae("きゃく"))
        assertEquals(listOf("と", "う", "きょ", "う"), PitchAccent.splitMorae("とうきょう"))
    }

    @Test
    fun `downstep number gives pattern and levels`() {
        val heiban = PitchAccent.parse("さくら", "0")!!
        assertEquals(PitchAccent.Pattern.HEIBAN, heiban.pattern)
        assertEquals(listOf(false, true, true), heiban.levels)

        val atamadaka = PitchAccent.parse("いのち", "1")!!
        assertEquals(PitchAccent.Pattern.ATAMADAKA, atamadaka.pattern)
        assertEquals(listOf(true, false, false), atamadaka.levels)

        val nakadaka = PitchAccent.parse("たまご", "2")!!
        assertEquals(PitchAccent.Pattern.NAKADAKA, nakadaka.pattern)
        assertEquals(listOf(false, true, false), nakadaka.levels)
        assertEquals("たま↓ご", nakadaka.marked())

        assertEquals(PitchAccent.Pattern.ODAKA, PitchAccent.parse("おとこ", "3")!!.pattern)
    }

    @Test
    fun `marked readings and lists are understood`() {
        assertEquals(1, PitchAccent.parse("かれー", "か↓れー")!!.downstep)
        assertEquals(2, PitchAccent.parse("たまご", "2,0")!!.downstep)
        assertNull(PitchAccent.parse("", "0"))
    }
}
