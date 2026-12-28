package com.abaga129.tekisuto.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity

private const val FROM_ENTRIES =
    "SELECT e.* FROM dictionary_entries e JOIN dictionary_metadata m ON e.dictionaryId = m.id "

/** Restricts to the profile's dictionaries; a null profile searches everything. */
private const val IN_PROFILE =
    "(:profileId IS NULL OR e.dictionaryId IN " +
        "(SELECT dictionaryId FROM profile_dictionaries WHERE profileId = :profileId)) "

/**
 * Order within a tier: shorter terms, then more frequent words (lowest rank in any frequency
 * dictionary), then higher-priority dictionaries.
 */
private const val BY_RELEVANCE =
    "ORDER BY LENGTH(e.term), " +
        "IFNULL((SELECT MIN(f.frequency) FROM word_frequencies f WHERE f.word = e.term), 2147483647), " +
        "m.priority DESC, e.id "

/**
 * Lookups go in tiers (exact, prefix, definition) so each query can use an index: term and
 * reading are COLLATE NOCASE columns, so `=` and range comparisons are case-insensitive and
 * indexed. Never wrap them in LOWER(), which forces a scan of every row.
 */
@Dao
interface DictionaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<DictionaryEntryEntity>): List<Long>

    /** Entries whose term or reading is exactly [query]. */
    @Query(
        FROM_ENTRIES + "WHERE (e.term = :query OR e.reading = :query) AND " + IN_PROFILE +
            BY_RELEVANCE + "LIMIT :limit",
    )
    suspend fun findExact(query: String, profileId: Long?, limit: Int): List<DictionaryEntryEntity>

    /**
     * Entries that [query] is another form of (an inflection or redirect from an MDict, StarDict
     * or Kobo dictionary), such as "suizas" for "suizo".
     */
    @Query(
        FROM_ENTRIES +
            "WHERE e.id IN (SELECT e2.id FROM dictionary_forms f JOIN dictionary_entries e2 " +
            "ON e2.term = f.term AND e2.dictionaryId = f.dictionaryId WHERE f.form = :query) AND " +
            IN_PROFILE + BY_RELEVANCE + "LIMIT :limit",
    )
    suspend fun findByForm(query: String, profileId: Long?, limit: Int): List<DictionaryEntryEntity>

    /** Entries whose term or reading starts with [query]; [upper] is [query] plus the highest code point. */
    @Query(
        FROM_ENTRIES +
            "WHERE ((e.term >= :query AND e.term < :upper) OR (e.reading >= :query AND e.reading < :upper)) AND " +
            IN_PROFILE + BY_RELEVANCE + "LIMIT :limit",
    )
    suspend fun findByPrefix(query: String, upper: String, profileId: Long?, limit: Int): List<DictionaryEntryEntity>

    /**
     * Entries whose definition matches the full-text [match] expression (such as `"cat*"`).
     * Shorter definitions first: a word is usually the main meaning of a short entry.
     */
    @Query(
        FROM_ENTRIES +
            "WHERE e.id IN (SELECT docid FROM dictionary_entries_fts WHERE dictionary_entries_fts MATCH :match) AND " +
            IN_PROFILE + "ORDER BY LENGTH(e.definition), m.priority DESC, e.id LIMIT :limit",
    )
    suspend fun findByDefinition(match: String, profileId: Long?, limit: Int): List<DictionaryEntryEntity>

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
