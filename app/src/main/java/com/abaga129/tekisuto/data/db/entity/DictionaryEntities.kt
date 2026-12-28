package com.abaga129.tekisuto.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

/** An imported dictionary (one Yomitan archive, or one MDict, StarDict or Kobo dictionary). */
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
    /** Compared case-insensitively, so lookups use the index without LOWER(). */
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val term: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val reading: String,
    val definition: String,
    val partOfSpeech: String,
    val tags: List<String> = emptyList(),
    /** True when [definition] is HTML (from the dictionary, or converted from Yomitan structured content). */
    val isHtmlContent: Boolean = false,
)

/**
 * Another form of a headword (an inflection, variant spelling or redirect) from MDict, StarDict
 * or Kobo dictionaries: looking up [form] finds the entries whose term is [term].
 */
@Entity(
    tableName = "dictionary_forms",
    foreignKeys = [
        ForeignKey(
            entity = DictionaryMetadataEntity::class,
            parentColumns = ["id"],
            childColumns = ["dictionaryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("dictionaryId"), Index("form")],
)
data class DictionaryFormEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val dictionaryId: Long,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val form: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val term: String,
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
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val word: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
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
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val word: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val reading: String,
    /** Downstep position(s), for example "0" or "2,3". */
    val pitchAccent: String,
)

/** A word that has been sent to AnkiDroid (or imported from an .apkg). */
@Entity(tableName = "exported_words", indices = [Index("word")])
data class ExportedWordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val word: String,
    val dictionaryId: Long,
    val ankiDeckId: Long,
    val ankiNoteId: Long? = null,
    val dateAdded: Date = Date(),
)

/**
 * Full-text index over entry definitions, kept in sync with dictionary_entries by Room's
 * triggers. Lets "cat" find 猫 without scanning every definition.
 */
@Fts4(contentEntity = DictionaryEntryEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "dictionary_entries_fts")
data class DictionaryEntryFts(
    val definition: String,
)
