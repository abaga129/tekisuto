package com.abaga129.tekisuto.dictionary.formats

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.zip.Inflater

/**
 * Reads MDict .mdx dictionaries (engine versions 1.2 and 2.x).
 *
 * Layout, all numbers big-endian:
 * - header: u32 length, an XML `<Dictionary …/>` tag in UTF-16LE, u32 checksum;
 * - key section: counts, a compressed index of key blocks, then key blocks, each holding
 *   `(record offset, NUL-terminated key)` pairs in order;
 * - record section: counts, the size of every record block, then the blocks. A key's record
 *   runs from its offset to the next key's, in the concatenated decompressed blocks.
 *
 * Blocks start with a u32 compression type (0 none, 1 LZO, 2 zlib) and a checksum. Numbers are
 * 8 bytes from version 2.0 and 4 bytes before. A record of `@@@LINK=target` redirects the key to
 * another entry; those become forms. Keys and records are streamed side by side, so the whole
 * dictionary is never in memory.
 */
class MdictReader(private val file: File, fallbackTitle: String) : DictionaryReader {

    private val header: Map<String, String>
    private val headerEnd: Long
    private val version: Double
    private val charset: Charset
    private val unitSize: Int

    init {
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.readInt()
            if (length <= 0 || length > MAX_HEADER) throw IOException("Not an MDict file: bad header")
            val bytes = ByteArray(length).also { raf.readFully(it) }
            val text = if (length > 1 && bytes[1] == 0.toByte()) String(bytes, Charsets.UTF_16LE) else String(bytes, Charsets.UTF_8)
            if (!text.trimStart().startsWith("<Dictionary") && !text.trimStart().startsWith("<Library_Data")) {
                throw IOException("Not an MDict file: no <Dictionary> header")
            }
            header = ATTRIBUTE.findAll(text).associate { it.groupValues[1] to DictionaryHtml.decodeEntities(it.groupValues[2]) }
            headerEnd = 4L + length + 4 // + checksum
        }
        version = header["GeneratedByEngineVersion"]?.toDoubleOrNull() ?: 2.0
        if (version >= 3.0) throw IOException("MDict version $version files aren't supported yet")
        charset = when (val name = header["Encoding"].orEmpty().trim().uppercase()) {
            "", "UTF-8", "UTF8" -> Charsets.UTF_8
            "UTF-16", "UTF16" -> Charsets.UTF_16LE
            "GBK", "GB2312" -> Charset.forName("GB18030")
            else -> runCatching { Charset.forName(name) }.getOrElse { throw IOException("Unsupported MDict encoding: $name") }
        }
        unitSize = if (charset == Charsets.UTF_16LE) 2 else 1
    }

    override val info: DictionaryInfo = DictionaryInfo(
        title = header["Title"]?.trim()?.takeUnless { it.isEmpty() || it.startsWith("Title (No HTML") } ?: fallbackTitle,
        description = DictionaryHtml.plainText(header["Description"].orEmpty())
            .takeUnless { it.startsWith("Description (No HTML") }.orEmpty(),
    )

    private val encryption: Int = when (val value = header["Encrypted"].orEmpty().trim()) {
        "", "No", "no" -> 0
        "Yes", "yes" -> 1
        else -> value.toIntOrNull() ?: 0
    }
    private val isHtml = !header["Format"].equals("Text", ignoreCase = true)
    private val numberSize = if (version >= 2.0) 8 else 4

    override suspend fun read(sink: EntrySink, onProgress: (Int) -> Unit) {
        if (encryption and 1 != 0) throw IOException("This MDict file is encrypted with a registration code, which isn't supported")
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(headerEnd)
            val keySection = readKeySection(raf)
            val records = RecordBlocks(raf, keySection.recordSectionStart)
            val keys = keySection.keys(raf).iterator()
            var current = if (keys.hasNext()) keys.next() else return
            var reported = -1
            while (true) {
                val next = if (keys.hasNext()) keys.next() else null
                val record = records.read(current.offset, next?.offset)
                emit(current.key, record, sink)
                val progress = records.progress()
                if (progress != reported) {
                    reported = progress
                    onProgress(progress)
                }
                current = next ?: break
            }
        }
    }

    private suspend fun emit(key: String, record: ByteArray, sink: EntrySink) {
        val term = key.trim()
        if (term.isEmpty()) return
        val text = String(record, charset).trimEnd('\u0000', ' ', '\r', '\n')
        if (text.startsWith(LINK)) {
            val target = text.removePrefix(LINK).lineSequence().first().trim()
            if (target.isNotEmpty() && !target.equals(term, ignoreCase = true)) sink.form(term, target)
        } else if (text.isNotBlank()) {
            sink.entry(term, if (isHtml) DictionaryHtml.clean(text) else text, isHtml)
        }
    }

    private class Key(val offset: Long, val key: String)

    private inner class KeySection(
        val blockSizes: List<Long>,
        val keyBlocksStart: Long,
        val recordSectionStart: Long,
    ) {
        /** Every key in file order, one decompressed key block at a time. */
        fun keys(raf: RandomAccessFile): Sequence<Key> = sequence {
            var position = keyBlocksStart
            for ((compressed, decompressed) in blockSizes.chunked(2)) {
                raf.seek(position)
                val block = ByteArray(compressed.toInt()).also { raf.readFully(it) }
                position += compressed
                val data = ByteBuffer.wrap(decompress(block, decompressed.toInt()))
                while (data.remaining() > numberSize) {
                    val offset = data.number()
                    val start = data.position()
                    var end = start
                    while (end + unitSize <= data.limit() && !isTerminator(data, end)) end += unitSize
                    yield(Key(offset, String(data.array(), start, end - start, charset)))
                    data.position(minOf(end + unitSize, data.limit()))
                }
            }
        }

        private fun isTerminator(data: ByteBuffer, at: Int): Boolean =
            (0 until unitSize).all { data.get(at + it) == 0.toByte() }
    }

    private fun readKeySection(raf: RandomAccessFile): KeySection {
        val blockCount: Long
        val infoSize: Long
        val keyBlocksSize: Long
        var infoDecompressedSize = 0L
        if (version >= 2.0) {
            blockCount = raf.readLong()
            raf.readLong() // entry count
            infoDecompressedSize = raf.readLong()
            infoSize = raf.readLong()
            keyBlocksSize = raf.readLong()
            raf.readInt() // checksum
        } else {
            blockCount = raf.readInt().toUInt().toLong()
            raf.readInt()
            infoSize = raf.readInt().toUInt().toLong()
            keyBlocksSize = raf.readInt().toUInt().toLong()
        }
        val raw = ByteArray(infoSize.toInt()).also { raf.readFully(it) }
        val info = if (version >= 2.0) {
            if (encryption and 2 != 0) decryptKeyInfo(raw)
            decompress(raw, infoDecompressedSize.toInt())
        } else {
            raw
        }
        val keyBlocksStart = raf.filePointer
        return KeySection(blockSizes(info, blockCount), keyBlocksStart, keyBlocksStart + keyBlocksSize)
    }

    /** From the key block index: (compressed, decompressed) size of each key block, flattened. */
    private fun blockSizes(info: ByteArray, blockCount: Long): List<Long> {
        val data = ByteBuffer.wrap(info)
        val sizes = ArrayList<Long>(blockCount.toInt() * 2)
        val terminator = if (version >= 2.0) 1 else 0
        repeat(blockCount.toInt()) {
            data.number() // entries in the block
            repeat(2) { // first and last key
                val length = if (version >= 2.0) data.short.toInt() and 0xFFFF else data.get().toInt() and 0xFF
                data.position(data.position() + (length + terminator) * unitSize)
            }
            sizes += data.number()
            sizes += data.number()
        }
        return sizes
    }

    /** Record blocks, decompressed one at a time as keys move through them. */
    private inner class RecordBlocks(private val raf: RandomAccessFile, sectionStart: Long) {
        private val sizes: LongArray
        private var nextBlock = 0
        private var filePosition: Long
        private var block = ByteArray(0)
        private var blockStart = 0L

        init {
            raf.seek(sectionStart)
            val blockCount = readNumber().toInt()
            readNumber() // entries
            readNumber() // size of the block index
            readNumber() // size of all blocks
            sizes = LongArray(blockCount * 2) { readNumber() }
            filePosition = raf.filePointer
        }

        private fun readNumber(): Long = if (numberSize == 8) raf.readLong() else raf.readInt().toUInt().toLong()

        /** The bytes of the record from [start] to [end], or to the end of its block when [end] is null or past it. */
        fun read(start: Long, end: Long?): ByteArray {
            while (start >= blockStart + block.size) {
                if (nextBlock * 2 >= sizes.size) throw IOException("MDict record offset $start is past the last block")
                blockStart += block.size
                val compressed = sizes[nextBlock * 2]
                raf.seek(filePosition)
                val raw = ByteArray(compressed.toInt()).also { raf.readFully(it) }
                filePosition += compressed
                block = decompress(raw, sizes[nextBlock * 2 + 1].toInt())
                nextBlock++
            }
            val from = (start - blockStart).toInt()
            val to = if (end == null || end > blockStart + block.size || end < start) block.size else (end - blockStart).toInt()
            return block.copyOfRange(from, to)
        }

        fun progress(): Int = if (sizes.isEmpty()) 100 else nextBlock * 200 / sizes.size
    }

    private fun ByteBuffer.number(): Long = if (numberSize == 8) long else int.toUInt().toLong()

    /** Decrypts the key block index in place (`Encrypted="2"`): the key comes from its checksum. */
    private fun decryptKeyInfo(block: ByteArray) {
        val seed = block.copyOfRange(4, 8) + byteArrayOf(0x95.toByte(), 0x36, 0, 0)
        val key = Ripemd128.digest(seed)
        var previous = 0x36
        for (i in 8 until block.size) {
            val b = block[i].toInt() and 0xFF
            val swapped = ((b ushr 4) or (b shl 4)) and 0xFF
            block[i] = (swapped xor previous xor ((i - 8) and 0xFF) xor (key[(i - 8) % key.size].toInt() and 0xFF)).toByte()
            previous = b
        }
    }

    private fun decompress(block: ByteArray, size: Int): ByteArray {
        if (block.size < 8) throw IOException("Corrupt MDict block")
        val payload = block.copyOfRange(8, block.size)
        return when (val type = block[0].toInt() and 0x0F) {
            0 -> payload
            1 -> Lzo1x.decompress(payload, size)
            2 -> inflate(payload, size)
            else -> throw IOException("Unsupported MDict compression type $type")
        }
    }

    private fun inflate(data: ByteArray, size: Int): ByteArray {
        val inflater = Inflater()
        try {
            inflater.setInput(data)
            val out = ByteArray(size)
            var written = 0
            while (written < size && !inflater.finished()) {
                val n = inflater.inflate(out, written, size - written)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                written += n
            }
            if (written != size) throw IOException("Corrupt MDict block: expected $size bytes, got $written")
            return out
        } finally {
            inflater.end()
        }
    }

    private companion object {
        val ATTRIBUTE = Regex("""(\w+)\s*=\s*"([^"]*)"""")
        const val LINK = "@@@LINK="
        const val MAX_HEADER = 1 shl 20
    }
}
