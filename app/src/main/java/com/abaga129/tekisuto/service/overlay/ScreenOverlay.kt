package com.abaga129.tekisuto.service.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.OverlayScreenBinding
import com.abaga129.tekisuto.dictionary.DictionaryMatch
import com.abaga129.tekisuto.ocr.OcrWord
import com.abaga129.tekisuto.translation.ScreenScan
import com.abaga129.tekisuto.translation.ScreenTranslation
import com.abaga129.tekisuto.ui.adapter.DictionaryMatchAdapter
import com.abaga129.tekisuto.ui.adapter.DictionaryMatchItemDecoration
import java.util.Locale

/**
 * The full-screen window over a frozen screenshot. It covers the whole display (including
 * the system bars) so screenshot pixels line up with screen pixels.
 *
 * It only shows state; [ScreenOverlayController] decides what to show and handles [Listener]
 * calls. Back, the close button, or [dismiss] removes it.
 */
class ScreenOverlay(
    context: Context,
    private val windowManager: WindowManager,
    private val listener: Listener,
) {
    interface Listener {
        fun onClose()
        fun onWordTapped(index: Int)
        fun onTranslateAll(enabled: Boolean)
        fun onTranslateSentence()
        fun onOpenLookup()
        fun onLookUpBlock(index: Int)
        fun onExport(match: DictionaryMatch)
        fun onSpeak(match: DictionaryMatch)
    }

    /**
     * What the word card shows.
     *
     * @param matches null while the lookup is running
     * @param sentenceTranslation the translation of the word's sentence, once asked for
     */
    data class WordCard(
        val index: Int,
        val word: OcrWord,
        val matches: List<DictionaryMatch>? = null,
        val audioEnabled: Boolean = true,
        val sentenceTranslation: String? = null,
        val translatingSentence: Boolean = false,
    )

    private val themed = ContextThemeWrapper(context, R.style.Theme_Tekisuto)
    private val root = BackHandlingLayout(themed) { listener.onClose() }
    private val binding = OverlayScreenBinding.inflate(LayoutInflater.from(themed), root, true)
    private val canvas = ScreenOverlayView(themed)
    private val matches = DictionaryMatchAdapter(onExportToAnki = listener::onExport, onPlayAudio = listener::onSpeak)
    private var translation: ScreenTranslation? = null
    private var attached = false

    init {
        binding.overlayCanvas.addView(canvas)
        binding.overlayClose.setOnClickListener { listener.onClose() }
        binding.overlayMode.setOnClickListener { listener.onTranslateAll(canvas.mode == ScreenOverlayView.Mode.WORDS) }
        binding.overlayWordClose.setOnClickListener { listener.onWordTapped(-1) }
        binding.overlayTranslateSentence.setOnClickListener { listener.onTranslateSentence() }
        binding.overlayOpenLookup.setOnClickListener { listener.onOpenLookup() }
        binding.overlayMatches.layoutManager = LinearLayoutManager(themed)
        binding.overlayMatches.adapter = matches
        binding.overlayMatches.addItemDecoration(
            DictionaryMatchItemDecoration(themed.resources.getDimensionPixelSize(R.dimen.dictionary_item_spacing)),
        )
        canvas.onWordTapped = listener::onWordTapped
        canvas.onBlockTapped = ::selectBlock
    }

    fun show(screenshot: Bitmap) {
        canvas.setScreenshot(screenshot)
        setStatus(themed.getString(R.string.overlay_recognizing))
        binding.overlayLanguages.text = ""
        binding.overlayMode.isEnabled = false
        if (!attached) {
            windowManager.addView(root, layoutParams())
            attached = true
            root.requestFocus()
        }
    }

    fun showScan(scan: ScreenScan) {
        canvas.setWords(scan.words)
        binding.overlayLanguages.text = displayName(scan.language.code)
        binding.overlayMode.isEnabled = scan.ocr.blocks.isNotEmpty()
        if (canvas.mode == ScreenOverlayView.Mode.WORDS) {
            setStatus(themed.getString(if (scan.words.isEmpty()) R.string.overlay_no_words else R.string.overlay_word_hint))
        }
    }

    /** Switches between outlined words and the translated view. */
    fun setTranslationMode(enabled: Boolean) {
        canvas.mode = if (enabled) ScreenOverlayView.Mode.TRANSLATION else ScreenOverlayView.Mode.WORDS
        binding.overlayMode.setText(if (enabled) R.string.overlay_show_words else R.string.overlay_translate_all)
        showWordCard(null)
        selectBlock(-1)
        if (!enabled) setStatus(themed.getString(R.string.overlay_word_hint))
    }

    fun showTranslation(state: ScreenTranslation) {
        translation = state
        canvas.setTranslation(state)
        binding.overlayLanguages.text = themed.getString(
            R.string.overlay_languages,
            displayName(state.sourceLanguage.code),
            displayName(state.targetLanguage),
        )
        if (canvas.mode == ScreenOverlayView.Mode.TRANSLATION && !binding.overlayDetail.isVisible) {
            setStatus(themed.getString(if (state.isComplete) R.string.overlay_block_hint else R.string.overlay_translating))
        }
        if (canvas.selectedBlock >= 0) selectBlock(canvas.selectedBlock)
    }

    /** Shows [card] for a tapped word, or hides the card when null. */
    fun showWordCard(card: WordCard?) {
        canvas.selectedWord = card?.index ?: -1
        binding.overlayWordCard.isVisible = card != null
        binding.overlayStatus.isVisible = card == null && binding.overlayStatus.text.isNotEmpty()
        if (card == null) return

        val word = card.word
        binding.overlayWord.text = word.text
        binding.overlayWordBase.isVisible = word.lookup != word.text
        binding.overlayWordBase.text = themed.getString(R.string.overlay_base_form, word.lookup)
        val found = card.matches
        binding.overlayWordStatus.isVisible = found.isNullOrEmpty()
        binding.overlayWordStatus.setText(if (found == null) R.string.overlay_looking_up else R.string.overlay_no_entries)
        matches.audioEnabled = card.audioEnabled
        matches.submitList(found.orEmpty())
        binding.overlayMatches.isVisible = !found.isNullOrEmpty()
        binding.overlaySentenceTranslation.isVisible = card.sentenceTranslation != null || card.translatingSentence
        binding.overlaySentenceTranslation.text = card.sentenceTranslation ?: themed.getString(R.string.overlay_translating)
        binding.overlayTranslateSentence.isEnabled = card.sentenceTranslation == null && !card.translatingSentence
        placeCard(card.index)
    }

    fun setStatus(message: String?) {
        binding.overlayStatus.text = message
        binding.overlayStatus.isVisible = message != null && !binding.overlayWordCard.isVisible && !binding.overlayDetail.isVisible
    }

    fun dismiss() {
        if (attached) {
            runCatching { windowManager.removeView(root) }
            attached = false
        }
    }

    /** Keeps the card clear of the word: at the top when the word is in the lower half. */
    private fun placeCard(index: Int) {
        val wordCenter = canvas.wordBounds(index)?.centerY() ?: return
        val lower = wordCenter > root.height / 2
        binding.overlayWordCard.updateLayoutParams<FrameLayout.LayoutParams> {
            gravity = if (lower) Gravity.TOP else Gravity.BOTTOM
            topMargin = if (lower) binding.overlayToolbar.height else margin
        }
    }

    private val margin get() = (12 * themed.resources.displayMetrics.density).toInt()

    /** The "Translate all" view's card: a block's original text and translation. */
    private fun selectBlock(index: Int) {
        val block = translation?.blocks?.getOrNull(index)
        canvas.selectedBlock = if (block != null) index else -1
        binding.overlayDetail.isVisible = block != null
        binding.overlayStatus.isVisible = block == null && binding.overlayStatus.text.isNotEmpty()
        if (block == null) return

        val original = block.block.text
        binding.overlayDetailOriginal.text = original
        binding.overlayDetailTranslation.text = block.translation ?: themed.getString(R.string.overlay_translating)
        binding.overlayCopy.setOnClickListener {
            val clip = listOfNotNull(original, block.translation).joinToString("\n\n")
            themed.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Tekisuto", clip))
            Toast.makeText(themed, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
        }
        binding.overlayLookUp.setOnClickListener { listener.onLookUpBlock(index) }
    }

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // Focusable (no FLAG_NOT_FOCUSABLE) so the Back key reaches us.
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.OPAQUE,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }

    private fun displayName(code: String): String =
        Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault()).ifBlank { code }

    /** Root view that closes the overlay on Back. */
    private class BackHandlingLayout(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
        init {
            isFocusableInTouchMode = true
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) onBack()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }
}
