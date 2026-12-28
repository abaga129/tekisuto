package com.abaga129.tekisuto.dictionary.formats

/**
 * HTML helpers for imported definitions. Definitions are shown with [android.text.Html], which
 * prints the text of tags it doesn't know, so anything that isn't content is removed here.
 */
object DictionaryHtml {

    private val NON_CONTENT = listOf(
        Regex("<head\\b.*?</head\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("<script\\b.*?</script\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("<style\\b.*?</style\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        // Images, sounds and stylesheets live in companion files (.mdd, res/) that aren't imported.
        Regex("</?(?:link|meta|img|audio|source|video|object|embed|html|body|!doctype)\\b[^>]*>", RegexOption.IGNORE_CASE),
    )
    private val TAG = Regex("<[^>]*>")
    private val LINE_BREAK = Regex("<br\\s*/?>|</p\\s*>|</div\\s*>|</li\\s*>", RegexOption.IGNORE_CASE)
    private val ENTITY = Regex("&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z]+);")
    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    )

    /** Removes the parts of [html] that aren't readable content, and NUL padding. */
    fun clean(html: String): String =
        NON_CONTENT.fold(html.replace("\u0000", "")) { text, pattern -> text.replace(pattern, "") }.trim()

    /** Escapes [text] for use inside HTML, keeping its line breaks. */
    fun escape(text: String): String = buildString(text.length + 16) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\n' -> append("<br>")
                '\r' -> Unit
                else -> append(c)
            }
        }
    }

    /** [html] as plain text: line breaks kept, tags dropped, entities decoded. */
    fun plainText(html: String): String =
        decodeEntities(html.replace(LINE_BREAK, "\n").replace(TAG, ""))
            .lines().joinToString("\n") { it.trim() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    /** Decodes the common named entities and every numeric one. Unknown names are kept as is. */
    fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        return ENTITY.replace(text) { match ->
            val name = match.groupValues[1]
            when {
                name.startsWith("#x") || name.startsWith("#X") -> codePoint(name.substring(2).toIntOrNull(16))
                name.startsWith("#") -> codePoint(name.substring(1).toIntOrNull())
                else -> NAMED[name.lowercase()]
            } ?: match.value
        }
    }

    private fun codePoint(value: Int?): String? =
        value?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
}
