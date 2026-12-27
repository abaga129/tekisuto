package com.abaga129.tekisuto.anki

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.util.Log
import androidx.core.content.FileProvider
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.repository.ExportedWordRepository
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.ichi2.anki.api.AddContentApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Which note field (by index) receives each value; -1 leaves the value out. */
data class AnkiFieldMapping(
    val word: Int = -1,
    val reading: Int = -1,
    val definition: Int = -1,
    val screenshot: Int = -1,
    val context: Int = -1,
    val partOfSpeech: Int = -1,
    val translation: Int = -1,
    val audio: Int = -1,
    val pitchAccent: Int = -1,
)

data class AnkiConfig(
    val deckId: Long,
    val modelId: Long,
    val fields: AnkiFieldMapping,
) {
    val isComplete: Boolean get() = deckId != 0L && modelId != 0L && fields.word >= 0

    companion object {
        fun of(profile: ProfileEntity) = AnkiConfig(
            deckId = profile.ankiDeckId,
            modelId = profile.ankiModelId,
            fields = AnkiFieldMapping(
                word = profile.ankiFieldWord,
                reading = profile.ankiFieldReading,
                definition = profile.ankiFieldDefinition,
                screenshot = profile.ankiFieldScreenshot,
                context = profile.ankiFieldContext,
                partOfSpeech = profile.ankiFieldPartOfSpeech,
                translation = profile.ankiFieldTranslation,
                audio = profile.ankiFieldAudio,
                pitchAccent = profile.ankiFieldPitchAccent,
            ),
        )
    }
}

/** The values of one flashcard; blank values are skipped. */
data class AnkiNote(
    val word: String,
    val reading: String = "",
    val definition: String = "",
    val partOfSpeech: String = "",
    val context: String = "",
    val translation: String = "",
    val pitchAccent: String = "",
    val screenshot: File? = null,
    val audio: File? = null,
)

/** Talks to AnkiDroid through its content API, using the active profile's deck and fields. */
@Singleton
class AnkiRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileRepository,
    private val exportedWords: ExportedWordRepository,
) {
    sealed interface ExportResult {
        data object Added : ExportResult
        data object AnkiNotInstalled : ExportResult
        data object PermissionNeeded : ExportResult
        data object NotConfigured : ExportResult
        data class Failed(val message: String) : ExportResult
    }

    private val api by lazy { AddContentApi(context) }

    val isInstalled: Boolean get() = AddContentApi.getAnkiDroidPackageName(context) != null

    val hasPermission: Boolean
        get() = ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    // AnkiDroid's provider throws (for example "Collection accessed before AnkiDroidApp was
    // initialized" until AnkiDroid has been opened since boot), so reads fall back to empty.

    suspend fun decks(): Map<Long, String> = read(emptyMap()) { api.deckList.orEmpty() }

    suspend fun models(): Map<Long, String> = read(emptyMap()) { api.modelList.orEmpty() }

    suspend fun fields(modelId: Long): List<String> = read(emptyList()) { api.getFieldList(modelId)?.toList().orEmpty() }

    suspend fun config(): AnkiConfig = AnkiConfig.of(profiles.requireActive())

    suspend fun saveConfig(config: AnkiConfig) = profiles.updateActive {
        it.copy(
            ankiDeckId = config.deckId,
            ankiModelId = config.modelId,
            ankiFieldWord = config.fields.word,
            ankiFieldReading = config.fields.reading,
            ankiFieldDefinition = config.fields.definition,
            ankiFieldScreenshot = config.fields.screenshot,
            ankiFieldContext = config.fields.context,
            ankiFieldPartOfSpeech = config.fields.partOfSpeech,
            ankiFieldTranslation = config.fields.translation,
            ankiFieldAudio = config.fields.audio,
            ankiFieldPitchAccent = config.fields.pitchAccent,
        )
    }

    suspend fun resetConfig() = saveConfig(AnkiConfig(0, 0, AnkiFieldMapping()))

    /** Adds [note] to the configured deck and remembers the word as exported. */
    suspend fun export(note: AnkiNote): ExportResult {
        if (!isInstalled) return ExportResult.AnkiNotInstalled
        if (!hasPermission) return ExportResult.PermissionNeeded
        val config = config()
        if (!config.isComplete) return ExportResult.NotConfigured

        return try {
            io { addNote(note, config) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG_LOG, "AnkiDroid export failed", e)
            ExportResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun addNote(note: AnkiNote, config: AnkiConfig): ExportResult {
        run {
            val fieldNames = api.getFieldList(config.modelId)
                ?: return ExportResult.Failed("The note type has no fields")
            val values = Array(fieldNames.size) { "" }
            fun put(index: Int, value: String) {
                if (index in values.indices && value.isNotBlank()) values[index] = value
            }
            val mapping = config.fields
            put(mapping.word, note.word)
            put(mapping.reading, note.reading)
            put(mapping.definition, note.definition)
            put(mapping.partOfSpeech, note.partOfSpeech)
            put(mapping.context, note.context)
            put(mapping.translation, note.translation)
            put(mapping.pitchAccent, note.pitchAccent)
            if (mapping.screenshot in values.indices) {
                note.screenshot?.let { addMedia(it, "image/jpeg") }?.let { put(mapping.screenshot, "<img src=\"$it\">") }
            }
            if (mapping.audio in values.indices) {
                note.audio?.let { addMedia(it, "audio/wav") }?.let { put(mapping.audio, "[sound:$it]") }
            }

            val noteId = api.addNote(config.modelId, config.deckId, values, setOf(TAG))
            if (noteId == null || noteId <= 0) return ExportResult.Failed("AnkiDroid didn't add the note")
            exportedWords.add(note.word, dictionaryId = 0, ankiDeckId = config.deckId, ankiNoteId = noteId)
            return ExportResult.Added
        }
    }

    fun launchAnkiDroid() {
        context.packageManager.getLaunchIntentForPackage(ANKI_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.let(context::startActivity)
    }

    /** Copies [file] into AnkiDroid's media folder; returns the stored file name. */
    private fun addMedia(file: File, mimeType: String): String? {
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.grantUriPermission(ANKI_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // AnkiDroid returns the formatted field ("<img src=…>" or "[sound:…]"); keep just the name.
        val stored = api.addMediaFromUri(uri, file.nameWithoutExtension, mimeType.substringBefore('/')) ?: return null
        return MEDIA_NAME.find(stored)?.groupValues?.get(1) ?: stored
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    /** Runs an AnkiDroid query, returning [fallback] if AnkiDroid refuses or isn't ready. */
    private suspend fun <T> read(fallback: T, block: () -> T): T = io {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG_LOG, "AnkiDroid query failed", e)
            fallback
        }
    }

    companion object {
        private const val TAG_LOG = "AnkiRepository"
        const val PERMISSION = AddContentApi.READ_WRITE_PERMISSION
        const val ANKI_PACKAGE = "com.ichi2.anki"
        private const val TAG = "tekisuto"
        private val MEDIA_NAME = Regex("""(?:src="|\[sound:)([^"\]]+)""")
    }
}
