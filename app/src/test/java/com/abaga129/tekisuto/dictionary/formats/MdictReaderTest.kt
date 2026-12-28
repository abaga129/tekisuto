package com.abaga129.tekisuto.dictionary.formats

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.Deflater

class MdictReaderTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val records = listOf(
        "casa" to "<link rel=\"stylesheet\" href=\"es.css\"><b>casa</b> [ˈkasa]<br><ol><li>Edificio para habitar.</li></ol><img src=\"casa.png\">",
        "casas" to "@@@LINK=casa",
        "cosa" to "<b>cosa</b><p>Lo que tiene entidad.</p>",
        "Casa" to "@@@LINK=casa\r\n", // same word: not a form
        "cositas" to "@@@LINK=cosita", // a link to a link; the database resolves it later
        "cosita" to "@@@LINK=cosa",
        "perro" to "<b>perro</b> Mamífero doméstico.",
    )

    private suspend fun read(file: File): CollectingSink = CollectingSink().also { MdictReader(file, "fallback").read(it) }

    private fun assertContents(sink: CollectingSink) {
        assertEquals(listOf("casa", "cosa", "perro"), sink.entries.map { it.term })
        assertEquals(
            "stylesheet and image are removed",
            "<b>casa</b> [ˈkasa]<br><ol><li>Edificio para habitar.</li></ol>",
            sink.definitionOf("casa"),
        )
        assertEquals(true, sink.entries.all { it.isHtml })
        assertEquals(listOf("casas" to "casa", "cositas" to "cosita", "cosita" to "cosa"), sink.forms)
    }

    @Test
    fun readsVersion2WithZlibBlocks() = runTest {
        val file = MdxWriter(version2 = true, compression = 2).write(temp.newFile("v2.mdx"), records)
        val reader = MdictReader(file, "fallback")
        assertEquals("Test MDict", reader.info.title)
        assertEquals("A test\ndictionary", reader.info.description)
        assertContents(read(file))
    }

    @Test
    fun readsVersion2WithEncryptedKeyIndexAndStoredBlocks() = runTest {
        val file = MdxWriter(version2 = true, compression = 0, encryptKeyInfo = true).write(temp.newFile("enc.mdx"), records)
        assertContents(read(file))
    }

    @Test
    fun readsVersion1WithLzoBlocks() = runTest {
        val file = MdxWriter(version2 = false, compression = 1).write(temp.newFile("v1.mdx"), records)
        assertContents(read(file))
    }

    @Test
    fun reportsProgressUpToComplete() = runTest {
        val file = MdxWriter(version2 = true, compression = 2).write(temp.newFile("p.mdx"), records)
        val progress = ArrayList<Int>()
        MdictReader(file, "x").read(CollectingSink()) { progress += it }
        assertEquals(100, progress.last())
        assertFalse(progress.zipWithNext().any { (a, b) -> b < a })
    }

    @Test(expected = IOException::class)
    fun rejectsRegistrationCodeEncryption() = runTest {
        val file = MdxWriter(version2 = true, compression = 2, encryptedAttribute = "1").write(temp.newFile("reg.mdx"), records)
        read(file)
    }

    @Test(expected = IOException::class)
    fun rejectsFilesThatArentMdict() {
        MdictReader(temp.newFile("x.mdx").apply { writeText("hello, this is not a dictionary") }, "x")
    }
}

/** Writes small .mdx files in the layouts [MdictReader] reads, two key and record blocks each. */
class MdxWriter(
    private val version2: Boolean,
    private val compression: Int,
    private val encryptKeyInfo: Boolean = false,
    private val encryptedAttribute: String = if (encryptKeyInfo) "2" else "No",
) {
    fun write(file: File, entries: List<Pair<String, String>>): File {
        val header = "<Dictionary GeneratedByEngineVersion=\"${if (version2) "2.0" else "1.2"}\" " +
            "RequiredEngineVersion=\"${if (version2) "2.0" else "1.2"}\" Encrypted=\"$encryptedAttribute\" " +
            "Encoding=\"UTF-8\" Format=\"Html\" Title=\"Test MDict\" " +
            "Description=\"A &lt;b&gt;test&lt;/b&gt;&lt;br&gt;dictionary\"/>\r\n\u0000"
        val headerBytes = header.toByteArray(Charsets.UTF_16LE)

        val recordBytes = entries.map { (_, text) -> (text + "\u0000").toByteArray() }
        val offsets = recordBytes.runningFold(0L) { offset, bytes -> offset + bytes.size }
        val half = entries.size / 2
        val groups = listOf(entries.indices.take(half), entries.indices.drop(half)).filter { it.isNotEmpty() }

        val keyBlocks = groups.map { indices ->
            val raw = ByteArrayOutputStream().also { out ->
                val data = DataOutputStream(out)
                indices.forEach { i ->
                    number(data, offsets[i])
                    data.write(entries[i].first.toByteArray())
                    data.write(0)
                }
            }.toByteArray()
            raw to block(raw, compression)
        }
        val keyInfoRaw = ByteArrayOutputStream().also { out ->
            val data = DataOutputStream(out)
            groups.zip(keyBlocks).forEach { (indices, blocks) ->
                number(data, indices.size.toLong())
                listOf(entries[indices.first()].first, entries[indices.last()].first).forEach { key ->
                    val bytes = key.toByteArray()
                    if (version2) data.writeShort(bytes.size) else data.writeByte(bytes.size)
                    data.write(bytes)
                    if (version2) data.write(0)
                }
                number(data, blocks.second.size.toLong())
                number(data, blocks.first.size.toLong())
            }
        }.toByteArray()
        val keyInfo = if (version2) block(keyInfoRaw, 2).also { if (encryptKeyInfo) encrypt(it) } else keyInfoRaw

        val recordBlocks = groups.map { indices ->
            val raw = indices.fold(ByteArray(0)) { acc, i -> acc + recordBytes[i] }
            raw to block(raw, compression)
        }

        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(headerBytes.size)
            out.write(headerBytes)
            out.write(byteArrayOf(1, 2, 3, 4)) // checksum, unchecked
            number(out, keyBlocks.size.toLong())
            number(out, entries.size.toLong())
            if (version2) number(out, keyInfoRaw.size.toLong())
            number(out, keyInfo.size.toLong())
            number(out, keyBlocks.sumOf { it.second.size }.toLong())
            if (version2) out.writeInt(0) // checksum
            out.write(keyInfo)
            keyBlocks.forEach { out.write(it.second) }

            number(out, recordBlocks.size.toLong())
            number(out, entries.size.toLong())
            number(out, recordBlocks.size * 2L * (if (version2) 8 else 4))
            number(out, recordBlocks.sumOf { it.second.size }.toLong())
            recordBlocks.forEach { (raw, compressed) ->
                number(out, compressed.size.toLong())
                number(out, raw.size.toLong())
            }
            recordBlocks.forEach { out.write(it.second) }
        }
        return file
    }

    private fun number(out: DataOutputStream, value: Long) = if (version2) out.writeLong(value) else out.writeInt(value.toInt())

    /** Type (little-endian), a checksum MDict readers derive the decryption key from, then the payload. */
    private fun block(raw: ByteArray, type: Int): ByteArray {
        val payload = when (type) {
            0 -> raw
            1 -> lzoLiterals(raw)
            else -> Deflater().run {
                setInput(raw)
                finish()
                val buffer = ByteArray(raw.size * 2 + 64)
                val n = deflate(buffer)
                end()
                buffer.copyOf(n)
            }
        }
        return byteArrayOf(type.toByte(), 0, 0, 0, 0x12, 0x34, 0x56, 0x78) + payload
    }

    /** A valid LZO1X stream of only literals. */
    private fun lzoLiterals(raw: ByteArray): ByteArray {
        val end = byteArrayOf(0x11, 0, 0)
        if (raw.size <= 238) return byteArrayOf((17 + raw.size).toByte()) + raw + end
        var n = raw.size - 18
        var zeros = 0
        while (n > 255) {
            n -= 255
            zeros++
        }
        return byteArrayOf(0) + ByteArray(zeros) + byteArrayOf(n.toByte()) + raw + end
    }

    /** The inverse of MDict's key index scrambling, applied after the 8-byte block header. */
    private fun encrypt(block: ByteArray) {
        val key = Ripemd128.digest(block.copyOfRange(4, 8) + byteArrayOf(0x95.toByte(), 0x36, 0, 0))
        var previous = 0x36
        for (i in 8 until block.size) {
            val j = i - 8
            val x = (block[i].toInt() xor previous xor (j and 0xFF) xor key[j % key.size].toInt()) and 0xFF
            val c = ((x ushr 4) or (x shl 4)) and 0xFF
            block[i] = c.toByte()
            previous = c
        }
    }
}
