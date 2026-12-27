package com.abaga129.tekisuto.dictionary

import android.content.Context
import android.net.Uri
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.PitchAccentRepository
import com.abaga129.tekisuto.data.repository.WordFrequencyRepository
import com.abaga129.tekisuto.dictionary.yomitan.YomitanArchive
import com.abaga129.tekisuto.dictionary.yomitan.YomitanRows
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Imports Yomitan dictionaries: terms, frequencies and pitch accents. */
@Singleton
class DictionaryImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dictionaries: DictionaryRepository,
    private val frequencies: WordFrequencyRepository,
    private val pitchAccents: PitchAccentRepository,
) {
    data class Summary(
        val dictionaryId: Long,
        val title: String,
        val terms: Int,
        val frequencies: Int,
        val pitchAccents: Int,
    ) {
        val isEmpty: Boolean get() = terms == 0 && frequencies == 0 && pitchAccents == 0
    }

    /**
     * Imports the dictionary at [uri] and adds it to [profileId], if given.
     *
     * @param onProgress called with 0–100 as bank files are processed
     * @throws java.io.IOException if the file isn't a readable Yomitan dictionary
     */
    suspend fun import(uri: Uri, profileId: Long?, onProgress: (Int) -> Unit = {}): Summary =
        withContext(Dispatchers.IO) {
            YomitanArchive.extract(context, uri).use { archive ->
                val metadata = archive.index.toDictionaryMetadataEntity()
                val dictionaryId = dictionaries.saveDictionary(metadata)
                val banks = archive.termBanks + archive.termMetaBanks
                var terms = 0
                var frequencyCount = 0
                var pitchCount = 0

                try {
                    archive.termBanks.forEachIndexed { index, file ->
                        YomitanArchive.readRows(file, CHUNK_SIZE) { rows ->
                            terms += dictionaries.insertEntries(rows.mapNotNull { YomitanRows.term(it, dictionaryId) })
                        }
                        onProgress((index + 1) * 100 / banks.size)
                    }
                    archive.termMetaBanks.forEachIndexed { index, file ->
                        YomitanArchive.readRows(file, CHUNK_SIZE) { rows ->
                            frequencyCount += frequencies.insertAll(rows.mapNotNull { YomitanRows.frequency(it, dictionaryId) })
                            pitchCount += pitchAccents.insertAll(rows.mapNotNull { YomitanRows.pitchAccent(it, dictionaryId) })
                        }
                        onProgress((archive.termBanks.size + index + 1) * 100 / banks.size)
                    }
                } catch (e: Exception) {
                    dictionaries.deleteDictionary(dictionaryId)
                    throw e
                }

                val summary = Summary(dictionaryId, metadata.title, terms, frequencyCount, pitchCount)
                if (summary.isEmpty) {
                    dictionaries.deleteDictionary(dictionaryId)
                    return@use summary
                }
                dictionaries.saveDictionary(
                    metadata.copy(
                        id = dictionaryId,
                        entryCount = maxOf(terms, frequencyCount, pitchCount),
                        description = describe(metadata.description, frequencyCount, pitchCount),
                    ),
                )
                profileId?.let { dictionaries.addToProfile(it, dictionaryId) }
                onProgress(100)
                summary
            }
        }

    private fun describe(description: String, frequencyCount: Int, pitchCount: Int): String {
        val extras = buildList {
            if (frequencyCount > 0) add("Frequency data: $frequencyCount entries")
            if (pitchCount > 0) add("Pitch accent data: $pitchCount entries")
        }
        if (extras.isEmpty()) return description
        return listOf(description, "[${extras.joinToString(", ")}]").filter { it.isNotBlank() }.joinToString(" ")
    }

    private companion object {
        const val CHUNK_SIZE = 1000
    }
}
