package com.abaga129.tekisuto.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abaga129.tekisuto.data.prefs.AppSettings
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.service.ServiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MainUiState(
    val serviceRunning: Boolean = false,
    val profileName: String? = null,
    val entryCount: Int = 0,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    serviceState: ServiceState,
    profiles: ProfileRepository,
    dictionaries: DictionaryRepository,
    private val settings: AppSettings,
) : ViewModel() {

    val state: StateFlow<MainUiState> = combine(
        serviceState.isConnected,
        profiles.activeProfile,
        dictionaries.dictionaries.map { list -> list.sumOf { it.entryCount } },
    ) { running, profile, entries -> MainUiState(running, profile?.name, entries) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    init {
        viewModelScope.launch { profiles.requireActive() }
    }

    /** Brings the floating button back after "Exit Tekisuto". */
    fun showFloatingButton() {
        settings.floatingButtonVisible = true
    }
}
