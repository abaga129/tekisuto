package com.abaga129.tekisuto.data.repository

import androidx.room.withTransaction
import com.abaga129.tekisuto.data.db.AppDatabase
import com.abaga129.tekisuto.data.db.dao.ProfileDao
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.prefs.AppSettings
import com.abaga129.tekisuto.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Settings profiles and which one is active. The active profile is the source of truth for
 * every per-profile setting: read [activeProfile] rather than copying values elsewhere.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ProfileRepository @Inject constructor(
    private val database: AppDatabase,
    private val dao: ProfileDao,
    private val dictionaries: DictionaryRepository,
    private val settings: AppSettings,
    @ApplicationScope scope: CoroutineScope,
) {
    private val ensureMutex = Mutex()

    val profiles: Flow<List<ProfileEntity>> = dao.observeAll()

    /** The active profile; null only until the first profile has been loaded or created. */
    val activeProfile: StateFlow<ProfileEntity?> =
        settings.observe(AppSettings.Keys.CURRENT_PROFILE_ID) { currentProfileId }
            .flatMapLatest { id -> dao.observe(id) }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** Returns the active profile, falling back to the default and creating one if needed. */
    suspend fun requireActive(): ProfileEntity = ensureMutex.withLock {
        dao.getById(settings.currentProfileId)?.let { return it }
        val profile = dao.getDefault() ?: dao.getAll().firstOrNull() ?: createDefault()
        settings.currentProfileId = profile.id
        profile
    }

    /** Waits for the active profile to be available (used by long-lived services). */
    suspend fun awaitActive(): ProfileEntity {
        requireActive()
        return activeProfile.filterNotNull().first()
    }

    suspend fun getAll(): List<ProfileEntity> = dao.getAll()

    suspend fun get(id: Long): ProfileEntity? = dao.getById(id)

    /** Makes [id] the active profile. It also becomes the default used if the active one is deleted. */
    suspend fun setActive(id: Long) {
        dao.updateLastUsedDate(id, Date())
        dao.makeOnlyDefault(id)
        settings.currentProfileId = id
    }

    /** Applies [change] to the active profile and saves it. */
    suspend fun updateActive(change: (ProfileEntity) -> ProfileEntity) {
        val current = requireActive()
        dao.update(change(current))
    }

    suspend fun update(profile: ProfileEntity) = dao.update(profile)

    /**
     * Creates a profile. When [copySettingsFrom] is given, the new profile starts with its
     * settings and dictionaries.
     */
    suspend fun create(name: String, copySettingsFrom: ProfileEntity? = null): Long =
        database.withTransaction {
            val base = copySettingsFrom ?: ProfileEntity(name = name)
            val id = dao.insert(base.copy(id = 0, name = name, isDefault = false, createdDate = Date(), lastUsedDate = Date()))
            if (copySettingsFrom != null) {
                val dictionaryIds = dictionaries.dictionariesForProfile(copySettingsFrom.id).map { it.id }
                dictionaries.addAllToProfile(id, dictionaryIds)
            }
            id
        }

    suspend fun rename(id: Long, name: String) {
        dao.getById(id)?.let { dao.update(it.copy(name = name)) }
    }

    /** Deletes a profile. If it was active, the default profile becomes active. */
    suspend fun delete(id: Long) {
        dao.delete(id)
        if (settings.currentProfileId == id) {
            settings.currentProfileId = AppSettings.NO_PROFILE
            requireActive()
        }
    }

    private suspend fun createDefault(): ProfileEntity {
        val id = dao.insert(ProfileEntity(name = DEFAULT_PROFILE_NAME, isDefault = true))
        val all = dictionaries.getAllDictionaries().map { it.id }
        dictionaries.addAllToProfile(id, all)
        return checkNotNull(dao.getById(id))
    }

    companion object {
        const val DEFAULT_PROFILE_NAME = "Default"
    }
}
