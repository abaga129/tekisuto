package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abaga129.tekisuto.data.db.entity.ExportedWordEntity

@Dao
interface ExportedWordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(word: ExportedWordEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(words: List<ExportedWordEntity>): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM exported_words WHERE LOWER(word) = LOWER(:word))")
    suspend fun isExported(word: String): Boolean

    @Query("SELECT * FROM exported_words ORDER BY dateAdded DESC")
    suspend fun getAll(): List<ExportedWordEntity>
}
