package com.abaga129.tekisuto.speech

import android.content.Context
import android.media.MediaPlayer
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.microsoft.cognitiveservices.speech.ResultReason
import com.microsoft.cognitiveservices.speech.SpeechConfig
import com.microsoft.cognitiveservices.speech.SpeechSynthesizer
import com.microsoft.cognitiveservices.speech.audio.AudioConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Text-to-speech through Azure AI Speech, using the active profile's key, region and voice. */
@Singleton
class SpeechService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileRepository,
) {
    sealed interface Result {
        data class Success(val file: File) : Result
        data object MissingApiKey : Result
        data class Failure(val message: String) : Result
    }

    private val cache = ConcurrentHashMap<String, File>()
    private var player: MediaPlayer? = null

    /** True when the active profile has an Azure key. */
    suspend fun isConfigured(): Boolean = profiles.requireActive().azureSpeechKey.isNotBlank()

    /**
     * Synthesizes [text] to a WAV file.
     *
     * @param language BCP-47 code of [text], used to pick a voice
     * @param voice an explicit Azure voice name, overriding the profile's choice
     */
    suspend fun synthesize(text: String, language: String, voice: String? = null): Result {
        if (text.isBlank()) return Result.Failure("Nothing to speak")
        val profile = profiles.requireActive()
        if (profile.azureSpeechKey.isBlank()) return Result.MissingApiKey

        val voiceName = voice ?: voiceFor(profile, language)
        val key = "$voiceName|$text"
        cache[key]?.takeIf { it.length() > 0 }?.let { return Result.Success(it) }

        return withContext(Dispatchers.IO) {
            val file = File(cacheDir(), "speech_${System.currentTimeMillis()}_${key.hashCode()}.wav")
            runCatching { synthesizeToFile(profile, voiceName, text, file) }.fold(
                onSuccess = { ok ->
                    if (ok) Result.Success(file.also { cache[key] = it }) else Result.Failure("Azure returned no audio")
                },
                onFailure = { Result.Failure(it.message ?: "Speech synthesis failed") },
            )
        }
    }

    /** Synthesizes and plays [text]. */
    suspend fun speak(text: String, language: String, voice: String? = null): Result =
        synthesize(text, language, voice).also { if (it is Result.Success) play(it.file) }

    fun play(file: File) {
        stop()
        player = MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnPreparedListener { it.start() }
            setOnCompletionListener { stop() }
            prepareAsync()
        }
    }

    fun stop() {
        player?.run {
            if (isPlaying) stop()
            release()
        }
        player = null
    }

    /** Copies generated audio somewhere permanent so AnkiDroid can import it. */
    suspend fun saveForExport(source: File, word: String, language: String): File? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "anki_audio").apply { mkdirs() }
            val safeWord = word.replace(Regex("[^\\p{L}\\p{N}]"), "_")
            source.copyTo(File(dir, "${language}_${safeWord}_${System.currentTimeMillis()}.wav"), overwrite = true)
        }.getOrNull()
    }

    fun clearCache() {
        cacheDir().listFiles()?.forEach { it.delete() }
        cache.clear()
    }

    private fun synthesizeToFile(profile: ProfileEntity, voiceName: String, text: String, file: File): Boolean {
        val config = SpeechConfig.fromSubscription(profile.azureSpeechKey, profile.azureSpeechRegion)
        config.speechSynthesisVoiceName = voiceName
        val audio = AudioConfig.fromWavFileOutput(file.absolutePath)
        val synthesizer = SpeechSynthesizer(config, audio)
        try {
            val result = synthesizer.SpeakTextAsync(text).get()
            return result.reason == ResultReason.SynthesizingAudioCompleted && file.length() > 0
        } finally {
            synthesizer.close()
            audio.close()
            config.close()
        }
    }

    private fun cacheDir() = File(context.cacheDir, "audio_cache").apply { mkdirs() }

    companion object {
        private val DEFAULT_VOICES = mapOf(
            "ja" to "ja-JP-NanamiNeural",
            "zh" to "zh-CN-XiaoxiaoNeural",
            "ko" to "ko-KR-SunHiNeural",
            "en" to "en-US-JennyNeural",
            "es" to "es-ES-ElviraNeural",
            "fr" to "fr-FR-DeniseNeural",
            "de" to "de-DE-KatjaNeural",
            "it" to "it-IT-ElsaNeural",
            "pt" to "pt-BR-FranciscaNeural",
            "ru" to "ru-RU-SvetlanaNeural",
            "hi" to "hi-IN-SwaraNeural",
        )

        /** The profile stores one voice as "language:voice"; it's used when the language matches. */
        fun voiceFor(profile: ProfileEntity, language: String): String {
            val parts = profile.voiceSelection.split(":", limit = 2)
            return if (parts.size == 2 && parts[0] == language && parts[1].isNotBlank()) {
                parts[1]
            } else {
                DEFAULT_VOICES[language] ?: DEFAULT_VOICES.getValue("en")
            }
        }

        fun sampleText(language: String): String = when (language) {
            "ja" -> "こんにちは、これは音声テストです。"
            "zh" -> "你好，这是语音测试。"
            "ko" -> "안녕하세요, 이것은 음성 테스트입니다."
            "hi" -> "नमस्ते, यह एक वॉयस टेस्ट है।"
            "es" -> "Hola, esta es una prueba de voz."
            "fr" -> "Bonjour, ceci est un test vocal."
            "de" -> "Hallo, dies ist ein Sprachtest."
            "it" -> "Ciao, questo è un test vocale."
            "ru" -> "Привет, это тест голоса."
            else -> "Hello, this is a voice test."
        }
    }
}
