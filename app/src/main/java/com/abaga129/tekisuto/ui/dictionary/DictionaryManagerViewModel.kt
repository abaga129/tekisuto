package com.abaga129.tekisuto.ui.dictionary

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.dictionary.DictionaryImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DictionaryItem(val dictionary: DictionaryMetadataEntity, val inProfile: Boolean)

data class DictionaryManagerState(
    val items: List<DictionaryItem> = emptyList(),
    val profileName: String? = null,
    /** 0–100 while importing, null otherwise. */
    val importProgress: Int? = null,
)

sealed interface DictionaryManagerEvent {
    data class Imported(val summary: DictionaryImporter.Summary) : DictionaryManagerEvent
    data class Failed(val message: String) : DictionaryManagerEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DictionaryManagerViewModel @Inject constructor(
    private val dictionaries: DictionaryRepository,
    private val profiles: ProfileRepository,
    private val importer: DictionaryImporter,
) : ViewModel() {

    private val importProgress = MutableStateFlow<Int?>(null)
    /** Bumped when profile membership changes, since that table isn't observed. */
    private val membershipChanged = MutableStateFlow(0)

    private val _events = Channel<DictionaryManagerEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val state: StateFlow<DictionaryManagerState> = combine(
        dictionaries.dictionaries,
        profiles.activeProfile.filterNotNull(),
        importProgress,
        membershipChanged,
    ) { all, profile, progress, _ -> Triple(all, profile, progress) }
        .mapLatest { (all, profile, progress) ->
            val inProfile = dictionaries.dictionariesForProfile(profile.id).mapTo(HashSet()) { it.id }
            DictionaryManagerState(all.map { DictionaryItem(it, it.id in inProfile) }, profile.name, progress)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DictionaryManagerState())

    init {
        viewModelScope.launch { profiles.requireActive() }
    }

    /** Imports a dictionary (Yomitan, MDict, StarDict or Kobo) and adds it to the active profile. */
    fun import(uri: Uri) {
        if (importProgress.value != null) return
        viewModelScope.launch {
            importProgress.value = 0
            runCatching { importer.import(uri, profiles.requireActive().id) { importProgress.value = it } }
                .onSuccess { _events.send(DictionaryManagerEvent.Imported(it)) }
                .onFailure { _events.send(DictionaryManagerEvent.Failed(it.message ?: it.javaClass.simpleName)) }
            importProgress.value = null
        }
    }

    fun setInProfile(dictionary: DictionaryMetadataEntity, inProfile: Boolean) = viewModelScope.launch {
        val profileId = profiles.requireActive().id
        if (inProfile) dictionaries.addToProfile(profileId, dictionary.id) else dictionaries.removeFromProfile(profileId, dictionary.id)
        membershipChanged.value++
    }

    /** Moves the dictionary at [from] by [offset] places (-1 = up). */
    fun move(from: Int, offset: Int) = viewModelScope.launch {
        val ids = state.value.items.map { it.dictionary.id }.toMutableList()
        val to = from + offset
        if (from !in ids.indices || to !in ids.indices) return@launch
        ids.add(to, ids.removeAt(from))
        dictionaries.reorder(ids)
    }

    fun delete(dictionary: DictionaryMetadataEntity) = viewModelScope.launch { dictionaries.deleteDictionary(dictionary.id) }
}
