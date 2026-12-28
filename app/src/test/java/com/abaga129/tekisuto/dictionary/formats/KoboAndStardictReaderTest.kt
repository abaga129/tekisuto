package com.abaga129.tekisuto.dictionary.formats

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPOutputStream

class KoboAndStardictReaderTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun gzip(file: File, text: String) =
        GZIPOutputStream(file.outputStream()).use { it.write(text.toByteArray()) }

    // Kobo

    @Test
    fun koboReadsEntriesVariantsAndLanguagesFromFileName() = runTest {
        val dir = temp.newFolder("kobo")
        gzip(
            File(dir, "su.html"),
            "<html><w><p><a name=\"suizo\" /><b>suizo</b> [ˈswiθo]<br/><ol><li>De Suiza.</li></ol></p>" +
                "<var><variant name=\"suiza\"/><variant name=\"suizas\"/><variant name=\"Suizo\"/></var></w>\n" +
                "<w><p><a name=\"S&amp;P\" /><b>S&amp;P</b> índice</p></w></html>",
        )
        File(dir, "ca.html").writeText("<w><a name='casa'/>Edificio.</w>") // not compressed
        File(dir, "words").writeBytes(byteArrayOf(1, 2, 3))

        assertTrue(KoboReader.recognizes(dir))
        val reader = KoboReader(dir, "dicthtml-es-en.zip")
        assertEquals("Spanish–English dictionary (Kobo)", reader.info.title)
        assertEquals("es", reader.info.sourceLanguage)
        assertEquals("en", reader.info.targetLanguage)
        assertEquals("Spanish dictionary (Kobo)", KoboReader(dir, "dicthtml-es.zip").info.title)

        val sink = CollectingSink().also { reader.read(it) }
        assertEquals(listOf("casa", "suizo", "S&P"), sink.entries.map { it.term })
        assertEquals("<p><b>suizo</b> [ˈswiθo]<br/><ol><li>De Suiza.</li></ol></p>", sink.definitionOf("suizo"))
        assertEquals("Edificio.", sink.definitionOf("casa"))
        assertEquals("the headword itself is not a form", listOf("suiza" to "suizo", "suizas" to "suizo"), sink.forms)
    }

    @Test(expected = IOException::class)
    fun koboReportsEncryptedDictionaries() = runTest {
        val dir = temp.newFolder("encrypted")
        File(dir, "aa.html").writeBytes(ByteArray(64) { (it * 37).toByte() })
        File(dir, "words").writeBytes(byteArrayOf(1))
        KoboReader(dir, "dicthtml-fr.zip").read(CollectingSink())
    }

    // StarDict

    private class Word(val word: String, val data: ByteArray)

    /** Writes name.ifo, name.idx, name.dict.dz (gzip) and, if given, name.syn. */
    private fun stardict(dir: File, name: String, ifoExtra: String, words: List<Word>, synonyms: List<Pair<String, Int>> = emptyList()): File {
        val dict = ByteArrayOutputStream()
        val idx = ByteArrayOutputStream()
        val idxData = DataOutputStream(idx)
        words.forEach { w ->
            idxData.write(w.word.toByteArray())
            idxData.write(0)
            idxData.writeInt(dict.size())
            idxData.writeInt(w.data.size)
            dict.write(w.data)
        }
        File(dir, "$name.idx").writeBytes(idx.toByteArray())
        GZIPOutputStream(File(dir, "$name.dict.dz").outputStream()).use { it.write(dict.toByteArray()) }
        if (synonyms.isNotEmpty()) {
            val syn = ByteArrayOutputStream()
            val synData = DataOutputStream(syn)
            synonyms.forEach { (word, index) ->
                synData.write(word.toByteArray())
                synData.write(0)
                synData.writeInt(index)
            }
            File(dir, "$name.syn").writeBytes(syn.toByteArray())
        }
        return File(dir, "$name.ifo").apply {
            writeText(
                "StarDict's dict ifo file\nversion=2.4.2\nwordcount=${words.size}\nidxfilesize=${idx.size()}\n" +
                    "bookname=Test StarDict\nauthor=Someone\ndescription=First line<br>Second line\n$ifoExtra",
            )
        }
    }

    @Test
    fun stardictReadsSameTypeSequenceAndSynonyms() = runTest {
        val dir = temp.newFolder("sd")
        val ifo = stardict(
            dir, "es-en", "sametypesequence=m\n",
            listOf(Word("casa", "house\nhome".toByteArray()), Word("perro", "dog".toByteArray())),
            synonyms = listOf("casas" to 0, "perros" to 1, "Perro" to 1),
        )
        val reader = StardictReader(ifo)
        assertEquals("Test StarDict", reader.info.title)
        assertEquals("Someone", reader.info.author)
        assertEquals("First line\nSecond line", reader.info.description)

        val sink = CollectingSink().also { reader.read(it) }
        assertEquals(listOf("casa", "perro"), sink.entries.map { it.term })
        assertEquals(CollectingSink.Entry("casa", "house\nhome", false), sink.entries[0])
        assertEquals(listOf("casas" to "casa", "perros" to "perro"), sink.forms)
    }

    @Test
    fun stardictReadsTypedFieldsAsHtml() = runTest {
        val dir = temp.newFolder("typed")
        // No sametypesequence: each field starts with its type. Phonetic, then XDXF, then a picture.
        val data = "t".toByteArray() + "ˈkasa".toByteArray() + 0 +
            "x".toByteArray() + "<k>casa</k>\n<abr>n.</abr> house".toByteArray() + 0 +
            "P".toByteArray() + byteArrayOf(0, 0, 0, 2, 9, 9)
        val ifo = stardict(dir, "typed", "", listOf(Word("casa", data)))
        val sink = CollectingSink().also { StardictReader(ifo).read(it) }
        assertEquals(CollectingSink.Entry("casa", "[ˈkasa]<br><b>casa</b><br><i>n.</i> house", true), sink.entries.single())
    }

    @Test
    fun stardictHtmlSequenceIsCleaned() = runTest {
        val dir = temp.newFolder("html")
        val ifo = stardict(dir, "h", "sametypesequence=h\n", listOf(Word("gato", "<script>x()</script><b>gato</b> cat".toByteArray())))
        val sink = CollectingSink().also { StardictReader(ifo).read(it) }
        assertEquals(CollectingSink.Entry("gato", "<b>gato</b> cat", true), sink.entries.single())
    }

    @Test(expected = IOException::class)
    fun stardictRejectsIfoWithoutHeader() {
        StardictReader(temp.newFile("bad.ifo").apply { writeText("bookname=x\n") })
    }

    private operator fun ByteArray.plus(value: Int): ByteArray = this + byteArrayOf(value.toByte())
}
