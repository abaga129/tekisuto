package com.abaga129.tekisuto.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

/** An imported dictionary (one Yomitan archive). */
@Entity(tableName = "dictionary_metadata")
data class DictionaryMetadataEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val author: String,
    val description: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val entryCount: Int = 0,
    /** Higher priority dictionaries are listed first in lookups. */
    val priority: Int = 0,
    val importDate: Date = Date(),
)

/** One term from a dictionary. */
@Entity(
    tableName = "dictionary_entries",
    foreignKeys = [
        ForeignKey(
            entity = DictionaryMetadataEntity::class,
            parentColumns = ["id"],
            childColumns = ["dictionaryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("dictionaryId"), Index("term"), Index("reading")],
)
data class DictionaryEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val dictionaryId: Long = 0,
    val term: String,
    val reading: String,
    val definition: String,
    val partOfSpeech: String,
    val tags: List<String> = emptyList(),
    /** True when [definition] is HTML converted from Yomitan structured content. */
    val isHtmlContent: Boolean = false,
)

/** Frequency rank of a word, imported from a Yomitan frequency dictionary. */
@Entity(
    tableName = "word_frequencies",
    foreignKeys = [
        ForeignKey(
            entity = DictionaryMetadataEntity::class,
            parentColumns = ["id"],
            childColumns = ["dictionaryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("dictionaryId"),
        Index("word"),
        Index("reading"),
        Index(value = ["word", "reading"]),
    ],
)
data class WordFrequencyEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val dictionaryId: Long,
    val word: String,
    val reading: String? = null,
    /** Numeric rank: lower is more frequent. */
    val frequency: Int,
    /** Formatted value from the dictionary, such as "67282㋕". */
    val displayValue: String? = null,
)

/** Pitch accent of a word, imported from a Yomitan pitch dictionary. */
@Entity(
    tableName = "word_pitch_accents",
    foreignKeys = [
        ForeignKey(
            entity = DictionaryMetadataEntity::class,
            parentColumns = ["id"],
            childColumns = ["dictionaryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("dictionaryId"), Index("word"), Index("reading")],
)
data class WordPitchAccentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val dictionaryId: Long,
    val word: String,
    val reading: String,
    /** Downstep position(s), for example "0" or "2,3". */
    val pitchAccent: String,
)

/** A word that has been sent to AnkiDroid (or imported from an .apkg). */
@Entity(tableName = "exported_words", indices = [Index("word")])
data class ExportedWordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val word: String,
    val dictionaryId: Long,
    val ankiDeckId: Long,
    val ankiNoteId: Long? = null,
    val dateAdded: Date = Date(),
)
