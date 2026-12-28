package com.abaga129.tekisuto.service.overlay

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.WindowManager
import android.widget.Toast
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.anki.AnkiRepository.ExportResult
import com.abaga129.tekisuto.anki.ExportToAnki
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.dictionary.DictionaryLookup
import com.abaga129.tekisuto.dictionary.DictionaryMatch
import com.abaga129.tekisuto.service.ScreenshotStore
import com.abaga129.tekisuto.speech.SpeechService
import com.abaga129.tekisuto.translation.ScreenReader
import com.abaga129.tekisuto.translation.ScreenScan
import com.abaga129.tekisuto.translation.ScreenTranslation
import com.abaga129.tekisuto.translation.ScreenTranslator
import com.abaga129.tekisuto.ui.anki.AnkiDroidConfigActivity
import com.abaga129.tekisuto.ui.lookup.LookupActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Runs one screen overlay session: reads the screenshot, then looks up words as they're
 * tapped. "Translate all" and sentence translations are only computed when asked for.
 * Create one per screenshot; [close] ends the session.
 */
class ScreenOverlayController @Inject constructor(
    private val reader: ScreenReader,
    private val translator: ScreenTranslator,
    private val lookup: DictionaryLookup,
    private val profiles: ProfileRepository,
    private val exportToAnki: ExportToAnki,
    private val speech: SpeechService,
    private val screenshots: ScreenshotStore,
) : ScreenOverlay.Listener {

    private lateinit var context: Context
    private lateinit var overlay: ScreenOverlay
    private lateinit var bitmap: Bitmap
    private lateinit var onClosed: () -> Unit
    private val scope: CoroutineScope = MainScope()

    private var scan: ScreenScan? = null
    private var card: ScreenOverlay.WordCard? = null
    private var translation: ScreenTranslation? = null
    private var screenshotFile: File? = null
    private var wordJob: Job? = null
    private var translationJob: Job? = null
    private var closed = false

    /** Shows [screenshot] in an overlay and starts reading it. [onClosed] runs once it's gone. */
    fun open(context: Context, windowManager: WindowManager, screenshot: Bitmap, onClosed: () -> Unit) {
        this.context = context
        this.bitmap = screenshot
        this.onClosed = onClosed
        overlay = ScreenOverlay(context, windowManager, this).also { it.show(screenshot) }
        scope.launch {
            try {
                scan = reader.read(screenshot).also(overlay::showScan)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                overlay.setStatus(context.getString(R.string.overlay_error, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun close() = onClose()

    override fun onClose() {
        if (!::overlay.isInitialized || closed) return
        closed = true
        scope.cancel()
        speech.stop()
        overlay.dismiss()
        onClosed()
    }

    override fun onWordTapped(index: Int) {
        wordJob?.cancel()
        val word = scan?.words?.getOrNull(index)
        if (word == null || index == card?.index) {
            card = null
            overlay.showWordCard(null)
            return
        }
        card = ScreenOverlay.WordCard(index, word).also(overlay::showWordCard)
        wordJob = scope.launch {
            val profile = profiles.requireActive()
            // Inflected words are looked up by dictionary form, falling back to the text as written.
            val matches = lookup.search(word.lookup, profile.id)
                .ifEmpty { if (word.lookup != word.text) lookup.search(word.text, profile.id) else emptyList() }
            update { it.copy(matches = matches, audioEnabled = profile.enableAudio) }
        }
    }

    override fun onTranslateSentence() {
        val current = card ?: return
        val scan = scan ?: return
        update { it.copy(translatingSentence = true) }
        scope.launch {
            val text = runCatching { translator.translateSentence(scan, current.word.blockIndex) }
                .getOrElse { context.getString(R.string.overlay_translation_failed, it.message ?: it.javaClass.simpleName) }
            update { if (it.index == current.index) it.copy(sentenceTranslation = text, translatingSentence = false) else it }
        }
    }

    override fun onTranslateAll(enabled: Boolean) {
        val scan = scan ?: return
        card = null
        wordJob?.cancel()
        overlay.setTranslationMode(enabled)
        if (!enabled) return
        translation?.let(overlay::showTranslation)
        if (translation?.isComplete == true || translationJob?.isActive == true) return
        translationJob = scope.launch {
            try {
                translator.translate(scan).collect { state ->
                    translation = state
                    overlay.showTranslation(state)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                overlay.setStatus(context.getString(R.string.overlay_translation_failed, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    override fun onOpenLookup() {
        val current = card ?: return
        openLookup(scan?.sentence(current.word.blockIndex).orEmpty())
    }

    override fun onLookUpBlock(index: Int) = openLookup(scan?.sentence(index).orEmpty())

    override fun onExport(match: DictionaryMatch) {
        val current = card ?: return
        scope.launch {
            val sentence = scan?.sentence(current.word.blockIndex)
            val result = exportToAnki(match, sentence, screenshot(), current.sentenceTranslation)
            when (result) {
                ExportResult.Added -> {
                    toast(R.string.export_success)
                    val refreshed = card?.matches?.let { lookup.refreshExported(it) }
                    update { it.copy(matches = refreshed ?: it.matches) }
                }
                ExportResult.AnkiNotInstalled -> toast(R.string.anki_status_unavailable)
                // Asking for the permission or choosing a deck needs a screen of the app.
                ExportResult.PermissionNeeded, ExportResult.NotConfigured -> {
                    toast(R.string.overlay_anki_setup)
                    startActivity(Intent(context, AnkiDroidConfigActivity::class.java))
                    onClose()
                }
                is ExportResult.Failed -> toast(context.getString(R.string.export_error, result.message))
            }
        }
    }

    override fun onSpeak(match: DictionaryMatch) {
        scope.launch {
            when (val result = speech.speak(match.entry.term, match.language)) {
                is SpeechService.Result.Success -> Unit
                SpeechService.Result.MissingApiKey -> toast(R.string.audio_generation_missing_api_key)
                is SpeechService.Result.Failure -> toast(result.message)
            }
        }
    }

    private fun update(change: (ScreenOverlay.WordCard) -> ScreenOverlay.WordCard) {
        card = card?.let(change)?.also(overlay::showWordCard)
    }

    private fun openLookup(text: String) {
        scope.launch {
            startActivity(LookupActivity.intent(context, screenshot(), text))
            onClose()
        }
    }

    /** The screenshot as a file, saved the first time it's needed (lookup or Anki export). */
    private suspend fun screenshot(): File = screenshotFile ?: screenshots.save(bitmap).also { screenshotFile = it }

    private fun startActivity(intent: Intent) = context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun toast(message: Int) = toast(context.getString(message))

    private fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
