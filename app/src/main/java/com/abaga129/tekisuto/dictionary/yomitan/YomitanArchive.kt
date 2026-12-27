package com.abaga129.tekisuto.dictionary.yomitan

import android.content.Context
import android.net.Uri
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import okio.buffer
import okio.source
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/** An unzipped Yomitan dictionary. Call [close] to delete the extracted files. */
class YomitanArchive private constructor(private val dir: File) : AutoCloseable {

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

    override fun close() {
        dir.deleteRecursively()
    }

    companion object {
        private val moshi = Moshi.Builder().build()

        /** Unzips [uri] into the cache directory. Entries that would escape it are rejected. */
        fun extract(context: Context, uri: Uri): YomitanArchive {
            val dir = File(context.cacheDir, "yomitan_${System.currentTimeMillis()}").apply { mkdirs() }
            val root = dir.canonicalPath + File.separator
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Couldn't open the dictionary file")
                ZipInputStream(input.buffered()).use { zip ->
                    generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
                        val target = File(dir, entry.name)
                        if (!target.canonicalPath.startsWith(root)) throw IOException("Bad zip entry: ${entry.name}")
                        target.parentFile?.mkdirs()
                        target.outputStream().use { zip.copyTo(it) }
                    }
                }
            } catch (e: Exception) {
                dir.deleteRecursively()
                throw e
            }
            return YomitanArchive(dir)
        }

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
