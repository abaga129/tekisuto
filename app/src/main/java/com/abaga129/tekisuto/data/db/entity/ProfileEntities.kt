package com.abaga129.tekisuto.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

/**
 * A settings profile. Every per-language setting lives here; the active profile is the
 * single source of truth for OCR, translation, audio and AnkiDroid settings.
 */
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val isDefault: Boolean = false,
    val createdDate: Date = Date(),
    val lastUsedDate: Date = Date(),

    // OCR
    val ocrService: String = "mlkit",
    val ocrLanguage: String = "latin",
    val translateOcrText: Boolean = true,
    val translateTargetLanguage: String = "en",
    /** Unused: the cloud OCR backend was removed. Kept so the schema doesn't change. */
    val cloudOcrApiKey: String = "",

    // Capture
    val enableLongPressCapture: Boolean = true,
    val longPressDuration: Int = 500,

    // Audio
    val enableAudio: Boolean = true,
    val azureSpeechKey: String = "",
    val azureSpeechRegion: String = "eastus",
    /** "languageCode:voiceId", for example "en:en-US-GuyNeural". */
    val voiceSelection: String = "",

    // AnkiDroid: deck, note type, and the note field index for each value (-1 = unused).
    val ankiDeckId: Long = 0,
    val ankiModelId: Long = 0,
    val ankiFieldWord: Int = -1,
    val ankiFieldReading: Int = -1,
    val ankiFieldDefinition: Int = -1,
    val ankiFieldScreenshot: Int = -1,
    val ankiFieldContext: Int = -1,
    val ankiFieldPartOfSpeech: Int = -1,
    val ankiFieldTranslation: Int = -1,
    val ankiFieldAudio: Int = -1,
    val ankiFieldPitchAccent: Int = -1,
)

/** Which dictionaries a profile searches. */
@Entity(
    tableName = "profile_dictionaries",
    primaryKeys = ["profileId", "dictionaryId"],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = DictionaryMetadataEntity::class,
            parentColumns = ["id"],
            childColumns = ["dictionaryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId"), Index("dictionaryId")],
)
data class ProfileDictionaryEntity(
    val profileId: Long,
    val dictionaryId: Long,
)
