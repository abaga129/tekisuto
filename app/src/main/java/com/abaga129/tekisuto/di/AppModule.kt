package com.abaga129.tekisuto.di

import android.content.Context
import com.abaga129.tekisuto.data.db.AppDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** A scope that lives as long as the process, for work that must outlive a screen. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase = AppDatabase.build(context)

    @Provides fun dictionaryDao(db: AppDatabase) = db.dictionaryDao()
    @Provides fun dictionaryFormDao(db: AppDatabase) = db.dictionaryFormDao()
    @Provides fun dictionaryMetadataDao(db: AppDatabase) = db.dictionaryMetadataDao()
    @Provides fun exportedWordDao(db: AppDatabase) = db.exportedWordDao()
    @Provides fun profileDao(db: AppDatabase) = db.profileDao()
    @Provides fun profileDictionaryDao(db: AppDatabase) = db.profileDictionaryDao()
    @Provides fun wordFrequencyDao(db: AppDatabase) = db.wordFrequencyDao()
    @Provides fun wordPitchAccentDao(db: AppDatabase) = db.wordPitchAccentDao()
}
