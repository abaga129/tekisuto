package com.abaga129.tekisuto.support

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Test data built at run time: small Yomitan dictionaries and images of text. */
object Fixtures {

    data class Term(
        val term: String,
        val reading: String,
        val partOfSpeech: String,
        val gloss: String,
        val frequency: Int,
        val pitch: Int,
    )

    const val DICTIONARY_TITLE = "Tekisuto Test Dictionary"
    const val FREQUENCY_TITLE = "Tekisuto Test Frequencies"

    val TERMS = listOf(
        Term("猫", "ねこ", "n", "cat", 2_000, 1),
        Term("好き", "すき", "adj-na", "liked; fond of", 600, 2),
        Term("日本語", "にほんご", "n", "Japanese (language)", 1_200, 0),
        Term("勉強", "べんきょう", "n vs", "study", 900, 0),
        Term("食べる", "たべる", "v1", "to eat", 300, 2),
    )

    private val dir: File get() = File(TestApp.context.cacheDir, "test-fixtures").apply { mkdirs() }

    /** A Yomitan format-3 dictionary with terms, frequencies and pitch accents. */
    fun termDictionary(): File = zip(
        "dictionary.zip",
        "index.json" to index(DICTIONARY_TITLE),
        "term_bank_1.json" to JSONArray(
            TERMS.mapIndexed { i, t ->
                JSONArray(listOf(t.term, t.reading, t.partOfSpeech, "", 0, JSONArray(listOf(t.gloss)), i + 1, ""))
            },
        ).toString(),
        "term_meta_bank_1.json" to JSONArray(
            TERMS.flatMap { t ->
                listOf(
                    JSONArray(listOf(t.term, "freq", JSONObject(mapOf("reading" to t.reading, "frequency" to t.frequency)))),
                    JSONArray(
                        listOf(
                            t.term,
                            "pitch",
                            JSONObject(mapOf("reading" to t.reading, "pitches" to JSONArray(listOf(JSONObject(mapOf("position" to t.pitch)))))),
                        ),
                    ),
                )
            },
        ).toString(),
    )

    /** A frequency-only dictionary, the kind many users add next to a term dictionary. */
    fun frequencyDictionary(): File = zip(
        "frequencies.zip",
        "index.json" to index(FREQUENCY_TITLE),
        "term_meta_bank_1.json" to JSONArray(
            TERMS.map { t -> JSONArray(listOf(t.term, "freq", JSONObject(mapOf("value" to t.frequency / 2, "displayValue" to "#${t.frequency / 2}")))) },
        ).toString(),
    )

    /** A zip that isn't a dictionary at all. */
    fun notADictionary(): File = zip("not-a-dictionary.zip", "readme.txt" to "hello")

    /**
     * An Anki package in the legacy (2.0) layout: a zip holding collection.anki2, with one
     * "Basic" note type (Front/Back) and one deck. Front holds [words].
     */
    fun ankiPackage(vararg words: String): File {
        val database = File(dir, "collection.anki2").apply { delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(database, null).use { db ->
            db.execSQL("CREATE TABLE col (id INTEGER PRIMARY KEY, ver INTEGER, models TEXT, decks TEXT)")
            db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY, mid INTEGER, flds TEXT)")
            db.execSQL("CREATE TABLE cards (id INTEGER PRIMARY KEY, nid INTEGER, did INTEGER)")
            val models = """{"1700000000000": {"id": 1700000000000, "name": "Basic", "flds": [{"name": "Front", "ord": 0}, {"name": "Back", "ord": 1}]}}"""
            val decks = """{"1": {"id": 1, "name": "Default"}, "1700000000001": {"id": 1700000000001, "name": "Japanese"}}"""
            db.execSQL("INSERT INTO col VALUES (1, 11, ?, ?)", arrayOf<Any>(models, decks))
            words.forEachIndexed { i, word ->
                db.execSQL("INSERT INTO notes VALUES (?, 1700000000000, ?)", arrayOf<Any>(i + 1L, "$word\u001fmeaning"))
                db.execSQL("INSERT INTO cards VALUES (?, ?, 1700000000001)", arrayOf<Any>(i + 1L, i + 1L))
            }
        }
        val file = File(dir, "deck.apkg")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("collection.anki2"))
            database.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("media"))
            zip.write("{}".toByteArray())
            zip.closeEntry()
        }
        return file
    }

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(TestApp.context, "${TestApp.packageName}.fileprovider", file)

    /** Draws [lines] in large black text on white and saves it as a PNG. */
    fun textImage(name: String, vararg lines: String, textSize: Float = 110f): File {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            this.textSize = textSize
            typeface = Typeface.DEFAULT_BOLD
        }
        val lineHeight = (textSize * 1.6f).toInt()
        val width = 1080
        val height = lineHeight * lines.size + 200
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            lines.forEachIndexed { i, line -> drawText(line, 80f, 100f + lineHeight * (i + 1) - textSize * 0.4f, paint) }
        }
        val file = File(dir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    fun bitmap(file: File): Bitmap = checkNotNull(android.graphics.BitmapFactory.decodeFile(file.absolutePath))

    private fun index(title: String) = JSONObject(
        mapOf(
            "title" to title,
            "format" to 3,
            "revision" to "test-1",
            "sequenced" to true,
            "author" to "Tekisuto tests",
            "description" to "Fixture for instrumented tests",
            "sourceLanguage" to "ja",
            "targetLanguage" to "en",
        ),
    ).toString()

    private fun zip(name: String, vararg files: Pair<String, String>): File {
        val file = File(dir, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            files.forEach { (path, content) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }
}
