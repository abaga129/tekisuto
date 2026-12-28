package com.abaga129.tekisuto.dictionary.yomitan

import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import okio.buffer
import okio.source
import java.io.File
import java.io.IOException

/** An unpacked Yomitan dictionary in [dir]. The caller owns (and deletes) the directory. */
class YomitanArchive(private val dir: File) {

    val index: YomitanIndexInfo by lazy {
        val file = File(dir, "index.json")
        if (!file.exists()) throw IOException("Not a Yomitan dictionary: index.json is missing")
        moshi.adapter(YomitanIndexInfo::class.java).fromJson(file.readText())
            ?: throw IOException("index.json is empty")
    }

    /** term_bank_N.json files, in numeric order. */
    val termBanks: List<File> get() = banks("term_bank_")

    /** term_meta_bank_N.json files (frequency and pitch accent), in numeric order. */
    val termMetaBanks: List<File> get() = banks("term_meta_bank_")

    private fun banks(prefix: String): List<File> =
        dir.walkTopDown()
            .filter { it.isFile && it.name.startsWith(prefix) && it.name.endsWith(".json") }
            .sortedBy { it.name.removePrefix(prefix).removeSuffix(".json").toIntOrNull() ?: Int.MAX_VALUE }
            .toList()

    companion object {
        private val moshi = Moshi.Builder().build()

        /**
         * Streams the rows of a bank file (a top-level JSON array of arrays) in chunks, so
         * large banks never load into memory at once. Numbers arrive as [Double].
         */
        suspend fun readRows(file: File, chunkSize: Int, onChunk: suspend (List<List<Any?>>) -> Unit) {
            JsonReader.of(file.source().buffer()).use { reader ->
                val chunk = ArrayList<List<Any?>>(chunkSize)
                reader.beginArray()
                while (reader.hasNext()) {
                    (reader.readJsonValue() as? List<*>)?.let { chunk += it }
                    if (chunk.size >= chunkSize) {
                        onChunk(chunk.toList())
                        chunk.clear()
                    }
                }
                reader.endArray()
                if (chunk.isNotEmpty()) onChunk(chunk)
            }
        }
    }
}
