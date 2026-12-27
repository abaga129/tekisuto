package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DictionaryMetadataDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(metadata: DictionaryMetadataEntity): Long

    @Update
    suspend fun update(metadata: DictionaryMetadataEntity)

    @Query("SELECT * FROM dictionary_metadata ORDER BY priority DESC")
    suspend fun getAll(): List<DictionaryMetadataEntity>

    @Query("SELECT * FROM dictionary_metadata ORDER BY priority DESC")
    fun observeAll(): Flow<List<DictionaryMetadataEntity>>

    @Query("SELECT * FROM dictionary_metadata WHERE id = :id")
    suspend fun getById(id: Long): DictionaryMetadataEntity?

    @Query("UPDATE dictionary_metadata SET priority = :priority WHERE id = :id")
    suspend fun updatePriority(id: Long, priority: Int)

    @Query("UPDATE dictionary_metadata SET entryCount = :count WHERE id = :id")
    suspend fun updateEntryCount(id: Long, count: Int)

    @Query("DELETE FROM dictionary_metadata WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM dictionary_metadata")
    suspend fun deleteAll()
}
