package com.abaga129.tekisuto.ui.settings

import android.content.SharedPreferences
import androidx.preference.PreferenceDataStore
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.repository.ProfileRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Backs the settings screen. Keys in [ProfileKeys] read from and write to the active profile;
 * every other key (pitch accent export, whitelist switch) is an app-wide SharedPreference.
 */
class ProfilePreferenceDataStore(
    private var profile: ProfileEntity,
    private val profiles: ProfileRepository,
    private val shared: SharedPreferences,
    private val scope: CoroutineScope,
) : PreferenceDataStore() {

    object ProfileKeys {
        const val OCR_SERVICE = "ocr_service"
        const val OCR_LANGUAGE = "ocr_language"
        const val TRANSLATE = "translate_ocr_text"
        const val TRANSLATE_TARGET = "translate_target_language"
        const val ENABLE_AUDIO = "enable_audio"
        const val AZURE_KEY = "azure_speech_key"
        const val AZURE_REGION = "azure_speech_region"
    }

    val current: ProfileEntity get() = profile

    override fun getString(key: String, defValue: String?): String? = when (key) {
        ProfileKeys.OCR_SERVICE -> profile.ocrService
        ProfileKeys.OCR_LANGUAGE -> profile.ocrLanguage
        ProfileKeys.TRANSLATE_TARGET -> profile.translateTargetLanguage
        ProfileKeys.AZURE_KEY -> profile.azureSpeechKey
        ProfileKeys.AZURE_REGION -> profile.azureSpeechRegion
        else -> shared.getString(key, defValue)
    }

    override fun putString(key: String, value: String?) {
        val v = value.orEmpty()
        when (key) {
            ProfileKeys.OCR_SERVICE -> save { it.copy(ocrService = v) }
            ProfileKeys.OCR_LANGUAGE -> save { it.copy(ocrLanguage = v) }
            ProfileKeys.TRANSLATE_TARGET -> save { it.copy(translateTargetLanguage = v) }
            ProfileKeys.AZURE_KEY -> save { it.copy(azureSpeechKey = v.trim()) }
            ProfileKeys.AZURE_REGION -> save { it.copy(azureSpeechRegion = v.trim()) }
            else -> shared.edit().putString(key, value).apply()
        }
    }

    override fun getBoolean(key: String, defValue: Boolean): Boolean = when (key) {
        ProfileKeys.TRANSLATE -> profile.translateOcrText
        ProfileKeys.ENABLE_AUDIO -> profile.enableAudio
        else -> shared.getBoolean(key, defValue)
    }

    override fun putBoolean(key: String, value: Boolean) {
        when (key) {
            ProfileKeys.TRANSLATE -> save { it.copy(translateOcrText = value) }
            ProfileKeys.ENABLE_AUDIO -> save { it.copy(enableAudio = value) }
            else -> shared.edit().putBoolean(key, value).apply()
        }
    }

    override fun getInt(key: String, defValue: Int) = shared.getInt(key, defValue)
    override fun putInt(key: String, value: Int) = shared.edit().putInt(key, value).apply()

    /** Stores the voice as "language:voice" for the current scan language. */
    fun setVoice(language: String, voice: String) = save { it.copy(voiceSelection = "$language:$voice") }

    private fun save(change: (ProfileEntity) -> ProfileEntity) {
        profile = change(profile)
        val updated = profile
        scope.launch { profiles.update(updated) }
    }
}
