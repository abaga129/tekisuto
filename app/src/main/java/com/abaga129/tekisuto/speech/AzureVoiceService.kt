package com.abaga129.tekisuto.speech

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.abaga129.tekisuto.data.repository.ProfileRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Lists the voices Azure offers for the active profile's key and region (cached for a day). */
@Singleton
class AzureVoiceService @Inject constructor(
    @ApplicationContext context: Context,
    private val profiles: ProfileRepository,
) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    suspend fun getVoices(): List<AzureVoiceInfo> = withContext(Dispatchers.IO) {
        readCache()?.let { return@withContext it }
        val profile = profiles.requireActive()
        if (profile.azureSpeechKey.isBlank()) return@withContext emptyList()

        runCatching {
            val url = URL("https://${profile.azureSpeechRegion}.tts.speech.microsoft.com/cognitiveservices/voices/list")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                setRequestProperty("Ocp-Apim-Subscription-Key", profile.azureSpeechKey)
                connectTimeout = 10_000
                readTimeout = 15_000
            }
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching emptyList()
                val voices = parse(connection.inputStream.bufferedReader().readText())
                writeCache(voices)
                voices
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    fun clearCache() = prefs.edit { remove(CACHE_KEY).remove(CACHE_TIME_KEY) }

    private fun readCache(): List<AzureVoiceInfo>? {
        val age = System.currentTimeMillis() - prefs.getLong(CACHE_TIME_KEY, 0)
        if (age > TimeUnit.HOURS.toMillis(CACHE_HOURS)) return null
        val json = prefs.getString(CACHE_KEY, null) ?: return null
        return runCatching { parse(json) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun writeCache(voices: List<AzureVoiceInfo>) {
        val array = JSONArray()
        voices.forEach { voice ->
            array.put(
                JSONObject()
                    .put("Name", voice.name)
                    .put("DisplayName", voice.displayName)
                    .put("LocalName", voice.localName)
                    .put("ShortName", voice.shortName)
                    .put("Gender", voice.gender)
                    .put("Locale", voice.locale)
                    .put("VoiceType", voice.voiceType)
                    .put("Status", voice.status)
                    .apply { voice.wordsPerMinute?.let { put("WordsPerMinute", it) } },
            )
        }
        prefs.edit {
            putString(CACHE_KEY, array.toString())
            putLong(CACHE_TIME_KEY, System.currentTimeMillis())
        }
    }

    /** Parses Azure's voices/list response (the cache uses the same shape). */
    private fun parse(json: String): List<AzureVoiceInfo> {
        val array = JSONArray(json)
        return List(array.length()) { i ->
            val voice = array.getJSONObject(i)
            AzureVoiceInfo(
                name = voice.getString("Name"),
                displayName = voice.getString("DisplayName"),
                localName = voice.getString("LocalName"),
                shortName = voice.getString("ShortName"),
                gender = voice.getString("Gender"),
                locale = voice.getString("Locale"),
                voiceType = voice.getString("VoiceType"),
                status = voice.optString("Status", "GA"),
                wordsPerMinute = if (voice.has("WordsPerMinute")) voice.getInt("WordsPerMinute") else null,
            )
        }
    }

    private companion object {
        const val CACHE_HOURS = 24L
        // A new key, since the old cache used a different JSON shape.
        const val CACHE_KEY = "azure_voices_cache_v2"
        const val CACHE_TIME_KEY = "azure_voices_cache_v2_timestamp"
    }
}
