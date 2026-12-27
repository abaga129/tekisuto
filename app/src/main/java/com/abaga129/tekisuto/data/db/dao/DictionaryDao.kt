package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity

private const val FROM_ENTRIES =
    "SELECT e.* FROM dictionary_entries e " +
        "JOIN dictionary_metadata m ON e.dictionaryId = m.id " +
        "LEFT JOIN word_frequencies wf ON e.term = wf.word AND e.dictionaryId = wf.dictionaryId "

/** Restricts to the profile's dictionaries; a null profile searches everything. */
private const val IN_PROFILE =
    "(:profileId IS NULL OR e.dictionaryId IN " +
        "(SELECT dictionaryId FROM profile_dictionaries WHERE profileId = :profileId)) "

/**
 * Best matches first: exact term, term prefix, exact reading, reading prefix, then anything
 * else. Ties go to shorter terms, then more frequent words, then higher-priority dictionaries.
 */
private const val ORDER_BY_RELEVANCE =
    "ORDER BY CASE " +
        "WHEN LOWER(e.term) = LOWER(:exact) THEN 0 " +
        "WHEN LOWER(e.term) LIKE LOWER(:exact) || '%' THEN 1 " +
        "WHEN LOWER(e.reading) = LOWER(:exact) THEN 2 " +
        "WHEN LOWER(e.reading) LIKE LOWER(:exact) || '%' THEN 3 " +
        "ELSE 4 END, " +
        "LENGTH(e.term), " +
        "wf.frequency IS NULL, " +
        "IFNULL(wf.frequency, 999999), " +
        "m.priority DESC, e.id DESC"

@Dao
interface DictionaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<DictionaryEntryEntity>): List<Long>

    /** Matches [pattern] against term, reading and definition. Slow on large dictionaries. */
    @Query(
        FROM_ENTRIES +
            "WHERE (LOWER(e.term) LIKE LOWER(:pattern) OR LOWER(e.reading) LIKE LOWER(:pattern) " +
            "OR LOWER(e.definition) LIKE LOWER(:pattern)) AND " + IN_PROFILE +
            ORDER_BY_RELEVANCE,
    )
    suspend fun search(pattern: String, exact: String, profileId: Long?): List<DictionaryEntryEntity>

    /** Matches [pattern] against term and reading only, so the indexes are used. */
    @Query(
        FROM_ENTRIES +
            "WHERE (e.term LIKE :pattern OR e.reading LIKE :pattern) AND " + IN_PROFILE +
            ORDER_BY_RELEVANCE + " LIMIT 50",
    )
    suspend fun fastSearch(pattern: String, exact: String, profileId: Long?): List<DictionaryEntryEntity>

    @Query(
        "SELECT e.* FROM dictionary_entries e WHERE e.term IN (:terms) AND " + IN_PROFILE +
            "LIMIT 100",
    )
    suspend fun findByExactTerms(terms: List<String>, profileId: Long?): List<DictionaryEntryEntity>

    @Query("SELECT COUNT(*) FROM dictionary_entries")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM dictionary_entries WHERE dictionaryId = :dictionaryId")
    suspend fun countInDictionary(dictionaryId: Long): Int

    @Query("SELECT * FROM dictionary_entries ORDER BY id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<DictionaryEntryEntity>

    @Query(
        "SELECT * FROM dictionary_entries WHERE dictionaryId IN (:dictionaryIds) " +
            "ORDER BY id DESC LIMIT :limit",
    )
    suspend fun recentInDictionaries(limit: Int, dictionaryIds: List<Long>): List<DictionaryEntryEntity>

    @Query("DELETE FROM dictionary_entries WHERE dictionaryId = :dictionaryId")
    suspend fun deleteInDictionary(dictionaryId: Long)

    @Query("DELETE FROM dictionary_entries")
    suspend fun deleteAll()
}
