package com.abaga129.tekisuto.data.repository

import com.abaga129.tekisuto.data.db.dao.ExportedWordDao
import com.abaga129.tekisuto.data.db.entity.ExportedWordEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Words already sent to (or imported from) Anki, so the UI can mark them. */
@Singleton
class ExportedWordRepository @Inject constructor(
    private val dao: ExportedWordDao,
) {
    suspend fun add(word: String, dictionaryId: Long, ankiDeckId: Long, ankiNoteId: Long? = null) {
        dao.insert(ExportedWordEntity(word = normalize(word), dictionaryId = dictionaryId, ankiDeckId = ankiDeckId, ankiNoteId = ankiNoteId))
    }

    /**
     * Records words imported from an Anki package.
     *
     * @param dictionaryId 0 when the words aren't tied to a dictionary
     * @param ankiDeckId -1 for words imported from an .apkg
     */
    suspend fun addAll(words: List<String>, dictionaryId: Long, ankiDeckId: Long): Int {
        if (words.isEmpty()) return 0
        dao.insertAll(words.map { ExportedWordEntity(word = normalize(it), dictionaryId = dictionaryId, ankiDeckId = ankiDeckId) })
        return words.size
    }

    suspend fun isExported(word: String): Boolean = dao.isExported(normalize(word))

    /** The [words] that have been exported, normalized (trimmed and lowercase). */
    suspend fun exportedAmong(words: Collection<String>): Set<String> {
        val normalized = words.map(::normalize).distinct()
        if (normalized.isEmpty()) return emptySet()
        return dao.findExported(normalized).mapTo(HashSet(), ::normalize)
    }

    suspend fun getAll(): List<ExportedWordEntity> = dao.getAll()

    private fun normalize(word: String) = word.trim().lowercase()
}
