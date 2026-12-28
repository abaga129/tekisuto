package com.abaga129.tekisuto.dictionary.formats

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream

/**
 * Reads StarDict dictionaries, the format KOReader uses: `name.ifo` (metadata), `name.idx`
 * (sorted headwords with the offset and size of their data), `name.dict` or dictzipped
 * `name.dict.dz` (the definitions), and an optional `name.syn` (synonyms pointing at idx entries).
 *
 * idx entries are a NUL-terminated UTF-8 word, then a big-endian offset (32-bit, or 64-bit
 * when `idxoffsetbits=64`) and a 32-bit size. Each definition is a list of typed fields: with
 * `sametypesequence` the types are given once in the .ifo; otherwise each field starts with its
 * type letter. Lowercase types are text (NUL-terminated unless last); uppercase types are binary
 * with a 32-bit size prefix (unless last).
 */
class StardictReader(private val ifo: File) : DictionaryReader {

    private val base = ifo.path.removeSuffix(".ifo")
    private val properties: Map<String, String> = ifo.readLines(Charsets.UTF_8)
        .mapNotNull { line -> line.indexOf('=').takeIf { it > 0 }?.let { line.substring(0, it).trim() to line.substring(it + 1).trim() } }
        .toMap()

    init {
        val first = ifo.useLines { it.firstOrNull().orEmpty() }
        if (!first.trim().removePrefix("﻿").startsWith("StarDict's dict ifo file")) {
            throw IOException("Not a StarDict dictionary: ${ifo.name} has no StarDict header")
        }
    }

    override val info: DictionaryInfo = run {
        // Some dictionaries say "lang=en-ru"; most don't say at all.
        val languages = properties["lang"].orEmpty().split('-', '_').filter { it.isNotBlank() }
        DictionaryInfo(
            title = properties["bookname"]?.takeIf { it.isNotBlank() } ?: ifo.nameWithoutExtension,
            author = properties["author"].orEmpty(),
            description = DictionaryHtml.plainText(properties["description"].orEmpty()),
            sourceLanguage = languages.getOrNull(0).orEmpty(),
            targetLanguage = languages.getOrNull(1).orEmpty(),
        )
    }

    private val sameTypes: String = properties["sametypesequence"].orEmpty()
    private val offsetSize: Int = if (properties["idxoffsetbits"] == "64") 8 else 4

    override suspend fun read(sink: EntrySink, onProgress: (Int) -> Unit) {
        val index = ByteBuffer.wrap(readPossiblyCompressed(sibling(".idx") ?: throw IOException("StarDict index (.idx) is missing")))
        val syn = sibling(".syn")
        val words = if (syn != null) ArrayList<String>() else null
        val dict = dictFile()
        RandomAccessFile(dict, "r").use { data ->
            var reported = -1
            while (index.remaining() > 0) {
                val word = readCString(index)
                if (index.remaining() < offsetSize + 4) break
                val offset = if (offsetSize == 8) index.long else index.int.toUInt().toLong()
                val size = index.int.toUInt().toLong().toInt()
                words?.add(word)
                val bytes = ByteArray(size)
                data.seek(offset)
                data.readFully(bytes)
                val term = word.trim()
                if (term.isNotEmpty()) {
                    definition(bytes)?.let { (text, isHtml) -> sink.entry(term, text, isHtml) }
                }
                val progress = index.position() * (if (syn != null) 90 else 100) / maxOf(1, index.limit())
                if (progress != reported) {
                    reported = progress
                    onProgress(progress)
                }
            }
        }
        if (syn != null && words != null) {
            val synonyms = ByteBuffer.wrap(readPossiblyCompressed(syn))
            while (synonyms.remaining() > 0) {
                val form = readCString(synonyms).trim()
                if (synonyms.remaining() < 4) break
                val term = words.getOrNull(synonyms.int)?.trim() ?: continue
                if (form.isNotEmpty() && !form.equals(term, ignoreCase = true)) sink.form(form, term)
            }
        }
        onProgress(100)
    }

    /** The file next to the .ifo with [extension], also accepted gzip- or dict-compressed. */
    private fun sibling(extension: String): File? =
        listOf("", ".gz", ".dz").map { File(base + extension + it) }.firstOrNull { it.isFile }

    /** The .dict file, decompressing a .dict.dz next to it (dictzip is gzip with an index). */
    private fun dictFile(): File {
        File("$base.dict").takeIf { it.isFile }?.let { return it }
        val compressed = sibling(".dict") ?: throw IOException("StarDict data (.dict or .dict.dz) is missing")
        val target = File("$base.dict")
        GZIPInputStream(compressed.inputStream().buffered()).use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    private fun readPossiblyCompressed(file: File): ByteArray =
        if (file.name.endsWith(".gz") || file.name.endsWith(".dz")) {
            GZIPInputStream(file.inputStream().buffered()).use { it.readBytes() }
        } else {
            file.readBytes()
        }

    private fun readCString(buffer: ByteBuffer): String {
        val start = buffer.position()
        var end = start
        while (end < buffer.limit() && buffer.get(end) != 0.toByte()) end++
        buffer.position(minOf(end + 1, buffer.limit()))
        return String(buffer.array(), start, end - start, Charsets.UTF_8)
    }

    /** The entry's fields as one definition: plain text for a lone text field, otherwise HTML. */
    private fun definition(bytes: ByteArray): Pair<String, Boolean>? {
        val fields = fields(ByteBuffer.wrap(bytes)).filter { it.first.isLowerCase() }
        if (fields.isEmpty()) return null
        if (fields.size == 1 && fields[0].first == 'm') return fields[0].second.trim().takeIf { it.isNotEmpty() }?.let { it to false }
        val html = fields.mapNotNull { (type, text) -> StardictMarkup.toHtml(type, text).takeIf { it.isNotBlank() } }
            .joinToString("<br>")
        return html.takeIf { it.isNotBlank() }?.let { it to true }
    }

    /** (type, text) for each field; binary fields get empty text. */
    private fun fields(data: ByteBuffer): List<Pair<Char, String>> {
        val fields = ArrayList<Pair<Char, String>>()
        if (sameTypes.isNotEmpty()) {
            sameTypes.forEachIndexed { i, type -> fields += field(type, data, isLast = i == sameTypes.lastIndex) }
        } else {
            while (data.remaining() > 0) {
                val type = (data.get().toInt() and 0xFF).toChar()
                fields += field(type, data, isLast = false)
            }
        }
        return fields
    }

    private fun field(type: Char, data: ByteBuffer, isLast: Boolean): Pair<Char, String> {
        if (type.isUpperCase()) {
            val size = if (isLast) data.remaining() else minOf(if (data.remaining() >= 4) data.int else 0, data.remaining())
            data.position(data.position() + size)
            return type to ""
        }
        if (isLast) {
            val text = String(data.array(), data.position(), data.remaining(), Charsets.UTF_8)
            data.position(data.limit())
            return type to text.trimEnd('\u0000')
        }
        return type to readCString(data)
    }
}

/** Turns StarDict field types into HTML that [android.text.Html] can show. */
internal object StardictMarkup {

    private val XDXF = listOf(
        Regex("<k>(.*?)</k>", RegexOption.DOT_MATCHES_ALL) to "<b>$1</b>",
        Regex("<tr>(.*?)</tr>", RegexOption.DOT_MATCHES_ALL) to "[$1]",
        Regex("<(abr|abbr|pos|gr|ex|co)>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL) to "<i>$2</i>",
        Regex("<kref[^>]*>(.*?)</kref>", RegexOption.DOT_MATCHES_ALL) to "<u>$1</u>",
        Regex("<c\\s+c=\"([^\"]*)\">(.*?)</c>", RegexOption.DOT_MATCHES_ALL) to "<font color=\"$1\">$2</font>",
        Regex("<c>(.*?)</c>", RegexOption.DOT_MATCHES_ALL) to "<font color=\"green\">$1</font>",
        Regex("<rref[^>]*>.*?</rref>", RegexOption.DOT_MATCHES_ALL) to "",
        Regex("</?(ar|def|dtrn|deftext|iref|sr|opt|categ|mrkd|nu|su|di)\\b[^>]*>") to "",
    )

    fun toHtml(type: Char, text: String): String = when (type) {
        'h' -> DictionaryHtml.clean(text)
        'g' -> DictionaryHtml.clean(text).replace("\n", "<br>") // Pango markup is mostly HTML-like
        'x' -> XDXF.fold(DictionaryHtml.clean(text)) { html, (pattern, replacement) -> html.replace(pattern, replacement) }
            .replace("\n", "<br>")
        't' -> "[" + DictionaryHtml.escape(text.trim()) + "]"
        'k' -> DictionaryHtml.escape(DictionaryHtml.plainText(text))
        'r', 'n' -> ""
        else -> DictionaryHtml.escape(text.trim()) // m, l, y, w and unknown text types
    }
}
