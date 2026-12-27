package com.abaga129.tekisuto.anki

import android.content.Context
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.dictionary.DictionaryMatch
import com.abaga129.tekisuto.speech.SpeechService
import com.abaga129.tekisuto.util.PitchAccentExportHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Builds a flashcard from a dictionary match (with audio and pitch accent when available) and sends it. */
@Singleton
class ExportToAnki @Inject constructor(
    @ApplicationContext private val context: Context,
    private val anki: AnkiRepository,
    private val speech: SpeechService,
    private val profiles: ProfileRepository,
) {
    /**
     * @param sentence the scanned text the word came from, for the context field
     * @param screenshot the image the word came from
     * @param translation a translation of [sentence]
     */
    suspend operator fun invoke(
        match: DictionaryMatch,
        sentence: String? = null,
        screenshot: File? = null,
        translation: String? = null,
    ): AnkiRepository.ExportResult {
        val entry = match.entry
        val audio = if (profiles.requireActive().enableAudio) {
            (speech.synthesize(entry.term, match.language) as? SpeechService.Result.Success)
                ?.let { speech.saveForExport(it.file, entry.term, match.language) }
        } else {
            null
        }
        val pitch = match.pitchAccent?.let { PitchAccentExportHelper.generatePitchAccentForExport(context, entry.reading, it) }
        return anki.export(
            AnkiNote(
                word = entry.term,
                reading = entry.reading,
                definition = entry.definition,
                partOfSpeech = entry.partOfSpeech,
                context = sentence.orEmpty(),
                translation = translation.orEmpty(),
                pitchAccent = pitch.orEmpty(),
                screenshot = screenshot,
                audio = audio,
            ),
        )
    }
}
