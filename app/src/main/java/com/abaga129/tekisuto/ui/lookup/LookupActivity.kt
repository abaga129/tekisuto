package com.abaga129.tekisuto.ui.lookup

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.ActivityLookupBinding
import com.abaga129.tekisuto.text.Word
import com.abaga129.tekisuto.ui.BaseActivity
import com.abaga129.tekisuto.ui.adapter.DictionaryMatchAdapter
import com.abaga129.tekisuto.ui.adapter.DictionaryMatchItemDecoration
import com.abaga129.tekisuto.ui.common.registerAnkiPermission
import com.abaga129.tekisuto.ui.common.showExportResult
import com.abaga129.tekisuto.ui.common.showSpeechResult
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import java.io.File

/** Shows scanned text as tappable words and looks them up in the profile's dictionaries. */
@AndroidEntryPoint
class LookupActivity : BaseActivity() {

    private val viewModel: LookupViewModel by viewModels()
    private lateinit var binding: ActivityLookupBinding
    private val ankiPermission = registerAnkiPermission()
    private val adapter = DictionaryMatchAdapter(
        onExportToAnki = { viewModel.export(it) },
        onPlayAudio = { viewModel.speak(it) },
    )
    private var shownWords: List<Word>? = null
    private var shownScreenshot: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLookupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars(binding.lookupRoot)
        showUpButton(getString(R.string.ocr_result_title))

        binding.matches.layoutManager = LinearLayoutManager(this)
        binding.matches.adapter = adapter
        binding.matches.addItemDecoration(DictionaryMatchItemDecoration(resources.getDimensionPixelSize(R.dimen.dictionary_item_spacing)))
        binding.search.setOnEditorActionListener { view, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                search(view.text.toString())
                true
            } else {
                false
            }
        }
        binding.searchLayout.setEndIconOnClickListener { search(binding.search.text.toString()) }

        viewModel.state.collectWhileStarted(::render)
        viewModel.events.collectWhileStarted { event ->
            when (event) {
                is LookupEvent.Exported -> showExportResult(event.result, ankiPermission)
                is LookupEvent.Speech -> showSpeechResult(event.result)
            }
        }
    }

    private fun render(state: LookupUiState) {
        if (state.screenshot != shownScreenshot) {
            shownScreenshot = state.screenshot
            binding.screenshot.setImageBitmap(state.screenshot?.let { BitmapFactory.decodeFile(it.absolutePath) })
        }
        binding.status.isVisible = state.isRecognizing || state.error != null || (state.text.isBlank() && !state.isRecognizing)
        binding.status.text = when {
            state.isRecognizing -> getString(R.string.overlay_recognizing)
            state.error != null -> state.error
            else -> getString(R.string.no_text_found)
        }
        if (state.words != shownWords) {
            shownWords = state.words
            showWords(state.words)
        }
        binding.hint.isVisible = state.words.isNotEmpty()
        binding.translationCard.isVisible = state.translation != null
        binding.translation.text = state.translation

        binding.searching.isVisible = state.isSearching
        binding.noMatches.isVisible = !state.isSearching && state.query.isNotEmpty() && state.matches.isEmpty()
        adapter.audioEnabled = state.audioEnabled
        adapter.submitList(state.matches)
    }

    private fun showWords(words: List<Word>) {
        binding.words.removeAllViews()
        words.forEach { word ->
            binding.words.addView(
                Chip(this).apply {
                    text = word.surface
                    setOnClickListener {
                        binding.search.setText(word.lookup)
                        search(word.lookup)
                    }
                },
            )
        }
    }

    private fun search(query: String) {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(binding.search.windowToken, 0)
        viewModel.search(query)
    }

    companion object {
        const val EXTRA_SCREENSHOT = "screenshot"
        const val EXTRA_TEXT = "text"

        /** @param text text already recognized in [screenshot]; when null the screen runs OCR itself. */
        fun intent(context: Context, screenshot: File, text: String? = null): Intent =
            Intent(context, LookupActivity::class.java)
                .putExtra(EXTRA_SCREENSHOT, screenshot.absolutePath)
                .putExtra(EXTRA_TEXT, text)
    }
}
