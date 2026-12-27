package com.abaga129.tekisuto.ui.settings

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.di.ApplicationScope
import com.abaga129.tekisuto.speech.AzureVoiceService
import com.abaga129.tekisuto.speech.SpeechService
import com.abaga129.tekisuto.text.OcrLanguage
import com.abaga129.tekisuto.ui.dialog.VoiceSelectionDialog
import com.abaga129.tekisuto.ui.profile.ProfileManagerActivity
import com.abaga129.tekisuto.ui.settings.ProfilePreferenceDataStore.ProfileKeys
import com.abaga129.tekisuto.ui.whitelist.AppWhitelistActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Settings for the active profile (OCR, translation, audio) plus app-wide options.
 * Changes save straight into the profile, so there is no separate "save" step.
 */
@AndroidEntryPoint
class SettingsFragment : PreferenceFragmentCompat() {

    @Inject lateinit var profiles: ProfileRepository
    @Inject lateinit var voices: AzureVoiceService
    @Inject lateinit var speech: SpeechService
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    private lateinit var store: ProfilePreferenceDataStore

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val profile = checkNotNull(profiles.activeProfile.value) { "SettingsActivity loads the profile first" }
        store = ProfilePreferenceDataStore(profile, profiles, PreferenceManager.getDefaultSharedPreferences(requireContext()), appScope)
        preferenceManager.preferenceDataStore = store
        setPreferencesFromResource(R.xml.preferences, rootKey)

        findPreference<Preference>("current_profile_info")?.summary = getString(R.string.current_profile, profile.name)
        findPreference<Preference>("manage_profiles")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), ProfileManagerActivity::class.java))
            true
        }
        findPreference<Preference>("app_whitelist")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), AppWhitelistActivity::class.java))
            true
        }
        findPreference<EditTextPreference>(ProfileKeys.AZURE_KEY)?.setSummaryProvider { pref ->
            val key = (pref as EditTextPreference).text
            if (key.isNullOrBlank()) getString(R.string.azure_speech_key_summary) else "••••" + key.takeLast(4)
        }
        findPreference<Preference>("select_voice")?.let { pref ->
            updateVoiceSummary(pref)
            pref.setOnPreferenceClickListener {
                openVoiceDialog(pref)
                true
            }
        }

        // Switching profiles elsewhere (or creating the first one) reloads the screen.
        lifecycleScope.launch {
            profiles.activeProfile.filterNotNull().drop(1).collect { active ->
                if (active.id != store.current.id) {
                    parentFragmentManager.beginTransaction().replace(id, SettingsFragment()).commit()
                }
            }
        }
    }

    private fun openVoiceDialog(pref: Preference) {
        val language = OcrLanguage.fromPref(store.current.ocrLanguage).code
        VoiceSelectionDialog(
            requireContext(),
            voices,
            speech,
            SpeechService.voiceFor(store.current, language),
            language,
        ) { voice ->
            store.setVoice(language, voice)
            updateVoiceSummary(pref)
        }.show()
    }

    private fun updateVoiceSummary(pref: Preference) {
        val language = OcrLanguage.fromPref(store.current.ocrLanguage).code
        pref.summary = SpeechService.voiceFor(store.current, language)
    }
}
