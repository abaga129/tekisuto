package com.abaga129.tekisuto.translation

import com.abaga129.tekisuto.text.LanguageDetector
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device translation with ML Kit. Models (~30 MB per language) download on first use and
 * are reused after that; one translator per language pair is kept open.
 */
@Singleton
class TextTranslator @Inject constructor(
    private val languageDetector: LanguageDetector,
) {
    private val translators = mutableMapOf<Pair<String, String>, Translator>()
    private val lock = Mutex()

    /**
     * Translates [text] into [target].
     *
     * @param source BCP-47 code of [text], or null to detect it
     * @return the translation, or [text] unchanged when it's already in [target]
     * @throws UnsupportedLanguageException if ML Kit can't translate the pair
     */
    suspend fun translate(text: String, target: String, source: String? = null): String {
        if (text.isBlank()) return text
        val from = mlKitCode(source ?: languageDetector.detect(text))
        val to = mlKitCode(target)
        if (from == null || to == null) throw UnsupportedLanguageException(source ?: "?", target)
        if (from == to) return text
        return translator(from, to).translate(text).await()
    }

    /** Translates several texts with one translator; order is preserved. */
    suspend fun translateAll(texts: List<String>, target: String, source: String): List<String> {
        val from = mlKitCode(source)
        val to = mlKitCode(target)
        if (from == null || to == null) throw UnsupportedLanguageException(source, target)
        if (from == to) return texts
        val translator = translator(from, to)
        return texts.map { if (it.isBlank()) it else translator.translate(it).await() }
    }

    private suspend fun translator(from: String, to: String): Translator = lock.withLock {
        translators.getOrPut(from to to) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
        }.also { it.downloadModelIfNeeded(DownloadConditions.Builder().build()).await() }
    }

    fun close() {
        translators.values.forEach { it.close() }
        translators.clear()
    }

    companion object {
        /** ML Kit uses two-letter codes; returns null if it can't translate [code]. */
        fun mlKitCode(code: String): String? = TranslateLanguage.fromLanguageTag(code.substringBefore('-'))
    }
}

class UnsupportedLanguageException(source: String, target: String) :
    IllegalArgumentException("Can't translate from $source to $target")
