package com.abaga129.tekisuto.text

import com.atilika.kuromoji.ipadic.Token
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

    /**
     * Content words with their dictionary forms. Endings stay with the verb or adjective they
     * inflect (食べ + た → 食べた, 行き + ます → 行きます, 食べ + て + いる → 食べている), so a
     * word reads as it's written; particles and punctuation are dropped.
     */
    private fun japanese(text: String): List<Word> {
        val tokens = kuromoji.tokenize(text)
        val words = mutableListOf<Word>()
        var inflectable = false
        tokens.forEach { token ->
            val surface = token.surface
            if (inflectable && isEnding(token)) {
                val last = words.removeAt(words.lastIndex)
                words += last.copy(surface = last.surface + surface)
                return@forEach
            }
            val skip = token.partOfSpeechLevel1 in JAPANESE_SKIPPED_POS ||
                surface.isBlank() ||
                (surface.length == 1 && surface[0] in '぀'..'ゟ')
            if (skip) {
                inflectable = false
                return@forEach
            }
            val base = token.baseForm?.takeIf { it.isNotBlank() && it != "*" } ?: surface
            words += Word(surface, base)
            inflectable = token.partOfSpeechLevel1 in INFLECTABLE_POS
        }
        return words
    }

    /** Auxiliaries (ます, た, ない), dependent verbs (いる in 食べている) and the て/で that joins them. */
    private fun isEnding(token: Token): Boolean {
        val pos1 = token.partOfSpeechLevel1
        val pos2 = token.partOfSpeechLevel2
        return pos1 == "助動詞" ||
            (pos1 == "動詞" && (pos2 == "非自立" || pos2 == "接尾")) ||
            (pos1 == "形容詞" && pos2 == "非自立") ||
            (pos1 == "助詞" && pos2 == "接続助詞" && token.surface in TE_FORMS)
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

        /** Words that take endings (verbs and adjectives). */
        val INFLECTABLE_POS = setOf("動詞", "形容詞")
        val TE_FORMS = setOf("て", "で")

        /** Particles, auxiliary verbs, symbols, conjunctions and sentence markers. */
        val JAPANESE_SKIPPED_POS = setOf("助詞", "助動詞", "記号", "接続詞", "BOS/EOS")

        val CHINESE_PUNCTUATION = "。，、：；！？“”‘’（）《》".toSet()
        val CHINESE_FUNCTION_WORDS = "的地得了着过和与而或且但却所以之".toSet()
    }
}
