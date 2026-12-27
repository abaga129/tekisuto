package com.abaga129.tekisuto.data.repository

import com.abaga129.tekisuto.data.db.dao.WordPitchAccentDao
import com.abaga129.tekisuto.data.db.entity.WordPitchAccentEntity
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PitchAccentRepository @Inject constructor(
    private val dao: WordPitchAccentDao,
) {
    suspend fun find(word: String, reading: String): WordPitchAccentEntity? = dao.find(word, reading)

    /** Every row for any of [words] or [readings], for picking matches for many entries at once. */
    suspend fun findAll(words: List<String>, readings: List<String>): List<WordPitchAccentEntity> =
        if (words.isEmpty() && readings.isEmpty()) emptyList() else dao.findAll(words, readings)

    suspend fun insertAll(entries: List<WordPitchAccentEntity>): Int {
        if (entries.isNotEmpty()) dao.insertAll(entries)
        return entries.size
    }
}
