package com.abaga129.tekisuto

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.Fixtures
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Importing Kobo, StarDict and MDict dictionaries, and looking up inflected forms in them. */
@RunWith(AndroidJUnit4::class)
class DictionaryFormatsTest : AppTest() {

    private fun search(query: String) = runBlocking { hooks.lookup().search(query, TestApp.activeProfile().id).map { it.entry.term } }

    private fun formCount(): Int = hooks.database().query("SELECT COUNT(*) FROM dictionary_forms", null).use {
        it.moveToFirst()
        it.getInt(0)
    }

    @Test
    fun importsKoboDictionaryAndFindsHeadwordsFromInflections() {
        val summary = TestApp.importDictionary(Fixtures.koboDictionary())
        assertEquals(2, summary.terms)
        assertEquals(4, summary.forms)

        val metadata = runBlocking { hooks.dictionaries().getDictionary(summary.dictionaryId)!! }
        assertEquals("Spanish dictionary (Kobo)", metadata.title)
        assertEquals("es", metadata.sourceLanguage)
        assertEquals(2, metadata.entryCount)

        assertEquals(listOf("suizo"), search("suizas"))
        assertEquals("forms are case-insensitive", listOf("sueño"), search("Sueños"))
        assertEquals(listOf("suizo"), search("suizo"))
        val entry = runBlocking { hooks.lookup().search("suizos", TestApp.activeProfile().id).single().entry }
        assertTrue(entry.isHtmlContent)
        assertTrue(entry.definition.contains("De Suiza."))
    }

    @Test
    fun importsStardictTarGzWithSynonyms() {
        val summary = TestApp.importDictionary(Fixtures.stardictDictionary())
        assertEquals(Fixtures.STARDICT_TITLE, summary.title)
        assertEquals(2, summary.terms)
        assertEquals(1, summary.forms)
        assertEquals(listOf("perro"), search("perros"))
        assertEquals("dog", runBlocking { hooks.lookup().search("perro", TestApp.activeProfile().id).first().entry.definition })
    }

    @Test
    fun deletingADictionaryDeletesItsForms() {
        val summary = TestApp.importDictionary(Fixtures.koboDictionary())
        assertEquals(4, formCount())
        runBlocking { hooks.dictionaries().deleteDictionary(summary.dictionaryId) }
        assertEquals(0, formCount())
        assertEquals(emptyList<String>(), search("suizas"))
    }

    /**
     * Imports real dictionaries pushed to the app's external files folder, for checking speed and
     * size on a device. Skipped unless they are there, for example:
     * `adb push dicts/mdict-es-es.zip /sdcard/Android/data/com.abaga129.tekisuto.debug/files/`
     */
    @Test
    fun importsRealDictionariesWhenProvided() {
        val dir = TestApp.context.getExternalFilesDir(null)
        val files = listOf("mdict-es-es.zip", "dicthtml-es-es.zip").map { File(dir, it) }.filter { it.isFile }
        assumeTrue("no real dictionaries in $dir", files.isNotEmpty())
        files.forEach { file ->
            val started = System.currentTimeMillis()
            val summary = runBlocking { hooks.importer().import(Uri.fromFile(file), TestApp.activeProfile().id) }
            val seconds = (System.currentTimeMillis() - started) / 1000.0
            val dbFile = TestApp.context.getDatabasePath(hooks.database().openHelper.databaseName!!)
            android.util.Log.i(
                "DictionaryFormatsTest",
                "${file.name}: ${summary.terms} terms, ${summary.forms} forms in ${seconds}s; database ${dbFile.length() / 1_000_000} MB",
            )
            assertEquals(112_132, summary.terms)
            assertTrue(summary.forms > 1_900_000)
            val started2 = System.nanoTime()
            assertTrue(search("suizas").contains("suizo"))
            android.util.Log.i("DictionaryFormatsTest", "lookup of suizas: ${(System.nanoTime() - started2) / 1_000_000} ms")
            runBlocking { hooks.dictionaries().deleteDictionary(summary.dictionaryId) }
        }
    }
}
