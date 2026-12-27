package com.abaga129.tekisuto.data.repository

import com.abaga129.tekisuto.data.db.dao.WordFrequencyDao
import com.abaga129.tekisuto.data.db.entity.WordFrequencyEntity
import com.abaga129.tekisuto.text.normalizeFullWidth
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WordFrequencyRepository @Inject constructor(
    private val dao: WordFrequencyDao,
) {
    /** Most specific match first: word + reading, then word, then reading. */
    suspend fun find(word: String, reading: String? = null): WordFrequencyEntity? {
        if (!reading.isNullOrBlank()) dao.findByWordAndReading(word, reading)?.let { return it }
        dao.findByWord(word)?.let { return it }
        return if (!reading.isNullOrBlank()) dao.findByReading(reading) else null
    }

    /** Every row for any of [words] or [readings], for picking matches for many entries at once. */
    suspend fun findAll(words: List<String>, readings: List<String>): List<WordFrequencyEntity> =
        if (words.isEmpty() && readings.isEmpty()) emptyList() else dao.findAll(words, readings)

    suspend fun findInDictionary(word: String, dictionaryId: Long): WordFrequencyEntity? =
        dao.findInDictionary(word, dictionaryId)
            ?: normalizeFullWidth(word).takeIf { it != word }?.let { dao.findInDictionary(it, dictionaryId) }

    suspend fun getForDictionary(dictionaryId: Long): List<WordFrequencyEntity> =
        dao.getForDictionary(dictionaryId)

    suspend fun count(): Int = dao.count()

    suspend fun count(dictionaryId: Long): Int = dao.countInDictionary(dictionaryId)

    suspend fun insertAll(entries: List<WordFrequencyEntity>): Int {
        if (entries.isNotEmpty()) dao.insertAll(entries)
        return entries.size
    }
}
