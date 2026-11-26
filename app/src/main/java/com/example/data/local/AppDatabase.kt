package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedPackageEntity::class,
        CachedFileEntity::class,
        CachedTaskEntity::class,
        CachedColumnEntity::class,
        BoardInitEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun packageCacheDao(): PackageCacheDao
    abstract fun fileCacheDao(): FileCacheDao
    abstract fun taskDao(): TaskDao
    abstract fun columnCacheDao(): ColumnCacheDao
    abstract fun boardInitDao(): BoardInitDao

    companion object {
        const val DATABASE_NAME = "devforge_offline_cache.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
