package com.abaga129.tekisuto.dictionary

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.data.db.entity.DictionaryFormEntity
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.PitchAccentRepository
import com.abaga129.tekisuto.data.repository.WordFrequencyRepository
import com.abaga129.tekisuto.dictionary.formats.DetectedDictionary
import com.abaga129.tekisuto.dictionary.formats.DictionaryFiles
import com.abaga129.tekisuto.dictionary.formats.DictionaryFormats
import com.abaga129.tekisuto.dictionary.formats.DictionaryReader
import com.abaga129.tekisuto.dictionary.formats.EntrySink
import com.abaga129.tekisuto.dictionary.yomitan.YomitanArchive
import com.abaga129.tekisuto.dictionary.yomitan.YomitanRows
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Imports dictionaries: Yomitan (terms, frequencies and pitch accents), MDict, StarDict and Kobo
 * (terms and the inflected forms that lead to them).
 */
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
        /** Inflected forms and redirects that lead to [terms]. */
        val forms: Int = 0,
    ) {
        val isEmpty: Boolean get() = terms == 0 && frequencies == 0 && pitchAccents == 0
    }

    /**
     * Imports the dictionary at [uri] and adds it to [profileId], if given. The file may be a
     * Yomitan .zip, an MDict .mdx, a StarDict dictionary (.zip or .tar.gz/.bz2/.xz) or a Kobo
     * dicthtml .zip; the format is worked out from its contents.
     *
     * @param onProgress called with 0–100 as the dictionary is read
     * @throws IOException if the file isn't a dictionary Tekisuto can read
     */
    suspend fun import(uri: Uri, profileId: Long?, onProgress: (Int) -> Unit = {}): Summary =
        withContext(Dispatchers.IO) {
            val name = displayName(uri)
            val dir = File(context.cacheDir, "dictionary_import_${System.currentTimeMillis()}")
            try {
                val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open the dictionary file")
                input.use { DictionaryFiles.unpack(it, name, dir) }
                val summary = when (val found = DictionaryFormats.detect(dir, name)) {
                    is DetectedDictionary.Yomitan -> importYomitan(YomitanArchive(found.dir), onProgress)
                    is DetectedDictionary.Other -> importReader(found.reader, onProgress)
                }
                if (!summary.isEmpty) profileId?.let { dictionaries.addToProfile(it, summary.dictionaryId) }
                onProgress(100)
                summary
            } finally {
                dir.deleteRecursively()
            }
        }

    private suspend fun importYomitan(archive: YomitanArchive, onProgress: (Int) -> Unit): Summary {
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
            return summary
        }
        dictionaries.saveDictionary(
            metadata.copy(
                id = dictionaryId,
                entryCount = maxOf(terms, frequencyCount, pitchCount),
                description = describe(metadata.description, frequencyCount, pitchCount),
            ),
        )
        return summary
    }

    private suspend fun importReader(reader: DictionaryReader, onProgress: (Int) -> Unit): Summary {
        val info = reader.info
        val metadata = DictionaryMetadataEntity(
            title = info.title,
            author = info.author,
            description = info.description,
            sourceLanguage = info.sourceLanguage,
            targetLanguage = info.targetLanguage,
        )
        val dictionaryId = dictionaries.saveDictionary(metadata)
        val sink = BatchingSink(dictionaryId)
        val forms: Int
        try {
            // Reading is most of the work; tidying the forms takes the last few percent.
            reader.read(sink) { onProgress(it * 95 / 100) }
            sink.flush()
            forms = if (sink.forms > 0) dictionaries.finishForms(dictionaryId) else 0
        } catch (e: Exception) {
            dictionaries.deleteDictionary(dictionaryId)
            throw e
        }

        val summary = Summary(dictionaryId, info.title, sink.terms, 0, 0, forms)
        if (summary.isEmpty) {
            dictionaries.deleteDictionary(dictionaryId)
            return summary
        }
        val extra = if (forms > 0) "[Inflected forms: $forms]" else ""
        dictionaries.saveDictionary(
            metadata.copy(
                id = dictionaryId,
                entryCount = sink.terms,
                description = listOf(info.description, extra).filter { it.isNotBlank() }.joinToString(" "),
            ),
        )
        return summary
    }

    /** Collects entries and forms from a reader and inserts them in batches. */
    private inner class BatchingSink(private val dictionaryId: Long) : EntrySink {
        private val entryBatch = ArrayList<DictionaryEntryEntity>(CHUNK_SIZE)
        private val formBatch = ArrayList<DictionaryFormEntity>(FORM_CHUNK_SIZE)
        var terms = 0
            private set
        var forms = 0
            private set

        override suspend fun entry(term: String, definition: String, isHtml: Boolean) {
            entryBatch += DictionaryEntryEntity(
                dictionaryId = dictionaryId,
                term = term,
                reading = "",
                definition = definition,
                partOfSpeech = "",
                isHtmlContent = isHtml,
            )
            if (entryBatch.size >= CHUNK_SIZE) flushEntries()
        }

        override suspend fun form(form: String, term: String) {
            formBatch += DictionaryFormEntity(dictionaryId = dictionaryId, form = form, term = term)
            if (formBatch.size >= FORM_CHUNK_SIZE) flushForms()
        }

        suspend fun flush() {
            flushEntries()
            flushForms()
        }

        private suspend fun flushEntries() {
            terms += dictionaries.insertEntries(entryBatch.toList())
            entryBatch.clear()
        }

        private suspend fun flushForms() {
            forms += dictionaries.insertForms(formBatch.toList())
            formBatch.clear()
        }
    }

    /** The picked file's name, which some formats (Kobo) use for their title and languages. */
    private fun displayName(uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return queried?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "dictionary" }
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
        const val FORM_CHUNK_SIZE = 5000
    }
}
