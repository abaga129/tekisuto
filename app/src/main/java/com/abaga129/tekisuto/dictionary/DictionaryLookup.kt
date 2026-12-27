package com.abaga129.tekisuto.dictionary

import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.data.db.entity.WordFrequencyEntity
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.ExportedWordRepository
import com.abaga129.tekisuto.data.repository.PitchAccentRepository
import com.abaga129.tekisuto.data.repository.WordFrequencyRepository
import com.abaga129.tekisuto.text.LanguageDetector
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
    suspend fun search(query: String, profileId: Long?): List<DictionaryMatch> =
        enrich(dictionaries.search(query, profileId))

    suspend fun recent(limit: Int, profileId: Long?): List<DictionaryMatch> {
        val dictionaryIds = profileId?.let { id -> dictionaries.dictionariesForProfile(id).map { it.id } }
        return enrich(dictionaries.recentEntries(limit, dictionaryIds))
    }

    /** Recomputes [DictionaryMatch.isExported], for after an Anki export. */
    suspend fun refreshExported(matches: List<DictionaryMatch>): List<DictionaryMatch> {
        val exported = exportedWords.exportedAmong(matches.map { it.entry.term })
        return matches.map { it.copy(isExported = it.entry.term.trim().lowercase() in exported) }
    }

    /**
     * Attaches frequency, pitch accent and Anki status to [entries]. Fetches the rows for all
     * entries in three queries, then picks each entry's best match: word and reading, then
     * word, then reading; ties go to the higher-priority dictionary.
     */
    suspend fun enrich(entries: List<DictionaryEntryEntity>): List<DictionaryMatch> {
        if (entries.isEmpty()) return emptyList()
        val metadata = dictionaries.getAllDictionaries().associateBy { it.id }
        val words = entries.map { it.term }.distinct()
        val readings = entries.map { it.reading }.filter { it.isNotEmpty() }.distinct()
        val frequencyRows = frequencies.findAll(words, readings)
        val pitchRows = pitchAccents.findAll(words, readings)
        val exported = exportedWords.exportedAmong(words)
        val byDictionary = compareByDescending<Long> { metadata[it]?.priority ?: 0 }.thenBy { it }

        return entries.map { entry ->
            val frequency = frequencyRows.bestFor(entry, byDictionary, { it.word }, { it.reading }, { it.dictionaryId })
            DictionaryMatch(
                entry = entry,
                frequency = frequency,
                frequencySource = frequency?.let { metadata[it.dictionaryId]?.title },
                pitchAccent = pitchRows.takeIf { entry.reading.isNotEmpty() }
                    ?.bestFor(entry, byDictionary, { it.word }, { it.reading }, { it.dictionaryId })?.pitchAccent,
                isExported = entry.term.trim().lowercase() in exported,
                language = languageDetector.detectQuick(entry.term + " " + entry.reading),
            )
        }
    }

    /** The row that best matches [entry], or null if none matches its term or reading. */
    private fun <T> List<T>.bestFor(
        entry: DictionaryEntryEntity,
        byDictionary: Comparator<Long>,
        word: (T) -> String,
        reading: (T) -> String?,
        dictionaryId: (T) -> Long,
    ): T? {
        fun rank(row: T): Int {
            val sameWord = word(row).equals(entry.term, ignoreCase = true)
            val sameReading = entry.reading.isNotEmpty() && reading(row)?.equals(entry.reading, ignoreCase = true) == true
            return when {
                sameWord && sameReading -> 0
                sameWord -> 1
                sameReading -> 2
                else -> 3
            }
        }
        return filter { rank(it) < 3 }.minWithOrNull(compareBy<T> { rank(it) }.thenBy(byDictionary) { dictionaryId(it) })
    }
}
