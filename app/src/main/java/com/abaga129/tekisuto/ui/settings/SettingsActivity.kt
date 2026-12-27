package com.abaga129.tekisuto.ui.settings

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.ui.BaseActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SettingsActivity : BaseActivity() {

    @Inject lateinit var profiles: ProfileRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        padForSystemBars()
        showUpButton(getString(R.string.ocr_settings_title))

        if (savedInstanceState == null) {
            // The fragment reads the active profile while it inflates, so load it first.
            lifecycleScope.launch {
                profiles.requireActive()
                supportFragmentManager.beginTransaction().replace(R.id.settings_container, SettingsFragment()).commit()
            }
        }
    }
}
