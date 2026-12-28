package com.abaga129.tekisuto.dictionary.formats

/** What a dictionary file says about itself. Blank fields are unknown. */
data class DictionaryInfo(
    val title: String,
    val author: String = "",
    val description: String = "",
    val sourceLanguage: String = "",
    val targetLanguage: String = "",
)

/** Receives a dictionary's contents as a reader parses them. */
interface EntrySink {
    /** A headword and its definition. The same headword may come more than once (homographs). */
    suspend fun entry(term: String, definition: String, isHtml: Boolean)

    /** Looking up [form] (an inflection, variant spelling or redirect) should find the entries for [term]. */
    suspend fun form(form: String, term: String)
}

/** A dictionary in one of the non-Yomitan formats (MDict, StarDict, Kobo), read from unpacked files. */
interface DictionaryReader {
    val info: DictionaryInfo

    /** Streams every entry and form to [sink]. [onProgress] is called with 0–100. */
    suspend fun read(sink: EntrySink, onProgress: (Int) -> Unit = {})
}
