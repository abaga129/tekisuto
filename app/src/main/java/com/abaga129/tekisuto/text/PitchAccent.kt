package com.abaga129.tekisuto.text

/**
 * A Japanese pitch accent: the reading split into morae and the downstep position
 * (0 = heiban, no drop; n = pitch drops after the nth mora).
 */
data class PitchAccent(val morae: List<String>, val downstep: Int) {

    enum class Pattern(val japanese: String) {
        HEIBAN("平板型"),
        ATAMADAKA("頭高型"),
        NAKADAKA("中高型"),
        ODAKA("尾高型"),
    }

    val pattern: Pattern
        get() = when (downstep) {
            0 -> Pattern.HEIBAN
            1 -> Pattern.ATAMADAKA
            morae.size -> Pattern.ODAKA
            else -> Pattern.NAKADAKA
        }

    /** High (true) or low (false) for each mora. */
    val levels: List<Boolean>
        get() = morae.indices.map { i ->
            when (downstep) {
                0 -> i > 0
                1 -> i == 0
                else -> i in 1 until downstep
            }
        }

    /** The reading with "↓" after the mora where the pitch drops. */
    fun marked(): String = buildString {
        morae.forEachIndexed { i, mora ->
            append(mora)
            if (i + 1 == downstep) append('↓')
        }
    }

    companion object {
        private val SMALL_KANA = "ゃゅょぁぃぅぇぉゎャュョァィゥェォヮ".toSet()

        /**
         * Parses a dictionary value: a downstep number ("2"), the first of several ("2,3"),
         * or a marked reading ("か↓れー"). Returns null if [reading] is empty.
         */
        fun parse(reading: String, value: String): PitchAccent? {
            val morae = splitMorae(reading)
            if (morae.isEmpty()) return null
            val downstep = when {
                '↓' in value -> splitMorae(value.substringBefore('↓')).size
                else -> value.split(',', ' ', '/').firstNotNullOfOrNull { it.trim().toIntOrNull() } ?: 0
            }
            return PitchAccent(morae, downstep.coerceIn(0, morae.size))
        }

        /** Splits kana into morae: a small ゃ/ゅ/ょ (etc.) joins the preceding kana. */
        fun splitMorae(text: String): List<String> {
            val morae = mutableListOf<String>()
            for (char in text) {
                if (char in SMALL_KANA && morae.isNotEmpty()) {
                    morae[morae.lastIndex] = morae.last() + char
                } else {
                    morae += char.toString()
                }
            }
            return morae
        }
    }
}
