package com.abaga129.tekisuto.ui.main

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.core.view.GravityCompat
import androidx.core.view.isVisible
import androidx.drawerlayout.widget.DrawerLayout
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.databinding.ActivityMainBinding
import com.abaga129.tekisuto.ui.BaseActivity
import com.abaga129.tekisuto.ui.anki.AnkiDroidConfigActivity
import com.abaga129.tekisuto.ui.dictionary.DictionaryBrowserActivity
import com.abaga129.tekisuto.ui.dictionary.DictionaryManagerActivity
import com.abaga129.tekisuto.ui.profile.ProfileManagerActivity
import com.abaga129.tekisuto.ui.settings.SettingsActivity
import dagger.hilt.android.AndroidEntryPoint

/**
 * Home screen: service status, active profile and dictionary size. Every feature is reached
 * from the navigation drawer (hamburger menu) or the same items in the overflow menu.
 */
@AndroidEntryPoint
class MainActivity : BaseActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var binding: ActivityMainBinding
    private var serviceRunning = false

    private val closeDrawerOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = binding.drawerLayout.closeDrawer(GravityCompat.START)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars()
        setSupportActionBar(binding.toolbar)

        val toggle = ActionBarDrawerToggle(
            this, binding.drawerLayout, binding.toolbar,
            R.string.navigation_drawer_open, R.string.navigation_drawer_close,
        )
        binding.drawerLayout.addDrawerListener(toggle)
        binding.drawerLayout.addDrawerListener(
            object : DrawerLayout.SimpleDrawerListener() {
                override fun onDrawerOpened(drawerView: View) {
                    closeDrawerOnBack.isEnabled = true
                }

                override fun onDrawerClosed(drawerView: View) {
                    closeDrawerOnBack.isEnabled = false
                }
            },
        )
        toggle.syncState()
        onBackPressedDispatcher.addCallback(this, closeDrawerOnBack)

        binding.navView.setNavigationItemSelectedListener { item ->
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            navigate(item.itemId)
        }

        viewModel.state.collectWhileStarted(::render)
    }

    private fun render(state: MainUiState) {
        serviceRunning = state.serviceRunning
        binding.statusTextView.setText(if (state.serviceRunning) R.string.service_enabled else R.string.service_disabled)
        binding.statusTextView.setTextColor(getColor(if (state.serviceRunning) R.color.status_enabled else R.color.status_disabled))
        binding.navView.menu.findItem(R.id.nav_show_floating_button)?.isEnabled = state.serviceRunning
        binding.currentProfileText.isVisible = state.profileName != null
        binding.currentProfileText.text = state.profileName?.let { getString(R.string.current_profile, it) }
        binding.dictionaryInfoTextView.isVisible = state.entryCount > 0
        binding.dictionaryInfoTextView.text = getString(R.string.dictionary_entries_count, state.entryCount)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_show_floating_button)?.isEnabled = serviceRunning
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = navigate(item.itemId) || super.onOptionsItemSelected(item)

    /** Handles a drawer or overflow menu item. Both menus offer the same destinations. */
    private fun navigate(itemId: Int): Boolean {
        when (itemId) {
            R.id.nav_accessibility_settings, R.id.action_accessibility_settings ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            R.id.nav_manage_dictionaries, R.id.action_manage_dictionaries -> open(DictionaryManagerActivity::class.java)
            R.id.nav_browse_dictionary, R.id.action_browse_dictionary -> open(DictionaryBrowserActivity::class.java)
            R.id.nav_ocr_settings, R.id.action_ocr_settings -> open(SettingsActivity::class.java)
            R.id.nav_configure_anki, R.id.action_configure_anki -> open(AnkiDroidConfigActivity::class.java)
            R.id.nav_manage_profiles, R.id.action_manage_profiles -> open(ProfileManagerActivity::class.java)
            R.id.nav_show_floating_button, R.id.action_show_floating_button -> showFloatingButton()
            else -> return false
        }
        return true
    }

    private fun showFloatingButton() {
        if (!serviceRunning) {
            Toast.makeText(this, R.string.enable_service_first, Toast.LENGTH_LONG).show()
            return
        }
        viewModel.showFloatingButton()
        Toast.makeText(this, R.string.floating_button_shown, Toast.LENGTH_SHORT).show()
    }

    private fun open(activity: Class<*>) = startActivity(Intent(this, activity))
}
