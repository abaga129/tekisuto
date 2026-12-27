package com.abaga129.tekisuto.ui.dictionary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abaga129.tekisuto.anki.AnkiRepository.ExportResult
import com.abaga129.tekisuto.anki.ExportToAnki
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.data.repository.WordFrequencyRepository
import com.abaga129.tekisuto.dictionary.DictionaryLookup
import com.abaga129.tekisuto.dictionary.DictionaryMatch
import com.abaga129.tekisuto.speech.SpeechService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BrowserState(
    val matches: List<DictionaryMatch> = emptyList(),
    val isLoading: Boolean = true,
    val query: String = "",
    val entryCount: Int = 0,
    val frequencyCount: Int = 0,
    val audioEnabled: Boolean = true,
)

sealed interface BrowserEvent {
    data class Exported(val result: ExportResult) : BrowserEvent
    data class Speech(val result: SpeechService.Result) : BrowserEvent
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class DictionaryBrowserViewModel @Inject constructor(
    private val lookup: DictionaryLookup,
    private val dictionaries: DictionaryRepository,
    private val frequencies: WordFrequencyRepository,
    private val profiles: ProfileRepository,
    private val exportToAnki: ExportToAnki,
    private val speech: SpeechService,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val refresh = MutableStateFlow(0)

    private val _events = Channel<BrowserEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val state: StateFlow<BrowserState> = combine(query.debounce(300), profiles.activeProfile.filterNotNull(), refresh) { q, profile, _ -> q to profile }
        .flatMapLatest { (q, profile) ->
            flow {
                emit(BrowserState(isLoading = true, query = q, audioEnabled = profile.enableAudio))
                val matches = if (q.isBlank()) {
                    lookup.recent(RECENT_LIMIT, profile.id)
                } else {
                    // Short queries are probably still being typed: use the fast, indexed search.
                    lookup.search(q, profile.id, fast = q.length <= 3)
                }
                val entryCount = dictionaries.dictionariesForProfile(profile.id).sumOf { dictionaries.entryCount(it.id) }
                emit(BrowserState(matches, false, q, entryCount, frequencies.count(), profile.enableAudio))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserState())

    fun search(text: String) {
        query.value = text.trim()
    }

    fun export(match: DictionaryMatch) = viewModelScope.launch {
        val result = exportToAnki(match)
        if (result == ExportResult.Added) refresh.value++
        _events.send(BrowserEvent.Exported(result))
    }

    fun speak(match: DictionaryMatch) = viewModelScope.launch {
        _events.send(BrowserEvent.Speech(speech.speak(match.entry.term, match.language)))
    }

    fun deleteAllDictionaries() = viewModelScope.launch {
        dictionaries.deleteAll()
        refresh.value++
    }

    override fun onCleared() = speech.stop()

    private companion object {
        const val RECENT_LIMIT = 100
    }
}
