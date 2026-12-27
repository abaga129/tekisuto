package com.abaga129.tekisuto.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefinitionMatchTest {

    @Test
    fun eachWordBecomesAQuotedPrefix() = assertEquals("\"cat*\"", definitionMatch("cat"))

    @Test
    fun severalWordsMustAllMatch() = assertEquals("\"to*\" \"eat*\"", definitionMatch("to eat"))

    /** Quoting each word keeps OR, NEAR and the like from acting as full-text operators. */
    @Test
    fun operatorsBecomePlainWordsAndPunctuationIsDropped() =
        assertEquals("\"cat*\" \"OR*\" \"dog*\"", definitionMatch("\"cat\" OR-dog*"))

    @Test
    fun japaneseWordsAreKept() = assertEquals("\"食べる*\"", definitionMatch("食べる"))

    @Test
    fun singleLettersAndPunctuationAloneDontSearchDefinitions() {
        assertNull(definitionMatch("a"))
        assertNull(definitionMatch("た"))
        assertNull(definitionMatch("!?"))
    }
}
