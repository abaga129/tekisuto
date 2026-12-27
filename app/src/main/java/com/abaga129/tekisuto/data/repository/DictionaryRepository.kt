package com.abaga129.tekisuto.data.repository

import androidx.room.withTransaction
import com.abaga129.tekisuto.data.db.AppDatabase
import com.abaga129.tekisuto.data.db.dao.DictionaryDao
import com.abaga129.tekisuto.data.db.dao.DictionaryMetadataDao
import com.abaga129.tekisuto.data.db.dao.ProfileDictionaryDao
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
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

    /**
     * Finds entries containing [query], best matches first.
     *
     * @param profileId limit to this profile's dictionaries, or null for all
     * @param fast search term and reading only (indexed, max 50); otherwise definitions too
     */
    suspend fun search(
        query: String,
        profileId: Long? = null,
        fast: Boolean = false,
    ): List<DictionaryEntryEntity> {
        val exact = query.trim()
        if (exact.isEmpty()) return emptyList()
        val pattern = "%$exact%"
        return if (fast) {
            entryDao.fastSearch(pattern, exact, profileId)
        } else {
            entryDao.search(pattern, exact, profileId)
        }
    }

    /** Exact-term lookup for many terms at once (at most 100 terms and 100 results). */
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
