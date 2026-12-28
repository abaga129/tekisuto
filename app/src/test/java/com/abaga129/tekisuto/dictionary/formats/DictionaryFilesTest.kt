package com.abaga129.tekisuto.dictionary.formats

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DictionaryFilesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val files = mapOf("dict/es.ifo" to "StarDict's dict ifo file\nbookname=x\n", "dict/es.idx" to "idx")

    private fun tar(out: OutputStream) = TarArchiveOutputStream(out).use { tar ->
        files.forEach { (name, text) ->
            val bytes = text.toByteArray()
            tar.putArchiveEntry(TarArchiveEntry(name).apply { size = bytes.size.toLong() })
            tar.write(bytes)
            tar.closeArchiveEntry()
        }
    }

    private fun unpack(bytes: ByteArray, name: String): File =
        temp.newFolder().also { DictionaryFiles.unpack(bytes.inputStream(), name, it) }

    private fun assertUnpacked(dir: File) {
        files.forEach { (name, text) -> assertEquals(name, text, File(dir, name).readText()) }
    }

    @Test
    fun unpacksZip() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> files.forEach { (n, t) -> zip.putNextEntry(ZipEntry(n)); zip.write(t.toByteArray()) } }
        }.toByteArray()
        assertUnpacked(unpack(bytes, "x.zip"))
    }

    @Test
    fun unpacksTarAndCompressedTars() {
        val plain = ByteArrayOutputStream().also { tar(it) }.toByteArray()
        assertUnpacked(unpack(plain, "x.tar"))
        assertUnpacked(unpack(ByteArrayOutputStream().also { tar(GZIPOutputStream(it)) }.toByteArray(), "x.tar.gz"))
        assertUnpacked(unpack(ByteArrayOutputStream().also { tar(BZip2CompressorOutputStream(it)) }.toByteArray(), "x.tar.bz2"))
        assertUnpacked(unpack(ByteArrayOutputStream().also { tar(XZCompressorOutputStream(it)) }.toByteArray(), "x.tar.xz"))
    }

    @Test
    fun copiesBareFilesAndDecompressesLoneGzip() {
        assertEquals("MDX", File(unpack("MDX".toByteArray(), "/some/path/es.mdx"), "es.mdx").readText())
        val gz = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write("MDX".toByteArray()) } }.toByteArray()
        assertEquals("MDX", File(unpack(gz, "es.mdx.gz"), "es.mdx").readText())
    }

    @Test(expected = IOException::class)
    fun rejectsEntriesOutsideTheDirectory() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> zip.putNextEntry(ZipEntry("../evil.txt")); zip.write(1) }
        }.toByteArray()
        unpack(bytes, "evil.zip")
    }

    // Detection

    @Test
    fun detectsEachFormat() {
        val yomitan = temp.newFolder("y").apply { File(this, "index.json").writeText("{}") }
        assertTrue(DictionaryFormats.detect(yomitan, "y.zip") is DetectedDictionary.Yomitan)

        val mdict = temp.newFolder("m")
        MdxWriter(version2 = true, compression = 2).write(File(mdict, "es.mdx"), listOf("a" to "b"))
        File(mdict, "es.mdd").writeText("resources")
        assertEquals("MDict", (DictionaryFormats.detect(mdict, "es.zip") as DetectedDictionary.Other).format)

        val stardict = temp.newFolder("s").apply { File(this, "es.ifo").writeText("StarDict's dict ifo file\nbookname=x\n") }
        assertEquals("StarDict", (DictionaryFormats.detect(stardict, "es.tar.gz") as DetectedDictionary.Other).format)

        val kobo = temp.newFolder("k").apply { File(this, "aa.html").writeText("<w><a name=\"a\"/>x</w>") }
        assertEquals("Kobo", (DictionaryFormats.detect(kobo, "dicthtml-es.zip") as DetectedDictionary.Other).format)
    }

    @Test
    fun explainsUnrecognizedFiles() {
        val dir = temp.newFolder("n").apply { File(this, "readme.txt").writeText("hello") }
        val error = runCatching { DictionaryFormats.detect(dir, "n.zip") }.exceptionOrNull()
        assertTrue(error is IOException && "MDict" in error.message.orEmpty() && "StarDict" in error.message.orEmpty())

        val mdd = temp.newFolder("d").apply { File(this, "es.mdd").writeText("x") }
        val mddError = runCatching { DictionaryFormats.detect(mdd, "es.mdd") }.exceptionOrNull()
        assertTrue(mddError?.message.orEmpty().contains(".mdx"))
    }
}
