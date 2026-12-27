package com.abaga129.tekisuto.ui.dictionary

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.ActivityDictionaryBrowserBinding
import com.abaga129.tekisuto.ui.BaseActivity
import com.abaga129.tekisuto.ui.adapter.DictionaryMatchAdapter
import com.abaga129.tekisuto.ui.common.registerAnkiPermission
import com.abaga129.tekisuto.ui.common.showExportResult
import com.abaga129.tekisuto.ui.common.showSpeechResult
import dagger.hilt.android.AndroidEntryPoint

/** Searches the active profile's dictionaries. */
@AndroidEntryPoint
class DictionaryBrowserActivity : BaseActivity() {

    private val viewModel: DictionaryBrowserViewModel by viewModels()
    private val ankiPermission = registerAnkiPermission()
    private val adapter = DictionaryMatchAdapter(
        onExportToAnki = { viewModel.export(it) },
        onPlayAudio = { viewModel.speak(it) },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityDictionaryBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars()
        showUpButton(getString(R.string.dictionary_browser_title))

        binding.dictionaryRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.dictionaryRecyclerView.adapter = adapter
        binding.searchEditText.doAfterTextChanged { text ->
            binding.clearSearchButton.isVisible = !text.isNullOrEmpty()
            viewModel.search(text?.toString().orEmpty())
        }
        binding.clearSearchButton.setOnClickListener { binding.searchEditText.setText("") }

        viewModel.state.collectWhileStarted { state ->
            adapter.audioEnabled = state.audioEnabled
            adapter.submitList(state.matches)
            binding.loadingProgressBar.isVisible = state.isLoading
            binding.noResultsTextView.isVisible = !state.isLoading && state.matches.isEmpty()
            binding.dictionaryStats.text = if (state.frequencyCount > 0) {
                getString(R.string.dictionary_stats_with_frequency, state.entryCount, state.frequencyCount)
            } else {
                getString(R.string.dictionary_stats, state.entryCount)
            }
        }
        viewModel.events.collectWhileStarted { event ->
            when (event) {
                is BrowserEvent.Exported -> showExportResult(event.result, ankiPermission)
                is BrowserEvent.Speech -> showSpeechResult(event.result)
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.dictionary_browser_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.action_clear_dictionary) return super.onOptionsItemSelected(item)
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_dictionary)
            .setMessage(R.string.clear_dictionary_message)
            .setPositiveButton(android.R.string.ok) { _, _ -> viewModel.deleteAllDictionaries() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        return true
    }
}
