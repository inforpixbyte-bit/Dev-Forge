package com.example.di

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.BoardInitDao
import com.example.data.local.ColumnCacheDao
import com.example.data.local.FileCacheDao
import com.example.data.local.PackageCacheDao
import com.example.data.local.TaskDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context
    ): AppDatabase = AppDatabase.getInstance(context)

    @Provides
    fun provideTaskDao(database: AppDatabase): TaskDao = database.taskDao()

    @Provides
    fun providePackageCacheDao(database: AppDatabase): PackageCacheDao = database.packageCacheDao()

    @Provides
    fun provideFileCacheDao(database: AppDatabase): FileCacheDao = database.fileCacheDao()

    @Provides
    fun provideColumnCacheDao(database: AppDatabase): ColumnCacheDao = database.columnCacheDao()

    @Provides
    fun provideBoardInitDao(database: AppDatabase): BoardInitDao = database.boardInitDao()
}
