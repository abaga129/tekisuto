package com.abaga129.tekisuto.dictionary.formats

/** Keeps everything a reader sends, for assertions. */
class CollectingSink : EntrySink {
    data class Entry(val term: String, val definition: String, val isHtml: Boolean)

    val entries = ArrayList<Entry>()
    val forms = ArrayList<Pair<String, String>>()

    override suspend fun entry(term: String, definition: String, isHtml: Boolean) {
        entries += Entry(term, definition, isHtml)
    }

    override suspend fun form(form: String, term: String) {
        forms += form to term
    }

    fun definitionOf(term: String): String? = entries.firstOrNull { it.term == term }?.definition
}
