package com.abaga129.tekisuto.data.repository

import androidx.room.withTransaction
import com.abaga129.tekisuto.data.db.AppDatabase
import com.abaga129.tekisuto.data.db.dao.DictionaryDao
import com.abaga129.tekisuto.data.db.dao.DictionaryFormDao
import com.abaga129.tekisuto.data.db.dao.DictionaryMetadataDao
import com.abaga129.tekisuto.data.db.dao.ProfileDictionaryDao
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.data.db.entity.DictionaryFormEntity
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.data.db.entity.ProfileDictionaryEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Imported dictionaries, their entries, and which profiles use them. */
@Singleton
class DictionaryRepository @Inject constructor(
    private val database: AppDatabase,
    private val entryDao: DictionaryDao,
    private val formDao: DictionaryFormDao,
    private val metadataDao: DictionaryMetadataDao,
    private val profileDictionaryDao: ProfileDictionaryDao,
) {
    val dictionaries: Flow<List<DictionaryMetadataEntity>> = metadataDao.observeAll()

    suspend fun getAllDictionaries(): List<DictionaryMetadataEntity> = metadataDao.getAll()

    suspend fun getDictionary(id: Long): DictionaryMetadataEntity? = metadataDao.getById(id)

    /** Inserts new metadata (id 0) or updates existing metadata; returns its id. */
    suspend fun saveDictionary(metadata: DictionaryMetadataEntity): Long =
        if (metadata.id > 0) {
            metadataDao.update(metadata)
            metadata.id
        } else {
            metadataDao.insert(metadata)
        }

    /** Saves a new order: the first id gets the highest priority. */
    suspend fun reorder(idsInOrder: List<Long>) = database.withTransaction {
        idsInOrder.forEachIndexed { index, id -> metadataDao.updatePriority(id, idsInOrder.size - index) }
    }

    suspend fun updateEntryCount(dictionaryId: Long, count: Int) =
        metadataDao.updateEntryCount(dictionaryId, count)

    /** Deleting the metadata cascades to entries, frequencies, pitch accents and profile links. */
    suspend fun deleteDictionary(dictionaryId: Long) = database.withTransaction {
        entryDao.deleteInDictionary(dictionaryId)
        metadataDao.delete(dictionaryId)
    }

    suspend fun deleteAll() = database.withTransaction {
        entryDao.deleteAll()
        metadataDao.deleteAll()
    }

    /** Inserts entries, skipping any without a term. Returns how many were inserted. */
    suspend fun insertEntries(entries: List<DictionaryEntryEntity>): Int {
        val valid = entries.filter { it.term.isNotBlank() }
        if (valid.isNotEmpty()) entryDao.insertAll(valid)
        return valid.size
    }

    /** Inserts alternate forms of headwords, skipping blank ones. Returns how many were inserted. */
    suspend fun insertForms(forms: List<DictionaryFormEntity>): Int {
        val valid = forms.filter { it.form.isNotBlank() && it.term.isNotBlank() }
        if (valid.isNotEmpty()) formDao.insertAll(valid)
        return valid.size
    }

    /**
     * Tidies a dictionary's forms after import: follows redirects to redirects, then drops forms
     * of words that have no entry. Returns how many forms are left.
     */
    suspend fun finishForms(dictionaryId: Long): Int {
        for (step in 1..MAX_REDIRECTS) if (formDao.followRedirects(dictionaryId) == 0) break
        formDao.deleteDangling(dictionaryId)
        return formDao.countInDictionary(dictionaryId)
    }

    /**
     * Looks [query] up by term and reading (exact matches, then words it is an inflected form of,
     * then prefixes), then by words in the definitions, and returns at most [limit] entries,
     * best first.
     *
     * @param profileId limit to this profile's dictionaries, or null for all
     */
    suspend fun search(query: String, profileId: Long? = null, limit: Int = SEARCH_LIMIT): List<DictionaryEntryEntity> {
        val exact = query.trim()
        if (exact.isEmpty()) return emptyList()
        val found = LinkedHashMap<Long, DictionaryEntryEntity>()
        fun add(entries: List<DictionaryEntryEntity>) = entries.forEach { found.putIfAbsent(it.id, it) }

        add(entryDao.findExact(exact, profileId, limit))
        if (found.size < limit) add(entryDao.findByForm(exact, profileId, limit))
        if (found.size < limit) add(entryDao.findByPrefix(exact, exact + MAX_CODE_POINT, profileId, limit))
        if (found.size < limit) definitionMatch(exact)?.let { add(entryDao.findByDefinition(it, profileId, limit)) }
        return found.values.take(limit)
    }

    suspend fun findExactTerms(terms: List<String>, profileId: Long? = null): List<DictionaryEntryEntity> =
        if (terms.isEmpty()) emptyList() else entryDao.findByExactTerms(terms.take(100), profileId)

    suspend fun entryCount(): Int = entryDao.count()

    suspend fun entryCount(dictionaryId: Long): Int = entryDao.countInDictionary(dictionaryId)

    suspend fun recentEntries(limit: Int, dictionaryIds: List<Long>? = null): List<DictionaryEntryEntity> =
        when {
            dictionaryIds == null -> entryDao.recent(limit)
            dictionaryIds.isEmpty() -> emptyList()
            else -> entryDao.recentInDictionaries(limit, dictionaryIds)
        }

    // Profile membership

    suspend fun dictionariesForProfile(profileId: Long): List<DictionaryMetadataEntity> =
        profileDictionaryDao.getDictionariesForProfile(profileId)

    suspend fun addToProfile(profileId: Long, dictionaryId: Long) =
        profileDictionaryDao.insert(ProfileDictionaryEntity(profileId, dictionaryId))

    suspend fun addAllToProfile(profileId: Long, dictionaryIds: List<Long>) =
        profileDictionaryDao.insertAll(dictionaryIds.map { ProfileDictionaryEntity(profileId, it) })

    suspend fun removeFromProfile(profileId: Long, dictionaryId: Long) =
        profileDictionaryDao.remove(profileId, dictionaryId)

    suspend fun isInProfile(profileId: Long, dictionaryId: Long): Boolean =
        profileDictionaryDao.contains(profileId, dictionaryId)
}

/** How many redirects in a row an MDict link may take to reach an entry. */
private const val MAX_REDIRECTS = 4

/** Most results a search returns. */
const val SEARCH_LIMIT = 100

/** U+10FFFF, the highest code point: `query + this` is above every string starting with query. */
private const val MAX_CODE_POINT = "\uDBFF\uDFFF"

/**
 * A full-text expression that matches definitions containing words starting with each word of
 * [query], or null when the query has no words to match (or is a single letter, which would
 * match most definitions).
 */
internal fun definitionMatch(query: String): String? {
    val words = query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    if (words.isEmpty() || words.sumOf { it.length } < 2) return null
    return words.joinToString(" ") { "\"$it*\"" }
}
