package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.data.db.entity.ProfileDictionaryEntity

@Dao
interface ProfileDictionaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ProfileDictionaryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<ProfileDictionaryEntity>)

    @Query(
        "SELECT d.* FROM dictionary_metadata d " +
            "JOIN profile_dictionaries pd ON d.id = pd.dictionaryId " +
            "WHERE pd.profileId = :profileId ORDER BY d.priority DESC",
    )
    suspend fun getDictionariesForProfile(profileId: Long): List<DictionaryMetadataEntity>

    @Query("DELETE FROM profile_dictionaries WHERE profileId = :profileId AND dictionaryId = :dictionaryId")
    suspend fun remove(profileId: Long, dictionaryId: Long)

    @Query(
        "SELECT EXISTS(SELECT 1 FROM profile_dictionaries " +
            "WHERE profileId = :profileId AND dictionaryId = :dictionaryId)",
    )
    suspend fun contains(profileId: Long, dictionaryId: Long): Boolean
}
