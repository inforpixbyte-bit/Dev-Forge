package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM cached_tasks WHERE pendingDelete = 0 ORDER BY sortOrder ASC, updatedAtMillis ASC")
    fun observeAllTasks(): Flow<List<CachedTaskEntity>>

    @Query("SELECT * FROM cached_tasks WHERE userId = :userId AND pendingDelete = 0 ORDER BY sortOrder ASC, updatedAtMillis ASC")
    fun observeByUser(userId: String): Flow<List<CachedTaskEntity>>

    @Query("SELECT * FROM cached_tasks WHERE userId = :userId AND columnStatus = :columnStatus AND pendingDelete = 0 ORDER BY sortOrder ASC, updatedAtMillis ASC")
    fun observeByColumn(userId: String, columnStatus: String): Flow<List<CachedTaskEntity>>

    @Query("SELECT * FROM cached_tasks WHERE userId = :userId")
    suspend fun getAllByUser(userId: String): List<CachedTaskEntity>

    @Query("SELECT * FROM cached_tasks WHERE id = :taskId LIMIT 1")
    suspend fun getById(taskId: String): CachedTaskEntity?

    @Query("SELECT * FROM cached_tasks WHERE userId = :userId AND (pendingSync = 1 OR pendingDelete = 1)")
    suspend fun getPendingSync(userId: String): List<CachedTaskEntity>

    @Query("SELECT COUNT(*) FROM cached_tasks WHERE userId = :userId AND (pendingSync = 1 OR pendingDelete = 1)")
    fun observePendingCount(userId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: CachedTaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<CachedTaskEntity>)

    @Update
    suspend fun update(task: CachedTaskEntity)

    @Query("UPDATE cached_tasks SET columnStatus = :targetKey, pendingSync = 1, updatedAtMillis = :now WHERE userId = :userId AND columnStatus = :fromKey")
    suspend fun reassignColumnStatus(userId: String, fromKey: String, targetKey: String, now: Long)

    @Delete
    suspend fun delete(task: CachedTaskEntity)

    @Query("DELETE FROM cached_tasks WHERE id = :taskId")
    suspend fun deleteById(taskId: String)
}
