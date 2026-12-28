package com.abaga129.tekisuto.dictionary.formats

import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Reads Kobo "dicthtml" dictionaries (dicthtml-xx.zip / dicthtml-xx-yy.zip), unpacked.
 *
 * Entries are spread over gzip-compressed HTML files named after their first letters (`ab.html`,
 * `su.html`, …). Each entry is
 * `<w><a name="headword"/>definition…<var><variant name="form"/>…</var></w>`, where the variants
 * are inflections that should find the headword. `words` (a MARISA trie of every headword and
 * variant) is Kobo's lookup index and isn't needed, since every word is also in the HTML.
 * Kobo's own encrypted dictionaries can't be read.
 */
class KoboReader(private val dir: File, fileName: String) : DictionaryReader {

    private val files: List<File> = htmlFiles(dir).sortedBy { it.name }

    override val info: DictionaryInfo = info(fileName)

    override suspend fun read(sink: EntrySink, onProgress: (Int) -> Unit) {
        var sawEntry = false
        files.forEachIndexed { index, file ->
            val html = text(file)
            var position = 0
            while (true) {
                val start = html.indexOf("<w>", position)
                if (start < 0) break
                val end = html.indexOf("</w>", start).let { if (it < 0) html.length else it }
                position = end + 4
                sawEntry = true
                parse(html.substring(start + 3, end), sink)
            }
            onProgress((index + 1) * 100 / files.size)
        }
        if (!sawEntry && files.isNotEmpty()) {
            throw IOException("No entries found: this Kobo dictionary may be encrypted, which isn't supported")
        }
    }

    private suspend fun parse(body: String, sink: EntrySink) {
        val anchor = ANCHOR.find(body) ?: return
        val term = DictionaryHtml.decodeEntities(anchor.groupValues[2]).trim()
        if (term.isEmpty()) return

        var definition = body.removeRange(anchor.range)
        val variants = LinkedHashSet<String>()
        VARIANTS.findAll(definition).forEach { block ->
            VARIANT.findAll(block.value).forEach { variants += DictionaryHtml.decodeEntities(it.groupValues[2]).trim() }
        }
        definition = DictionaryHtml.clean(definition.replace(VARIANTS, ""))

        sink.entry(term, definition, isHtml = true)
        variants.filter { it.isNotEmpty() && !it.equals(term, ignoreCase = true) }.forEach { sink.form(it, term) }
    }

    /** Kobo names dictionaries `dicthtml-<language>` or `dicthtml-<from>-<to>`. */
    private fun info(fileName: String): DictionaryInfo {
        val base = File(fileName).name.substringBeforeLast('.')
        val languages = base.removePrefix("dicthtml").trim('-', '_').split('-', '_').filter { it.isNotEmpty() }
        val source = languages.getOrNull(0).orEmpty()
        val target = languages.getOrNull(1) ?: source
        fun name(code: String) = Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
        val title = when {
            source.isEmpty() -> base.ifBlank { "Kobo dictionary" }
            source == target -> "${name(source)} dictionary (Kobo)"
            else -> "${name(source)}–${name(target)} dictionary (Kobo)"
        }
        return DictionaryInfo(title = title, sourceLanguage = source, targetLanguage = target)
    }

    companion object {
        private val ANCHOR = Regex("""<a\s+name\s*=\s*(["'])(.*?)\1\s*/?>(?:\s*</a>)?""", RegexOption.IGNORE_CASE)
        private val VARIANTS = Regex("<var>.*?</var>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val VARIANT = Regex("""<variant\s+name\s*=\s*(["'])(.*?)\1""", RegexOption.IGNORE_CASE)

        private fun text(file: File): String {
            val bytes = file.readBytes()
            val isGzip = bytes.size > 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()
            val html = if (isGzip) GZIPInputStream(bytes.inputStream()).use { it.readBytes() } else bytes
            return String(html, Charsets.UTF_8)
        }

        fun htmlFiles(dir: File): List<File> =
            dir.walkTopDown().filter { it.isFile && it.name.endsWith(".html", ignoreCase = true) }.toList()

        /** True when [dir] holds a Kobo dictionary: its `words` index, or HTML files of `<w>` entries. */
        fun recognizes(dir: File): Boolean {
            val html = htmlFiles(dir)
            if (html.isEmpty()) return false
            if (dir.walkTopDown().any { it.isFile && it.name == "words" }) return true
            return runCatching { "<w>" in text(html.minBy { it.length() }) }.getOrDefault(false)
        }
    }
}
