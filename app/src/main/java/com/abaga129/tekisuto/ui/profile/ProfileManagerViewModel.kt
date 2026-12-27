package com.abaga129.tekisuto.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileListState(val profiles: List<ProfileEntity> = emptyList(), val activeId: Long? = null)

@HiltViewModel
class ProfileManagerViewModel @Inject constructor(
    private val profiles: ProfileRepository,
) : ViewModel() {

    val state: StateFlow<ProfileListState> =
        combine(profiles.profiles, profiles.activeProfile) { list, active -> ProfileListState(list, active?.id) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileListState())

    /** New profiles start with the active profile's settings and dictionaries. */
    fun create(name: String, makeActive: Boolean) = viewModelScope.launch {
        val id = profiles.create(name, copySettingsFrom = profiles.requireActive())
        if (makeActive) profiles.setActive(id)
    }

    fun rename(profile: ProfileEntity, name: String) = viewModelScope.launch { profiles.rename(profile.id, name) }

    fun activate(profile: ProfileEntity) = viewModelScope.launch { profiles.setActive(profile.id) }

    fun delete(profile: ProfileEntity) = viewModelScope.launch { profiles.delete(profile.id) }
}
