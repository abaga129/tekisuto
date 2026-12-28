package com.abaga129.tekisuto.dictionary.formats

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/** Unpacks a picked dictionary file, whatever it is packed in, into a directory. */
object DictionaryFiles {

    /**
     * Unpacks [input] into [dir]: zip and tar archives are extracted (tar optionally gzip, bzip2
     * or xz compressed), a lone compressed file is decompressed, and anything else (such as an
     * .mdx) is copied as is under [name]. Entries that would land outside [dir] are rejected.
     */
    fun unpack(input: InputStream, name: String, dir: File) {
        dir.mkdirs()
        val fileName = File(name).name.ifBlank { "dictionary" }
        val stream = input.buffered(BUFFER)
        when (magic(stream)) {
            Magic.ZIP -> unzip(stream, dir)
            Magic.GZIP -> unpackDecompressed(GZIPInputStream(stream, BUFFER).buffered(BUFFER), fileName.withoutExtension(), dir)
            Magic.BZIP2 -> unpackDecompressed(BZip2CompressorInputStream(stream, true).buffered(BUFFER), fileName.withoutExtension(), dir)
            Magic.XZ -> unpackDecompressed(XZCompressorInputStream(stream, true).buffered(BUFFER), fileName.withoutExtension(), dir)
            Magic.TAR -> untar(stream, dir)
            Magic.OTHER -> File(dir, fileName).outputStream().use { stream.copyTo(it, BUFFER) }
        }
    }

    private enum class Magic { ZIP, GZIP, BZIP2, XZ, TAR, OTHER }

    /** Identifies [stream] from its first bytes, leaving it where it was. */
    private fun magic(stream: BufferedInputStream): Magic {
        stream.mark(TAR_HEADER)
        val head = ByteArray(TAR_HEADER)
        var read = 0
        while (read < head.size) {
            val n = stream.read(head, read, head.size - read)
            if (n < 0) break
            read += n
        }
        stream.reset()
        fun startsWith(vararg bytes: Int) = read >= bytes.size && bytes.indices.all { head[it] == bytes[it].toByte() }
        return when {
            startsWith(0x50, 0x4B, 0x03, 0x04) -> Magic.ZIP
            startsWith(0x1F, 0x8B) -> Magic.GZIP
            startsWith(0x42, 0x5A, 0x68) -> Magic.BZIP2
            startsWith(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) -> Magic.XZ
            read >= 262 && String(head, 257, 5, Charsets.US_ASCII) == "ustar" -> Magic.TAR
            else -> Magic.OTHER
        }
    }

    /** A decompressed stream is either a tar archive or a single file named [name]. */
    private fun unpackDecompressed(stream: BufferedInputStream, name: String, dir: File) {
        if (magic(stream) == Magic.TAR) {
            untar(stream, dir)
        } else {
            File(dir, name.ifBlank { "dictionary" }).outputStream().use { stream.copyTo(it, BUFFER) }
        }
    }

    private fun unzip(stream: InputStream, dir: File) {
        ZipInputStream(stream).use { zip ->
            generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
                target(dir, entry.name).outputStream().use { zip.copyTo(it, BUFFER) }
            }
        }
    }

    private fun untar(stream: InputStream, dir: File) {
        TarArchiveInputStream(stream).use { tar ->
            generateSequence { tar.nextEntry }.filter { it.isFile }.forEach { entry ->
                target(dir, entry.name).outputStream().use { tar.copyTo(it, BUFFER) }
            }
        }
    }

    private fun target(dir: File, entryName: String): File {
        val root = dir.canonicalPath + File.separator
        val target = File(dir, entryName)
        if (!target.canonicalPath.startsWith(root)) throw IOException("Bad archive entry: $entryName")
        target.parentFile?.mkdirs()
        return target
    }

    /** "x.tar.gz" → "x.tar", "words.dz" → "words". */
    private fun String.withoutExtension(): String = substringBeforeLast('.', this)

    private const val BUFFER = 64 * 1024

    /** Enough to see the "ustar" magic at offset 257. */
    private const val TAR_HEADER = 512
}
