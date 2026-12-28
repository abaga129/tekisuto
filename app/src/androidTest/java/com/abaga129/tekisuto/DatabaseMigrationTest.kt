package com.abaga129.tekisuto

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abaga129.tekisuto.data.db.AppDatabase
import com.abaga129.tekisuto.data.db.MIGRATION_16_17
import com.abaga129.tekisuto.data.db.MIGRATION_17_18
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Upgrades real databases from older schemas and checks nothing is lost. */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private fun SupportSQLiteDatabase.count(sql: String, vararg args: Any): Int =
        query(sql, args).use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun migrate16To17KeepsDataAndMakesLookupsCaseInsensitive() {
        helper.createDatabase(NAME, 16).use { db ->
            db.execSQL(
                "INSERT INTO dictionary_metadata (id, title, author, description, sourceLanguage, targetLanguage, " +
                    "entryCount, priority, importDate) VALUES (1, 'Dict', '', '', 'en', 'ja', 2, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO dictionary_entries (id, dictionaryId, term, reading, definition, partOfSpeech, tags, isHtmlContent) " +
                    "VALUES (10, 1, '猫', 'ねこ', 'cat; feline', 'n', '[]', 0), (11, 1, 'Apple', 'apple', 'a fruit', 'n', '[]', 0)",
            )
            db.execSQL(
                "INSERT INTO word_frequencies (dictionaryId, word, reading, frequency, displayValue) " +
                    "VALUES (1, 'Apple', 'apple', 120, NULL)",
            )
            db.execSQL("INSERT INTO word_pitch_accents (dictionaryId, word, reading, pitchAccent) VALUES (1, '猫', 'ねこ', '1')")
            db.execSQL(
                "INSERT INTO exported_words (word, dictionaryId, ankiDeckId, ankiNoteId, dateAdded) VALUES ('apple', 1, 5, 7, 0)",
            )
        }

        // Validates the result against the exported v17 schema (tables, indexes, FTS table).
        helper.runMigrationsAndValidate(NAME, 17, true, MIGRATION_16_17).use { db ->
            assertEquals(2, db.count("SELECT COUNT(*) FROM dictionary_entries"))
            assertEquals("ids are kept", 1, db.count("SELECT COUNT(*) FROM dictionary_entries WHERE id = 10 AND term = '猫'"))
            assertEquals(1, db.count("SELECT COUNT(*) FROM dictionary_entries WHERE term = 'APPLE'"))
            assertEquals(1, db.count("SELECT COUNT(*) FROM word_frequencies WHERE word = 'apple' AND frequency = 120"))
            assertEquals(1, db.count("SELECT COUNT(*) FROM word_pitch_accents WHERE reading = 'ねこ'"))
            assertEquals(1, db.count("SELECT COUNT(*) FROM exported_words WHERE word = 'APPLE' AND ankiNoteId = 7"))

            // Existing definitions are indexed, and new rows reach the index through the triggers.
            assertEquals(1, db.count("SELECT COUNT(*) FROM dictionary_entries_fts WHERE dictionary_entries_fts MATCH 'feline'"))
            db.execSQL(
                "INSERT INTO dictionary_entries (dictionaryId, term, reading, definition, partOfSpeech, tags, isHtmlContent) " +
                    "VALUES (1, '犬', 'いぬ', 'dog', 'n', '[]', 0)",
            )
            assertEquals(1, db.count("SELECT COUNT(*) FROM dictionary_entries_fts WHERE dictionary_entries_fts MATCH 'dog'"))
            db.execSQL("DELETE FROM dictionary_entries WHERE term = '犬'")
            assertEquals(0, db.count("SELECT COUNT(*) FROM dictionary_entries_fts WHERE dictionary_entries_fts MATCH 'dog'"))

            // Case-insensitive lookups are answered from the index, not a full scan.
            val plan = db.query("EXPLAIN QUERY PLAN SELECT * FROM dictionary_entries WHERE term = 'APPLE'").use { cursor ->
                buildString { while (cursor.moveToNext()) append(cursor.getString(3)) }
            }
            assertEquals("query plan: $plan", true, plan.contains("index_dictionary_entries_term"))
        }
    }

    @Test
    fun migrate17To18AddsFormsTable() {
        helper.createDatabase(NAME, 17).use { db ->
            db.execSQL(
                "INSERT INTO dictionary_metadata (id, title, author, description, sourceLanguage, targetLanguage, " +
                    "entryCount, priority, importDate) VALUES (1, 'Dict', '', '', 'es', 'es', 1, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO dictionary_entries (id, dictionaryId, term, reading, definition, partOfSpeech, tags, isHtmlContent) " +
                    "VALUES (10, 1, 'suizo', '', 'de Suiza', '', '[]', 0)",
            )
        }

        helper.runMigrationsAndValidate(NAME, 18, true, MIGRATION_17_18).use { db ->
            assertEquals(1, db.count("SELECT COUNT(*) FROM dictionary_entries WHERE term = 'suizo'"))
            db.execSQL("INSERT INTO dictionary_forms (dictionaryId, form, term) VALUES (1, 'suizas', 'suizo')")
            assertEquals("forms match case-insensitively", 1, db.count("SELECT COUNT(*) FROM dictionary_forms WHERE form = 'SUIZAS'"))
            val plan = db.query("EXPLAIN QUERY PLAN SELECT * FROM dictionary_forms WHERE form = 'SUIZAS'").use { cursor ->
                buildString { while (cursor.moveToNext()) append(cursor.getString(3)) }
            }
            assertEquals("query plan: $plan", true, plan.contains("index_dictionary_forms_form"))

            // Deleting the dictionary takes its forms with it.
            db.execSQL("PRAGMA foreign_keys = ON")
            db.execSQL("DELETE FROM dictionary_metadata WHERE id = 1")
            assertEquals(0, db.count("SELECT COUNT(*) FROM dictionary_forms"))
        }
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
