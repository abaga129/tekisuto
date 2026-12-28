package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.abaga129.tekisuto.data.db.entity.DictionaryFormEntity

@Dao
interface DictionaryFormDao {
    @Insert
    suspend fun insertAll(forms: List<DictionaryFormEntity>)

    /**
     * Points forms at the end of a redirect chain: a form whose term is itself only a form of
     * another word (MDict links can lead to links) takes that word as its term. One step per call.
     */
    @Query(
        "UPDATE dictionary_forms SET term = (SELECT f2.term FROM dictionary_forms f2 " +
            "WHERE f2.dictionaryId = :dictionaryId AND f2.form = dictionary_forms.term LIMIT 1) " +
            "WHERE dictionaryId = :dictionaryId " +
            "AND term NOT IN (SELECT term FROM dictionary_entries WHERE dictionaryId = :dictionaryId) " +
            "AND EXISTS (SELECT 1 FROM dictionary_forms f3 WHERE f3.dictionaryId = :dictionaryId " +
            "AND f3.form = dictionary_forms.term AND f3.term != dictionary_forms.term)",
    )
    suspend fun followRedirects(dictionaryId: Long): Int

    /** Deletes forms of words the dictionary has no entry for. Returns how many were deleted. */
    @Query(
        "DELETE FROM dictionary_forms WHERE dictionaryId = :dictionaryId " +
            "AND term NOT IN (SELECT term FROM dictionary_entries WHERE dictionaryId = :dictionaryId)",
    )
    suspend fun deleteDangling(dictionaryId: Long): Int

    @Query("SELECT COUNT(*) FROM dictionary_forms WHERE dictionaryId = :dictionaryId")
    suspend fun countInDictionary(dictionaryId: Long): Int
}
