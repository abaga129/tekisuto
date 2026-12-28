package com.abaga129.tekisuto.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.abaga129.tekisuto.BuildConfig
import com.abaga129.tekisuto.data.db.dao.DictionaryDao
import com.abaga129.tekisuto.data.db.dao.DictionaryFormDao
import com.abaga129.tekisuto.data.db.dao.DictionaryMetadataDao
import com.abaga129.tekisuto.data.db.dao.ExportedWordDao
import com.abaga129.tekisuto.data.db.dao.ProfileDao
import com.abaga129.tekisuto.data.db.dao.ProfileDictionaryDao
import com.abaga129.tekisuto.data.db.dao.WordFrequencyDao
import com.abaga129.tekisuto.data.db.dao.WordPitchAccentDao
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryFts
import com.abaga129.tekisuto.data.db.entity.DictionaryFormEntity
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.data.db.entity.ExportedWordEntity
import com.abaga129.tekisuto.data.db.entity.ProfileDictionaryEntity
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.data.db.entity.WordFrequencyEntity
import com.abaga129.tekisuto.data.db.entity.WordPitchAccentEntity

@Database(
    entities = [
        DictionaryEntryEntity::class,
        DictionaryEntryFts::class,
        DictionaryFormEntity::class,
        DictionaryMetadataEntity::class,
        ExportedWordEntity::class,
        ProfileEntity::class,
        ProfileDictionaryEntity::class,
        WordFrequencyEntity::class,
        WordPitchAccentEntity::class,
    ],
    version = 18,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dictionaryDao(): DictionaryDao
    abstract fun dictionaryFormDao(): DictionaryFormDao
    abstract fun dictionaryMetadataDao(): DictionaryMetadataDao
    abstract fun exportedWordDao(): ExportedWordDao
    abstract fun profileDao(): ProfileDao
    abstract fun profileDictionaryDao(): ProfileDictionaryDao
    abstract fun wordFrequencyDao(): WordFrequencyDao
    abstract fun wordPitchAccentDao(): WordPitchAccentDao

    companion object {
        private const val NAME = "tekisuto_dictionary${BuildConfig.DB_NAME_SUFFIX}.db"

        /** Only Hilt calls this: the app must have exactly one instance. */
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(
                    MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                    MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                    MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                )
                .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
