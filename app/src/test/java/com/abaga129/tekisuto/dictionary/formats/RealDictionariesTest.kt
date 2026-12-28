package com.abaga129.tekisuto.dictionary.formats

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Reads real dictionaries kept (untracked) in the repository's dicts/ folder: the reader.dict
 * Spanish dictionary as MDict (mdict-es-es.zip) and as Kobo dicthtml (dicthtml-es-es.zip). Each
 * test is skipped when its file isn't there.
 */
class RealDictionariesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun dictionary(name: String): File {
        val file = listOf(File("../dicts", name), File("dicts", name)).firstOrNull { it.isFile }
        assumeTrue("$name not in dicts/", file != null)
        return file!!
    }

    private fun read(name: String): Pair<DetectedDictionary.Other, CollectingSink> = runBlocking {
        val dir = temp.newFolder()
        dictionary(name).inputStream().use { DictionaryFiles.unpack(it, name, dir) }
        val found = DictionaryFormats.detect(dir, name) as DetectedDictionary.Other
        found to CollectingSink().also { found.reader.read(it) }
    }

    @Test
    fun readsMdictSpanish() {
        val (found, sink) = read("mdict-es-es.zip")
        assertEquals("MDict", found.format)
        assertEquals("reader.dict ES", found.reader.info.title)
        assertEquals(112_132, sink.entries.size)
        // 1,956,972 @@@LINK= records, less 31 that only change the case of their own key.
        assertEquals(1_956_941, sink.forms.size)
        assertTrue(sink.definitionOf("suizo")!!.contains("Originario, relativo a, o propio de Suiza."))
        assertTrue("suizas" to "suizo" in sink.forms)
        assertTrue("no NUL padding is kept", sink.entries.none { '\u0000' in it.definition })
    }

    @Test
    fun readsKoboSpanish() {
        val (found, sink) = read("dicthtml-es-es.zip")
        assertEquals("Kobo", found.format)
        assertEquals("Spanish dictionary (Kobo)", found.reader.info.title)
        assertEquals("es", found.reader.info.sourceLanguage)
        assertEquals(112_132, sink.entries.size)
        assertTrue(sink.forms.size > 1_900_000)
        assertTrue(sink.definitionOf("suizo")!!.contains("Originario, relativo a, o propio de Suiza."))
        assertTrue("suizas" to "suizo" in sink.forms)
        assertTrue("variant lists are removed", sink.entries.none { "<var>" in it.definition || "<variant" in it.definition })
        assertTrue("anchors are removed", sink.entries.none { "<a name=" in it.definition })
    }

    @Test
    fun bothFormatsHaveTheSameHeadwords() {
        val mdict = read("mdict-es-es.zip").second.entries.mapTo(HashSet()) { it.term }
        val kobo = read("dicthtml-es-es.zip").second.entries.mapTo(HashSet()) { it.term }
        val onlyOne = (mdict - kobo) + (kobo - mdict)
        assertTrue("headwords in only one format: ${onlyOne.take(20)}", onlyOne.size < mdict.size / 1000)
    }
}
