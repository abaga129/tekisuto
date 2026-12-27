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

    suspend fun insertAll(entries: List<WordPitchAccentEntity>): Int {
        if (entries.isNotEmpty()) dao.insertAll(entries)
        return entries.size
    }
}
