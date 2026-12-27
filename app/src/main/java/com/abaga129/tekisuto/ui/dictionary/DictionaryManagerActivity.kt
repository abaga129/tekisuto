package com.abaga129.tekisuto.ui.dictionary

import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.databinding.ActivityDictionaryManagerBinding
import com.abaga129.tekisuto.ui.BaseActivity
import dagger.hilt.android.AndroidEntryPoint

/** Imports, orders and deletes dictionaries, and picks which ones the active profile uses. */
@AndroidEntryPoint
class DictionaryManagerActivity : BaseActivity() {

    private val viewModel: DictionaryManagerViewModel by viewModels()
    private lateinit var binding: ActivityDictionaryManagerBinding

    private val pickDictionary = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::import)
    }

    private val adapter = DictionaryAdapter(
        onDelete = ::confirmDelete,
        onMove = { position, offset -> viewModel.move(position, offset) },
        onInProfileChanged = { dictionary, checked -> viewModel.setInProfile(dictionary, checked) },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDictionaryManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars()
        showUpButton(getString(R.string.dictionary_manager_title))

        binding.dictionariesRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.dictionariesRecyclerView.adapter = adapter
        binding.fabImportDictionary.setOnClickListener {
            pickDictionary.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
        }

        viewModel.state.collectWhileStarted { state ->
            supportActionBar?.subtitle = state.profileName?.let { getString(R.string.current_profile, it) }
            adapter.submitList(state.items)
            binding.emptyView.isVisible = state.items.isEmpty()
            binding.dictionariesRecyclerView.isVisible = state.items.isNotEmpty()
            binding.progressBar.isVisible = state.importProgress != null
            binding.progressBar.isIndeterminate = (state.importProgress ?: 0) == 0
            state.importProgress?.let { binding.progressBar.progress = it }
            binding.fabImportDictionary.isEnabled = state.importProgress == null
        }
        viewModel.events.collectWhileStarted { event ->
            val message = when (event) {
                is DictionaryManagerEvent.Imported ->
                    if (event.summary.isEmpty) getString(R.string.import_empty) else getString(R.string.import_success)
                is DictionaryManagerEvent.Failed -> getString(R.string.import_failed, event.message)
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmDelete(dictionary: DictionaryMetadataEntity) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_dictionary)
            .setMessage(R.string.delete_dictionary_confirm)
            .setPositiveButton(android.R.string.ok) { _, _ -> viewModel.delete(dictionary) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
