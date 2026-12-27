package com.abaga129.tekisuto.text

import com.atilika.kuromoji.ipadic.Tokenizer
import com.huaban.analysis.jieba.JiebaSegmenter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A word in scanned text.
 *
 * @param surface the text as it appears
 * @param lookup the form to search dictionaries with (the dictionary form for Japanese
 *   inflections, such as 食べました → 食べる)
 */
data class Word(val surface: String, val lookup: String = surface)

/** Splits text into words: Kuromoji for Japanese, Jieba for Chinese, separators otherwise. */
@Singleton
class WordSegmenter @Inject constructor() {

    private val kuromoji by lazy { Tokenizer() }
    private val jieba by lazy { JiebaSegmenter() }

    /** @param languageCode BCP-47 code of [text], or null to guess from its characters */
    fun segment(text: String, languageCode: String? = null): List<Word> =
        when (languageCode ?: LanguageDetector.detectCjk(text)) {
            "ja" -> japanese(text)
            "zh" -> chinese(text)
            else -> SEPARATED_WORD.findAll(text).map { Word(it.value) }.toList()
        }

    private fun japanese(text: String): List<Word> = kuromoji.tokenize(text).mapNotNull { token ->
        val surface = token.surface
        val skip = token.partOfSpeechLevel1 in JAPANESE_SKIPPED_POS ||
            surface.isBlank() ||
            (surface.length == 1 && surface[0] in '぀'..'ゟ')
        if (skip) {
            null
        } else {
            val base = token.baseForm?.takeIf { it.isNotBlank() && it != "*" } ?: surface
            Word(surface, base)
        }
    }

    private fun chinese(text: String): List<Word> =
        jieba.process(text, JiebaSegmenter.SegMode.SEARCH).mapNotNull { token ->
            val word = token.word
            val skip = word.isBlank() ||
                (word.length == 1 && (word[0] in CHINESE_PUNCTUATION || word[0] in CHINESE_FUNCTION_WORDS))
            if (skip) null else Word(word)
        }

    private companion object {
        val SEPARATED_WORD = Regex("[^\\s,.。、!?:;\"()\\[\\]]+")

        /** Particles, auxiliary verbs, symbols, conjunctions and sentence markers. */
        val JAPANESE_SKIPPED_POS = setOf("助詞", "助動詞", "記号", "接続詞", "BOS/EOS")

        val CHINESE_PUNCTUATION = "。，、：；！？“”‘’（）《》".toSet()
        val CHINESE_FUNCTION_WORDS = "的地得了着过和与而或且但却所以之".toSet()
    }
}
