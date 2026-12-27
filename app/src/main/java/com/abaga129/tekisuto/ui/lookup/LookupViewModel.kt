package com.abaga129.tekisuto.ui.lookup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abaga129.tekisuto.anki.AnkiRepository.ExportResult
import com.abaga129.tekisuto.anki.ExportToAnki
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.dictionary.DictionaryLookup
import com.abaga129.tekisuto.dictionary.DictionaryMatch
import com.abaga129.tekisuto.ocr.OcrService
import com.abaga129.tekisuto.speech.SpeechService
import com.abaga129.tekisuto.text.OcrLanguage
import com.abaga129.tekisuto.text.Word
import com.abaga129.tekisuto.text.WordSegmenter
import com.abaga129.tekisuto.translation.TextTranslator
import com.abaga129.tekisuto.ui.capture.decodeUpright
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class LookupUiState(
    val screenshot: File? = null,
    val isRecognizing: Boolean = false,
    val text: String = "",
    val words: List<Word> = emptyList(),
    val translation: String? = null,
    val query: String = "",
    val isSearching: Boolean = false,
    val matches: List<DictionaryMatch> = emptyList(),
    val audioEnabled: Boolean = true,
    val error: String? = null,
)

sealed interface LookupEvent {
    data class Exported(val result: ExportResult) : LookupEvent
    data class Speech(val result: SpeechService.Result) : LookupEvent
}

/**
 * Backs the lookup screen. Opened with a screenshot and, optionally, text already recognized
 * in it (from the translation overlay); otherwise it runs OCR on the screenshot itself.
 */
@HiltViewModel
class LookupViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val profiles: ProfileRepository,
    private val ocr: OcrService,
    private val segmenter: WordSegmenter,
    private val translator: TextTranslator,
    private val lookup: DictionaryLookup,
    private val exportToAnki: ExportToAnki,
    private val speech: SpeechService,
) : ViewModel() {

    private val _state = MutableStateFlow(LookupUiState())
    val state: StateFlow<LookupUiState> = _state.asStateFlow()

    private val _events = Channel<LookupEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var searchJob: Job? = null

    init {
        val screenshot = savedState.get<String>(LookupActivity.EXTRA_SCREENSHOT)?.let(::File)
        val text = savedState.get<String>(LookupActivity.EXTRA_TEXT)
        _state.update { it.copy(screenshot = screenshot) }
        viewModelScope.launch { load(screenshot, text) }
    }

    private suspend fun load(screenshot: File?, givenText: String?) {
        val profile = profiles.requireActive()
        val language = OcrLanguage.fromPref(profile.ocrLanguage)
        _state.update { it.copy(audioEnabled = profile.enableAudio) }

        val text = givenText ?: screenshot?.let { file ->
            _state.update { it.copy(isRecognizing = true) }
            runCatching {
                val bitmap = withContext(Dispatchers.IO) { decodeUpright(file) } ?: return@runCatching ""
                ocr.recognize(bitmap, profile).text
            }.onFailure { e -> _state.update { it.copy(error = e.message) } }.getOrDefault("")
        }.orEmpty()

        val words = withContext(Dispatchers.Default) { segmenter.segment(text, language.code) }
        _state.update { it.copy(isRecognizing = false, text = text, words = words.distinctBy { w -> w.lookup }) }

        if (profile.translateOcrText && text.isNotBlank()) {
            runCatching { translator.translate(text, profile.translateTargetLanguage, language.code) }
                .onSuccess { translation -> _state.update { it.copy(translation = translation) } }
        }
    }

    fun search(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        searchJob?.cancel()
        _state.update { it.copy(query = trimmed, isSearching = true) }
        searchJob = viewModelScope.launch {
            val matches = lookup.search(trimmed, profiles.requireActive().id)
            _state.update { it.copy(matches = matches, isSearching = false) }
        }
    }

    fun export(match: DictionaryMatch) {
        viewModelScope.launch {
            val current = state.value
            val result = exportToAnki(match, current.text, current.screenshot, current.translation)
            if (result == ExportResult.Added) {
                _state.update { it.copy(matches = lookup.refreshExported(it.matches)) }
            }
            _events.send(LookupEvent.Exported(result))
        }
    }

    fun speak(match: DictionaryMatch) {
        viewModelScope.launch {
            _events.send(LookupEvent.Speech(speech.speak(match.entry.term, match.language)))
        }
    }

    override fun onCleared() {
        speech.stop()
    }
}
