package com.abaga129.tekisuto

import android.os.SystemClock
import android.util.Log
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.data.db.entity.WordFrequencyEntity
import com.abaga129.tekisuto.data.db.entity.WordPitchAccentEntity
import com.abaga129.tekisuto.support.AppTest
import com.abaga129.tekisuto.support.TestApp
import com.abaga129.tekisuto.support.TestApp.hooks
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * Lookups against a dictionary the size of JMdict (about 200,000 entries) plus a frequency
 * list and a pitch accent dictionary of similar size. Each search must stay well under a
 * second; timings are logged under the tag "TekisutoBench".
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class LookupPerformanceTest : AppTest() {

    private val random = Random(42)

    @Before
    fun seedLargeDictionary(): Unit = runBlocking {
        val db = hooks.database()
        val start = SystemClock.elapsedRealtime()
        val dictionaryId = hooks.dictionaries().saveDictionary(
            DictionaryMetadataEntity(title = "Big", author = "", description = "", sourceLanguage = "ja", targetLanguage = "en"),
        )
        val frequencyId = hooks.dictionaries().saveDictionary(
            DictionaryMetadataEntity(title = "Big Frequencies", author = "", description = "", sourceLanguage = "ja", targetLanguage = "ja"),
        )
        val pitchId = hooks.dictionaries().saveDictionary(
            DictionaryMetadataEntity(title = "Big Pitch", author = "", description = "", sourceLanguage = "ja", targetLanguage = "ja"),
        )
        val profileId = TestApp.activeProfile().id
        listOf(dictionaryId, frequencyId, pitchId).forEach { hooks.dictionaries().addToProfile(profileId, it) }

        // Real words first so the searches below have known answers.
        val known = listOf("猫" to "ねこ", "食べる" to "たべる", "日本語" to "にほんご", "勉強" to "べんきょう", "好き" to "すき")
        val words = known + List(ENTRIES - known.size) { randomTerm() to randomReading() }

        words.chunked(BATCH).forEachIndexed { batch, chunk ->
            db.withTransaction {
                db.dictionaryDao().insertAll(
                    chunk.mapIndexed { i, (term, reading) ->
                        DictionaryEntryEntity(
                            dictionaryId = dictionaryId,
                            term = term,
                            reading = reading,
                            definition = definition(batch * BATCH + i, term),
                            partOfSpeech = "n",
                        )
                    },
                )
                db.wordFrequencyDao().insertAll(
                    chunk.mapIndexed { i, (term, reading) ->
                        WordFrequencyEntity(dictionaryId = frequencyId, word = term, reading = reading, frequency = batch * BATCH + i + 1)
                    },
                )
                db.wordPitchAccentDao().insertAll(
                    chunk.map { (term, reading) ->
                        WordPitchAccentEntity(dictionaryId = pitchId, word = term, reading = reading, pitchAccent = random.nextInt(0, 4).toString())
                    },
                )
            }
        }
        Log.i(TAG, "Seeded ${words.size} entries, frequencies and pitch accents in ${SystemClock.elapsedRealtime() - start} ms")
    }

    /**
     * Times [block], repeating it once when the first run was quick (so caches are warm) and
     * giving up after a minute, when the result is reported as [TIMED_OUT].
     */
    private fun timed(label: String, block: suspend () -> Int): Long = runBlocking {
        suspend fun once(): Pair<Long, Int?> {
            val start = SystemClock.elapsedRealtime()
            val results = withTimeoutOrNull(60_000) { block() }
            return (if (results == null) TIMED_OUT else SystemClock.elapsedRealtime() - start) to results
        }
        var (elapsed, results) = once()
        if (elapsed < 5_000) once().let { (e, r) -> elapsed = e; results = r }
        Log.i(TAG, "$label: ${if (elapsed == TIMED_OUT) "over 60 s" else "$elapsed ms"}, ${results ?: "?"} results")
        elapsed
    }

    @Test
    fun lookupsStayFastOnLargeDictionaries() {
        val profileId = TestApp.activeProfile().id
        val lookup = hooks.lookup()
        val timings = mapOf(
            "lookup 猫" to timed("lookup 猫") { lookup.search("猫", profileId).size },
            "lookup 食べる" to timed("lookup 食べる") { lookup.search("食べる", profileId).size },
            "lookup reading ねこ" to timed("lookup reading ねこ") { lookup.search("ねこ", profileId).size },
            "lookup single kana た" to timed("lookup single kana た") { lookup.search("た", profileId).size },
            "lookup English cat" to timed("lookup English cat") { lookup.search("cat", profileId).size },
            "browser 日本" to timed("browser 日本") { lookup.search("日本", profileId).size },
        )
        val slow = timings.filterValues { it > LIMIT_MS }
        assertTrue("lookups slower than $LIMIT_MS ms: $slow", slow.isEmpty())
    }

    private fun randomTerm(): String {
        val length = random.nextInt(1, 4)
        return buildString {
            repeat(length) { append(Char(0x4E00 + random.nextInt(0, 3000))) }
            if (random.nextInt(4) == 0) append(HIRAGANA[random.nextInt(HIRAGANA.length)])
        }
    }

    private fun randomReading(): String = buildString {
        repeat(random.nextInt(2, 7)) { append(HIRAGANA[random.nextInt(HIRAGANA.length)]) }
    }

    /** About 25 English-like words; a few hundred entries mention "cat". */
    private fun definition(index: Int, term: String): String = buildString {
        if (term == "猫") append("cat; ")
        if (index % 997 == 0) append("catalogue; ")
        repeat(25) { append(VOCABULARY[random.nextInt(VOCABULARY.size)]).append(' ') }
    }.trim()

    private companion object {
        const val TAG = "TekisutoBench"
        const val ENTRIES = 200_000
        const val BATCH = 5_000
        const val LIMIT_MS = 500L
        const val TIMED_OUT = Long.MAX_VALUE
        const val HIRAGANA = "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをん"
        val VOCABULARY = listOf(
            "to", "go", "eat", "drink", "house", "large", "small", "person", "time", "water", "fire", "tree",
            "mountain", "river", "sky", "rain", "snow", "book", "write", "read", "speak", "listen", "see",
            "walk", "run", "fast", "slow", "red", "blue", "white", "black", "old", "new", "high", "low",
            "money", "work", "rest", "school", "teacher", "student", "friend", "family", "city", "country",
        ) + List(400) { "word$it" }
    }
}
