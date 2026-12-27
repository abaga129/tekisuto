package com.abaga129.tekisuto.ui.anki

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abaga129.tekisuto.anki.AnkiConfig
import com.abaga129.tekisuto.anki.AnkiFieldMapping
import com.abaga129.tekisuto.anki.AnkiNote
import com.abaga129.tekisuto.anki.AnkiRepository
import com.abaga129.tekisuto.data.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AnkiConfigState(
    val installed: Boolean = false,
    val hasPermission: Boolean = false,
    val profileName: String = "",
    val decks: Map<Long, String> = emptyMap(),
    val models: Map<Long, String> = emptyMap(),
    val fields: List<String> = emptyList(),
    val config: AnkiConfig = AnkiConfig(0, 0, AnkiFieldMapping()),
)

/** Deck, note type and field mapping for the active profile. */
@HiltViewModel
class AnkiConfigViewModel @Inject constructor(
    private val anki: AnkiRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AnkiConfigState())
    val state: StateFlow<AnkiConfigState> = _state.asStateFlow()

    private val _messages = Channel<AnkiRepository.ExportResult>(Channel.BUFFERED)
    val exportResults = _messages.receiveAsFlow()

    /** Reloads everything; call after the permission is granted. */
    fun load() = viewModelScope.launch {
        val config = anki.config()
        val ready = anki.isInstalled && anki.hasPermission
        _state.value = AnkiConfigState(
            installed = anki.isInstalled,
            hasPermission = anki.hasPermission,
            profileName = profiles.requireActive().name,
            decks = if (ready) anki.decks() else emptyMap(),
            models = if (ready) anki.models() else emptyMap(),
            fields = if (ready && config.modelId != 0L) anki.fields(config.modelId) else emptyList(),
            config = config,
        )
    }

    fun selectModel(modelId: Long) = viewModelScope.launch {
        if (modelId == state.value.config.modelId) return@launch
        val fields = anki.fields(modelId)
        _state.update { it.copy(fields = fields, config = it.config.copy(modelId = modelId, fields = AnkiFieldMapping())) }
    }

    fun save(config: AnkiConfig) = viewModelScope.launch {
        anki.saveConfig(config)
        _state.update { it.copy(config = config) }
    }

    fun reset() = viewModelScope.launch {
        anki.resetConfig()
        load()
    }

    /** Saves [config] and adds a sample card. */
    fun test(config: AnkiConfig) = viewModelScope.launch {
        anki.saveConfig(config)
        _messages.send(
            anki.export(
                AnkiNote(
                    word = "テスト",
                    reading = "てすと",
                    definition = "test (sample card from Tekisuto)",
                    partOfSpeech = "n",
                    context = "これはテストです。",
                    translation = "This is a test.",
                ),
            ),
        )
    }
}
