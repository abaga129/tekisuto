package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abaga129.tekisuto.data.db.entity.WordPitchAccentEntity

@Dao
interface WordPitchAccentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<WordPitchAccentEntity>): List<Long>

    /** Prefers a row matching both word and reading, then either one. */
    @Query(
        "SELECT * FROM word_pitch_accents WHERE word = :word OR reading = :reading " +
            "ORDER BY (word = :word AND reading = :reading) DESC, (word = :word) DESC, dictionaryId LIMIT 1",
    )
    suspend fun find(word: String, reading: String): WordPitchAccentEntity?

    /** Every pitch accent row for any of [words] or [readings] (word and reading are NOCASE). */
    @Query("SELECT * FROM word_pitch_accents WHERE word IN (:words) OR reading IN (:readings)")
    suspend fun findAll(words: List<String>, readings: List<String>): List<WordPitchAccentEntity>

    @Query("SELECT COUNT(*) FROM word_pitch_accents WHERE dictionaryId = :dictionaryId")
    suspend fun countInDictionary(dictionaryId: Long): Int
}
