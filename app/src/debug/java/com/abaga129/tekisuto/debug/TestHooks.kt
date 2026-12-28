package com.abaga129.tekisuto.debug

import com.abaga129.tekisuto.anki.AnkiPackageImporter
import com.abaga129.tekisuto.data.db.AppDatabase
import com.abaga129.tekisuto.data.prefs.AppSettings
import com.abaga129.tekisuto.data.repository.AppWhitelistRepository
import com.abaga129.tekisuto.data.repository.DictionaryRepository
import com.abaga129.tekisuto.data.repository.PitchAccentRepository
import com.abaga129.tekisuto.data.repository.ProfileRepository
import com.abaga129.tekisuto.data.repository.WordFrequencyRepository
import com.abaga129.tekisuto.dictionary.DictionaryImporter
import com.abaga129.tekisuto.dictionary.DictionaryLookup
import com.abaga129.tekisuto.ocr.OcrService
import com.abaga129.tekisuto.service.ServiceState
import com.abaga129.tekisuto.translation.ScreenReader
import com.abaga129.tekisuto.translation.ScreenTranslator
import com.abaga129.tekisuto.translation.TextTranslator
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug-only access to the app's singletons, so instrumented tests can set up data and check
 * results against the same instances the screens use. Not compiled into release builds.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface TestHooks {
    fun database(): AppDatabase
    fun settings(): AppSettings
    fun profiles(): ProfileRepository
    fun dictionaries(): DictionaryRepository
    fun frequencies(): WordFrequencyRepository
    fun pitchAccents(): PitchAccentRepository
    fun whitelist(): AppWhitelistRepository
    fun importer(): DictionaryImporter
    fun ankiImporter(): AnkiPackageImporter
    fun lookup(): DictionaryLookup
    fun ocr(): OcrService
    fun translator(): TextTranslator
    fun screenReader(): ScreenReader
    fun screenTranslator(): ScreenTranslator
    fun serviceState(): ServiceState
}
