package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abaga129.tekisuto.data.db.entity.WordFrequencyEntity

@Dao
interface WordFrequencyDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<WordFrequencyEntity>): List<Long>

    @Query("SELECT * FROM word_frequencies WHERE dictionaryId = :dictionaryId")
    suspend fun getForDictionary(dictionaryId: Long): List<WordFrequencyEntity>

    @Query(
        "SELECT * FROM word_frequencies " +
            "WHERE word = :word AND reading = :reading LIMIT 1",
    )
    suspend fun findByWordAndReading(word: String, reading: String): WordFrequencyEntity?

    @Query("SELECT * FROM word_frequencies WHERE word = :word LIMIT 1")
    suspend fun findByWord(word: String): WordFrequencyEntity?

    @Query("SELECT * FROM word_frequencies WHERE reading = :reading LIMIT 1")
    suspend fun findByReading(reading: String): WordFrequencyEntity?

    @Query(
        "SELECT * FROM word_frequencies " +
            "WHERE dictionaryId = :dictionaryId AND word = TRIM(:word) LIMIT 1",
    )
    suspend fun findInDictionary(word: String, dictionaryId: Long): WordFrequencyEntity?

    /** Every frequency row for any of [words] or [readings] (word and reading are NOCASE). */
    @Query("SELECT * FROM word_frequencies WHERE word IN (:words) OR reading IN (:readings)")
    suspend fun findAll(words: List<String>, readings: List<String>): List<WordFrequencyEntity>

    @Query("SELECT COUNT(*) FROM word_frequencies WHERE dictionaryId = :dictionaryId")
    suspend fun countInDictionary(dictionaryId: Long): Int

    @Query("SELECT COUNT(*) FROM word_frequencies")
    suspend fun count(): Int
}
