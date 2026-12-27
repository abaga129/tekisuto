package com.abaga129.tekisuto.ui.anki

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.anki.AnkiConfig
import com.abaga129.tekisuto.anki.AnkiFieldMapping
import com.abaga129.tekisuto.anki.AnkiRepository
import com.abaga129.tekisuto.databinding.ActivityAnkiDroidConfigBinding
import com.abaga129.tekisuto.ui.BaseActivity
import com.abaga129.tekisuto.ui.common.showExportResult
import dagger.hilt.android.AndroidEntryPoint

/** Chooses the AnkiDroid deck, note type and field for each exported value. */
@AndroidEntryPoint
class AnkiDroidConfigActivity : BaseActivity() {

    private val viewModel: AnkiConfigViewModel by viewModels()
    private lateinit var binding: ActivityAnkiDroidConfigBinding
    private var shown: AnkiConfigState? = null

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.load() }

    /** The field spinners, in the order of [AnkiFieldMapping]'s properties. */
    private val fieldSpinners: List<Spinner>
        get() = with(binding) {
            listOf(
                wordFieldSpinner, readingFieldSpinner, definitionFieldSpinner, screenshotFieldSpinner,
                contextFieldSpinner, partOfSpeechFieldSpinner, translationFieldSpinner, audioFieldSpinner,
                pitchAccentFieldSpinner,
            )
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAnkiDroidConfigBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars()
        showUpButton(getString(R.string.anki_config_title))

        binding.modelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                shown?.models?.keys?.elementAtOrNull(position - 1)?.let(viewModel::selectModel)
            }

            override fun onNothingSelected(parent: AdapterView<*>) = Unit
        }
        binding.saveConfigButton.setOnClickListener {
            readForm()?.let {
                viewModel.save(it)
                Toast.makeText(this, R.string.config_saved, Toast.LENGTH_SHORT).show()
            }
        }
        binding.testAnkiButton.setOnClickListener { readForm()?.let(viewModel::test) }
        binding.importAnkiPackageButton.setOnClickListener { startActivity(Intent(this, AnkiPackageImportActivity::class.java)) }

        viewModel.state.collectWhileStarted(::render)
        viewModel.exportResults.collectWhileStarted { showExportResult(it, permission) }
        viewModel.load()
    }

    private fun render(state: AnkiConfigState) {
        val previous = shown
        shown = state
        supportActionBar?.subtitle = state.profileName
        binding.ankiStatusText.setText(if (state.installed) R.string.anki_status_available else R.string.anki_status_unavailable)
        binding.ankiStatusText.setTextColor(getColor(if (state.installed) R.color.status_enabled else R.color.status_disabled))

        val ready = state.installed && state.hasPermission
        (listOf(binding.deckSpinner, binding.modelSpinner) + fieldSpinners).forEach { it.isEnabled = ready }
        binding.saveConfigButton.isEnabled = ready
        binding.testAnkiButton.isEnabled = ready
        if (state.installed && !state.hasPermission && previous == null) permission.launch(AnkiRepository.PERMISSION)

        // Only touch a spinner when its choices change, so the user's unsaved picks survive.
        if (state.decks != previous?.decks) {
            setChoices(binding.deckSpinner, R.string.select_deck, state.decks.values.toList())
            binding.deckSpinner.setSelection(state.decks.keys.indexOf(state.config.deckId) + 1)
        }
        if (state.models != previous?.models) {
            setChoices(binding.modelSpinner, R.string.select_model, state.models.values.toList())
            binding.modelSpinner.setSelection(state.models.keys.indexOf(state.config.modelId) + 1)
        }
        if (state.fields != previous?.fields) {
            val mapping = state.config.fields
            listOf(
                mapping.word, mapping.reading, mapping.definition, mapping.screenshot, mapping.context,
                mapping.partOfSpeech, mapping.translation, mapping.audio, mapping.pitchAccent,
            ).zip(fieldSpinners).forEach { (index, spinner) ->
                setChoices(spinner, R.string.select_field, state.fields)
                spinner.setSelection(if (index in state.fields.indices) index + 1 else 0)
            }
        }
    }

    /** Reads the form, or shows what's missing and returns null. Spinner item 0 is "Select…". */
    private fun readForm(): AnkiConfig? {
        val state = shown ?: return null
        val deck = state.decks.keys.elementAtOrNull(binding.deckSpinner.selectedItemPosition - 1)
        val model = state.models.keys.elementAtOrNull(binding.modelSpinner.selectedItemPosition - 1)
        val f = fieldSpinners.map { it.selectedItemPosition - 1 }
        val error = when {
            deck == null -> R.string.select_deck_error
            model == null -> R.string.select_model_error
            f[0] < 0 -> R.string.word_field_required
            f[2] < 0 -> R.string.definition_field_required
            else -> null
        }
        if (error != null) {
            Toast.makeText(this, error, Toast.LENGTH_SHORT).show()
            return null
        }
        return AnkiConfig(deck!!, model!!, AnkiFieldMapping(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7], f[8]))
    }

    private fun setChoices(spinner: Spinner, prompt: Int, choices: List<String>) {
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, listOf(getString(prompt)) + choices).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.anki_config_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.action_reset_anki_config) return super.onOptionsItemSelected(item)
        AlertDialog.Builder(this)
            .setTitle(R.string.reset_anki_config)
            .setMessage(R.string.reset_anki_config_confirm)
            .setPositiveButton(R.string.ok) { _, _ ->
                viewModel.reset()
                Toast.makeText(this, R.string.reset_anki_config_done, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        return true
    }
}
