package com.abaga129.tekisuto.dictionary

import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.data.db.entity.WordFrequencyEntity
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.ExportedWordRepository
import com.abaga129.tekisuto.data.repository.PitchAccentRepository
import com.abaga129.tekisuto.data.repository.WordFrequencyRepository
import com.abaga129.tekisuto.text.LanguageDetector
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import javax.inject.Singleton

/** A dictionary entry with everything the result list shows next to it. */
data class DictionaryMatch(
    val entry: DictionaryEntryEntity,
    val frequency: WordFrequencyEntity? = null,
    /** Title of the dictionary [frequency] came from. */
    val frequencySource: String? = null,
    val pitchAccent: String? = null,
    val isExported: Boolean = false,
    /** BCP-47 code of the entry's language, for text-to-speech. */
    val language: String = "en",
)

/** Searches dictionaries and attaches frequency, pitch accent and Anki status to each hit. */
@Singleton
class DictionaryLookup @Inject constructor(
    private val dictionaries: DictionaryRepository,
    private val frequencies: WordFrequencyRepository,
    private val pitchAccents: PitchAccentRepository,
    private val exportedWords: ExportedWordRepository,
    private val languageDetector: LanguageDetector,
) {
    suspend fun search(query: String, profileId: Long?, fast: Boolean = false): List<DictionaryMatch> =
        enrich(dictionaries.search(query, profileId, fast))

    suspend fun recent(limit: Int, profileId: Long?): List<DictionaryMatch> {
        val dictionaryIds = profileId?.let { id -> dictionaries.dictionariesForProfile(id).map { it.id } }
        return enrich(dictionaries.recentEntries(limit, dictionaryIds))
    }

    /** Recomputes [DictionaryMatch.isExported], for after an Anki export. */
    suspend fun refreshExported(matches: List<DictionaryMatch>): List<DictionaryMatch> =
        matches.map { it.copy(isExported = exportedWords.isExported(it.entry.term)) }

    suspend fun enrich(entries: List<DictionaryEntryEntity>): List<DictionaryMatch> = coroutineScope {
        if (entries.isEmpty()) return@coroutineScope emptyList()
        val titles = dictionaries.getAllDictionaries().associate { it.id to it.title }

        entries.map { entry ->
            async {
                val frequency = frequencies.find(entry.term, entry.reading)
                DictionaryMatch(
                    entry = entry,
                    frequency = frequency,
                    frequencySource = frequency?.let { titles[it.dictionaryId] },
                    pitchAccent = entry.reading.takeIf { it.isNotEmpty() }
                        ?.let { pitchAccents.find(entry.term, it)?.pitchAccent },
                    isExported = exportedWords.isExported(entry.term),
                    language = languageDetector.detectQuick(entry.term + " " + entry.reading),
                )
            }
        }.awaitAll()
    }
}
