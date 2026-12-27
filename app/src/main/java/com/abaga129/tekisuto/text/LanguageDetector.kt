package com.abaga129.tekisuto.text

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Guesses the language of a piece of text, returning a BCP-47 code such as "ja". */
@Singleton
class LanguageDetector @Inject constructor() {

    private val identifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.5f).build(),
        )
    }

    /** Fast guess from the characters alone; CJK scripts are reliable, others default to "en". */
    fun detectQuick(text: String): String = detectCjk(text) ?: when {
        CYRILLIC.containsMatchIn(text) -> "ru"
        else -> "en"
    }

    /** ML Kit language identification, falling back to [detectQuick]. */
    suspend fun detect(text: String): String {
        detectCjk(text)?.let { return it }
        if (text.length < 10) return detectQuick(text)
        return runCatching { identifier.identifyLanguage(text.take(200)).await() }
            .getOrNull()
            ?.takeIf { it != UNDETERMINED }
            ?: detectQuick(text)
    }

    companion object {
        private const val UNDETERMINED = "und"
        private val KANA = Regex("[぀-ヿ]")
        private val HAN = Regex("[一-鿿]")
        private val HANGUL = Regex("[가-힣]")
        private val CYRILLIC = Regex("[А-Яа-я]")

        /** "ja" for any kana, "ko" for Hangul, "zh" for Han without kana, else null. */
        fun detectCjk(text: String): String? = when {
            KANA.containsMatchIn(text) -> "ja"
            HANGUL.containsMatchIn(text) -> "ko"
            HAN.containsMatchIn(text) -> "zh"
            else -> null
        }
    }
}
