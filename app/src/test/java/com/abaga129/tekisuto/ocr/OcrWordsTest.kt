package com.abaga129.tekisuto.ocr

import com.abaga129.tekisuto.text.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrWordsTest {

    /** Splits on "|" so tests choose the words; lookup forms come from [forms]. */
    private fun segmenter(vararg forms: Pair<String, String>): (String) -> List<Word> = { text ->
        val lookups = forms.toMap()
        text.split('|', ' ').filter { it.isNotEmpty() }.map { Word(it, lookups[it] ?: it) }
    }

    /** One symbol per character, each 10 px wide, starting at [left]. */
    private fun horizontalLine(text: String, left: Int = 0, top: Int = 0): OcrLine {
        val symbols = text.filterNot { it.isWhitespace() }.mapIndexed { i, c ->
            OcrSymbol(c.toString(), Box(left + i * 10, top, left + i * 10 + 10, top + 20))
        }
        return OcrLine(text, Box.union(symbols.map { it.bounds })!!, symbols)
    }

    private fun result(vararg blocks: OcrBlock) = OcrResult(blocks.toList(), 1000, 1000)

    @Test
    fun wordBoxesCoverTheirCharacters() {
        val line = horizontalLine("猫が好き")
        val words = OcrWords.locate(result(OcrBlock(listOf(line), line.bounds)), "") {
            listOf(Word("猫"), Word("が"), Word("好き"))
        }
        assertEquals(listOf("猫", "が", "好き"), words.map { it.text })
        assertEquals(Box(0, 0, 10, 20), words[0].bounds)
        assertEquals(Box(20, 0, 40, 20), words[2].bounds)
    }

    @Test
    fun lookupFormsAreKept() {
        val line = horizontalLine("食べた")
        val words = OcrWords.locate(result(OcrBlock(listOf(line), line.bounds)), "") { listOf(Word("食べた", "食べる")) }
        assertEquals("食べる", words.single().lookup)
    }

    @Test
    fun wordsThatWrapGetABoxOnEachLine() {
        val first = horizontalLine("日本", top = 0)
        val second = horizontalLine("語を", top = 30)
        val block = OcrBlock(listOf(first, second), first.bounds.union(second.bounds))
        val words = OcrWords.locate(result(block), "") { listOf(Word("日本語"), Word("を")) }
        val word = words.first()
        assertEquals("日本語", word.text)
        assertEquals(listOf(Box(0, 0, 20, 20), Box(0, 30, 10, 50)), word.boxes)
        assertTrue(word.contains(5, 40))
    }

    @Test
    fun spacesInLatinTextAreSkipped() {
        val line = horizontalLine("big cat")
        val words = OcrWords.locate(result(OcrBlock(listOf(line), line.bounds)), " ", segmenter())
        assertEquals(listOf("big", "cat"), words.map { it.text })
        // "cat" is the 4th to 6th visible character.
        assertEquals(Box(30, 0, 60, 20), words[1].bounds)
    }

    @Test
    fun punctuationAndNumbersAreNotWords() {
        val line = horizontalLine("猫|。|123")
        val words = OcrWords.locate(result(OcrBlock(listOf(line), line.bounds)), "", segmenter())
        assertEquals(listOf("猫"), words.map { it.text })
    }

    @Test
    fun withoutSymbolsHorizontalLinesAreDividedEvenly() {
        val line = OcrLine("abcd", Box(0, 0, 40, 10))
        val boxes = OcrWords.characterBoxes(line, vertical = false)
        assertEquals(Box(10, 0, 20, 10), boxes[1])
    }

    @Test
    fun withoutSymbolsVerticalColumnsAreDividedTopToBottom() {
        val column = OcrLine("猫が好き", Box(100, 0, 120, 80))
        val boxes = OcrWords.characterBoxes(column, vertical = true)
        assertEquals(Box(100, 0, 120, 20), boxes[0])
        assertEquals(Box(100, 60, 120, 80), boxes[3])
    }

    @Test
    fun symbolsThatDontMatchTheTextFallBackToEstimates() {
        val line = OcrLine("abcd", Box(0, 0, 40, 10), listOf(OcrSymbol("a", Box(0, 0, 5, 5))))
        assertEquals(Box(30, 0, 40, 10), OcrWords.characterBoxes(line, vertical = false)[3])
    }

    @Test
    fun wordsRememberTheirBlock() {
        val a = horizontalLine("猫", top = 0)
        val b = horizontalLine("犬", top = 100)
        val words = OcrWords.locate(
            result(OcrBlock(listOf(a), a.bounds), OcrBlock(listOf(b), b.bounds)),
            "",
            segmenter(),
        )
        assertEquals(listOf(0, 1), words.map { it.blockIndex })
    }
}
