package com.abaga129.tekisuto.ui.main

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.isVisible
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.ActivityMainBinding
import com.abaga129.tekisuto.ui.BaseActivity
import com.abaga129.tekisuto.ui.anki.AnkiDroidConfigActivity
import com.abaga129.tekisuto.ui.dictionary.DictionaryBrowserActivity
import com.abaga129.tekisuto.ui.dictionary.DictionaryManagerActivity
import com.abaga129.tekisuto.ui.profile.ProfileManagerActivity
import com.abaga129.tekisuto.ui.settings.SettingsActivity
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : BaseActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars()

        binding.settingsButton.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        binding.manageDictionariesButton.setOnClickListener { open(DictionaryManagerActivity::class.java) }
        binding.browseDictionaryButton.setOnClickListener { open(DictionaryBrowserActivity::class.java) }
        binding.ocrSettingsButton.setOnClickListener { open(SettingsActivity::class.java) }
        binding.configureAnkiButton.setOnClickListener { open(AnkiDroidConfigActivity::class.java) }
        binding.manageProfilesButton.setOnClickListener { open(ProfileManagerActivity::class.java) }
        binding.showFloatingButton.setOnClickListener {
            viewModel.showFloatingButton()
            Toast.makeText(this, R.string.floating_button_shown, Toast.LENGTH_SHORT).show()
        }

        viewModel.state.collectWhileStarted(::render)
    }

    private fun render(state: MainUiState) {
        binding.statusTextView.setText(if (state.serviceRunning) R.string.service_enabled else R.string.service_disabled)
        binding.statusTextView.setTextColor(getColor(if (state.serviceRunning) R.color.status_enabled else R.color.status_disabled))
        binding.showFloatingButton.isEnabled = state.serviceRunning
        binding.currentProfileText.isVisible = state.profileName != null
        binding.currentProfileText.text = state.profileName?.let { getString(R.string.current_profile, it) }
        binding.dictionaryInfoTextView.isVisible = state.entryCount > 0
        binding.dictionaryInfoTextView.text = getString(R.string.dictionary_entries_count, state.entryCount)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_ocr_settings -> {
            open(SettingsActivity::class.java)
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun open(activity: Class<*>) = startActivity(Intent(this, activity))
}
