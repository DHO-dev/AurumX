package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ArticleEntity::class,
        CalendarEventEntity::class,
        SourceHealthEntity::class,
        SessionSynthesisEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AurumDatabase : RoomDatabase() {
    abstract fun aurumDao(): AurumDao

    companion object {
        @Volatile
        private var instance: AurumDatabase? = null

        fun getInstance(context: Context): AurumDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AurumDatabase::class.java,
                    "aurumx_cache.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
