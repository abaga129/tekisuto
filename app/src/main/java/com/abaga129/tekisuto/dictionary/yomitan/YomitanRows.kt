package com.abaga129.tekisuto.dictionary.yomitan

import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.data.db.entity.WordFrequencyEntity
import com.abaga129.tekisuto.data.db.entity.WordPitchAccentEntity

/**
 * Parses rows of Yomitan bank files (format 3, with the older list-style tags also accepted).
 *
 * term_bank row: `[term, reading, definitionTags, rules, score, glossary, sequence, termTags]`
 * where tags and rules are space-separated strings.
 *
 * term_meta_bank row: `[term, "freq", data]` or `[term, "pitch", data]`.
 */
object YomitanRows {

    private val PART_OF_SPEECH = Regex(
        "^(v[0-9a-z]*(-[a-z]+)*|adj(-[a-z]+)*|n(-[a-z]+)*|adv(-to)?|prt|conj|pn|aux(-[a-z]+)*|exp|int|pref|prefix|suf|suffix|ctr|cop)$",
        RegexOption.IGNORE_CASE,
    )

    fun term(row: List<Any?>, dictionaryId: Long): DictionaryEntryEntity? {
        val term = row.getOrNull(0) as? String ?: return null
        if (term.isBlank()) return null
        val definitionTags = tags(row.getOrNull(2))
        val rules = tags(row.getOrNull(3))
        val termTags = tags(row.getOrNull(7))
        val (definition, isHtml) = YomitanContentParser.parseDefinitions(row.getOrNull(5))
        return DictionaryEntryEntity(
            dictionaryId = dictionaryId,
            term = term,
            reading = row.getOrNull(1) as? String ?: "",
            definition = definition,
            partOfSpeech = (definitionTags + rules).filter { PART_OF_SPEECH.matches(it) }.distinct().joinToString(", "),
            tags = (definitionTags + termTags).distinct(),
            isHtmlContent = isHtml,
        )
    }

    /**
     * Frequency data is a number, a numeric string, `{value, displayValue}`, or
     * `{reading, frequency}` where frequency is either of the first forms.
     */
    fun frequency(row: List<Any?>, dictionaryId: Long): WordFrequencyEntity? {
        val term = row.getOrNull(0) as? String ?: return null
        if (row.getOrNull(1) != "freq") return null
        val data = row.getOrNull(2)
        val reading = (data as? Map<*, *>)?.get("reading") as? String
        val value = if (data is Map<*, *> && "frequency" in data) data["frequency"] else data
        val (rank, display) = when (value) {
            is Number -> value.toInt() to null
            is String -> (value.toIntOrNull() ?: return null) to null
            is Map<*, *> -> {
                val number = when (val v = value["value"]) {
                    is Number -> v.toInt()
                    is String -> v.toIntOrNull()
                    else -> null
                } ?: return null
                number to (value["displayValue"] as? String)
            }
            else -> return null
        }
        return WordFrequencyEntity(dictionaryId = dictionaryId, word = term, reading = reading, frequency = rank, displayValue = display)
    }

    /**
     * Pitch data is `{reading, pitches: [{position, ...}]}`. All positions are kept,
     * comma-separated. Older `[term, "pitch", reading, position]` rows are accepted too.
     */
    fun pitchAccent(row: List<Any?>, dictionaryId: Long): WordPitchAccentEntity? {
        val term = row.getOrNull(0) as? String ?: return null
        if (row.getOrNull(1) != "pitch") return null
        val (reading, positions) = when (val data = row.getOrNull(2)) {
            is Map<*, *> -> {
                val positions = (data["pitches"] as? List<*>).orEmpty()
                    .mapNotNull { ((it as? Map<*, *>)?.get("position") as? Number)?.toInt() }
                (data["reading"] as? String ?: term) to positions.distinct().joinToString(",")
            }
            is String -> data to (row.getOrNull(3)?.let(::numberText) ?: return null)
            is Number -> term to numberText(data)
            else -> return null
        }
        if (positions.isEmpty()) return null
        return WordPitchAccentEntity(dictionaryId = dictionaryId, word = term, reading = reading, pitchAccent = positions)
    }

    private fun numberText(value: Any): String = (value as? Number)?.toInt()?.toString() ?: value.toString()

    private fun tags(value: Any?): List<String> = when (value) {
        is String -> value.split(' ').filter { it.isNotBlank() }
        is List<*> -> value.filterIsInstance<String>().filter { it.isNotBlank() }
        else -> emptyList()
    }
}
