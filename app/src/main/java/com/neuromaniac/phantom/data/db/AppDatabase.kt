package com.neuromaniac.phantom.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration

@Database(
    entities = [ProfileEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        // Register explicit Migration(old, new) instances here whenever version increments.
        // Never re-enable fallbackToDestructiveMigration — losing profiles silently is unacceptable.
        val MIGRATIONS: Array<Migration> = emptyArray()

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "phantom_id.db",
                ).addMigrations(*MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
    }
}
