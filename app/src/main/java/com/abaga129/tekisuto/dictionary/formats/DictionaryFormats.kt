package com.abaga129.tekisuto.dictionary.formats

import java.io.File
import java.io.IOException

/** What an unpacked dictionary turned out to be. */
sealed interface DetectedDictionary {
    /** A Yomitan dictionary: index.json and JSON banks. */
    data class Yomitan(val dir: File) : DetectedDictionary

    /** Any other supported format, ready to read. */
    data class Other(val format: String, val reader: DictionaryReader) : DetectedDictionary
}

object DictionaryFormats {

    /** Formats Tekisuto can import, for error messages. */
    const val SUPPORTED = "Yomitan (.zip), MDict (.mdx), StarDict (.ifo/.idx/.dict, as used by KOReader) or Kobo (dicthtml .zip)"

    /**
     * Works out the format of the dictionary unpacked into [dir]. [fileName] is the picked file's
     * name, used for a title when the dictionary has none.
     *
     * @throws IOException if nothing in [dir] is a dictionary Tekisuto can read
     */
    fun detect(dir: File, fileName: String): DetectedDictionary {
        if (File(dir, "index.json").isFile) return DetectedDictionary.Yomitan(dir)
        val files = dir.walkTopDown().filter { it.isFile }.toList()

        files.filter { it.name.endsWith(".mdx", ignoreCase = true) }.maxByOrNull { it.length() }?.let { mdx ->
            return DetectedDictionary.Other("MDict", MdictReader(mdx, mdx.nameWithoutExtension.ifBlank { baseName(fileName) }))
        }
        files.filter { it.name.endsWith(".ifo", ignoreCase = true) }.maxByOrNull { it.length() }?.let { ifo ->
            return DetectedDictionary.Other("StarDict", StardictReader(ifo))
        }
        if (KoboReader.recognizes(dir)) return DetectedDictionary.Other("Kobo", KoboReader(dir, fileName))

        // A Yomitan dictionary zipped inside a folder.
        files.firstOrNull { it.name == "index.json" }?.let { return DetectedDictionary.Yomitan(it.parentFile!!) }

        if (files.any { it.name.endsWith(".mdd", ignoreCase = true) }) {
            throw IOException("That's an MDict resource file (.mdd). Import the .mdx file instead.")
        }
        throw IOException("Unrecognized dictionary. Tekisuto can import $SUPPORTED.")
    }

    private fun baseName(fileName: String): String =
        File(fileName).name.substringBefore('.').ifBlank { "Dictionary" }
}
