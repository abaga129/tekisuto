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
        "SELECT * FROM word_pitch_accents " +
            "WHERE LOWER(word) = LOWER(:word) OR LOWER(reading) = LOWER(:reading) " +
            "ORDER BY (LOWER(word) = LOWER(:word) AND LOWER(reading) = LOWER(:reading)) DESC, " +
            "dictionaryId LIMIT 1",
    )
    suspend fun find(word: String, reading: String): WordPitchAccentEntity?

    @Query("SELECT COUNT(*) FROM word_pitch_accents WHERE dictionaryId = :dictionaryId")
    suspend fun countInDictionary(dictionaryId: Long): Int
}
