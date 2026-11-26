package com.example.data.board

import android.util.Log
import com.example.data.cloud.FirestoreWorkspaceRepository
import com.example.data.local.AppDatabase
import com.example.data.local.BoardInitDao
import com.example.data.local.BoardInitEntity
import com.example.data.local.CachedColumnEntity
import com.example.data.local.CachedTaskEntity
import com.example.data.local.ColumnCacheDao
import com.example.data.local.TaskDao
import com.example.model.KanbanColumnConfig
import com.example.model.RoadmapTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

interface KanbanRepository {
    fun observeTasks(): Flow<List<RoadmapTask>>
    fun observeColumns(): Flow<List<KanbanColumnConfig>>
    fun observePendingSyncCount(): Flow<Int>
    suspend fun syncPending(): Result<Int>
    suspend fun addTask(task: RoadmapTask): Result<Unit>
    suspend fun updateTask(task: RoadmapTask): Result<Unit>
    suspend fun moveTask(taskId: String, targetColumnKey: String, newOrder: Long): Result<Unit>
    suspend fun deleteTask(taskId: String): Result<Unit>
    suspend fun upsertColumn(column: KanbanColumnConfig): Result<Unit>
    suspend fun moveColumnOrder(columnKey: String, delta: Int): Result<Unit>
    suspend fun deleteColumn(columnKey: String, fallbackColumnKey: String): Result<Unit>
    suspend fun resetDefaultColumns(): Result<Unit>
}

/**
 * Offline-first Kanban persistence layer combining immediate Room SQLite persistence
 * with real-time Cloud Firestore synchronization and deferred pending-sync flush.
 */
class OfflineFirstKanbanRepository(
    private val taskDao: TaskDao,
    private val columnDao: ColumnCacheDao,
    private val boardInitDao: BoardInitDao,
    private val cloudRepo: FirestoreWorkspaceRepository?,
    private val userId: String
) : KanbanRepository {

    constructor(
        localDb: AppDatabase,
        cloudRepo: FirestoreWorkspaceRepository?,
        userId: String
    ) : this(
        taskDao = localDb.taskDao(),
        columnDao = localDb.columnCacheDao(),
        boardInitDao = localDb.boardInitDao(),
        cloudRepo = cloudRepo,
        userId = userId
    )

    private val initMutex = Mutex()

    private suspend fun ensureLocalBoardInitialized() {
        if (userId.isBlank()) return
        initMutex.withLock {
            if (boardInitDao.getInitState(userId) != null) return
            val now = System.currentTimeMillis()
            if (columnDao.getAllByUser(userId).isEmpty()) {
                val defaults = KanbanColumnConfig.defaultColumns(userId).map {
                    CachedColumnEntity.fromDomain(it, pendingSync = false, updatedAtMillis = now)
                }
                columnDao.upsertAll(defaults)
            }
            if (taskDao.getAllByUser(userId).isEmpty()) {
                val starters = RoadmapTask.starterTasks(userId).map {
                    CachedTaskEntity.fromDomain(it, pendingSync = false, updatedAtMillis = now)
                }
                taskDao.insertAll(starters)
            }
            boardInitDao.markSeeded(BoardInitEntity(userId = userId, seededAtMillis = now))
        }
    }

    override fun observeTasks(): Flow<List<RoadmapTask>> = channelFlow {
        ensureLocalBoardInitialized()

        if (cloudRepo != null && userId.isNotBlank()) {
            launch {
                cloudRepo.ensureStarterWorkspace(userId)
                cloudRepo.observeTasks(userId)
                    .catch { err ->
                        if (err is CancellationException) throw err
                        Log.w("KanbanPersistence", "Remote task stream offline/degraded", err)
                    }
                    .collectLatest { remoteTasks ->
                        mergeRemoteTasksIntoCache(remoteTasks)
                    }
            }
        }
        taskDao.observeByUser(userId)
            .map { entities -> entities.map { it.toDomain() } }
            .collectLatest { send(it) }
    }

    override fun observeColumns(): Flow<List<KanbanColumnConfig>> = channelFlow {
        ensureLocalBoardInitialized()

        if (cloudRepo != null && userId.isNotBlank()) {
            launch {
                cloudRepo.ensureDefaultBoardColumns(userId)
                cloudRepo.observeBoardColumns(userId)
                    .catch { err ->
                        if (err is CancellationException) throw err
                        Log.w("KanbanPersistence", "Remote columns stream offline/degraded", err)
                    }
                    .collectLatest { remoteCols ->
                        if (remoteCols.isNotEmpty()) {
                            mergeRemoteColumnsIntoCache(remoteCols)
                        }
                    }
            }
        }

        columnDao.observeByUser(userId)
            .map { entities ->
                if (entities.isEmpty()) KanbanColumnConfig.defaultColumns(userId)
                else entities.map { it.toDomain() }
            }
            .collectLatest { send(it) }
    }

    override fun observePendingSyncCount(): Flow<Int> =
        combine(
            taskDao.observePendingCount(userId),
            columnDao.observePendingCount(userId)
        ) { taskPending, colPending -> taskPending + colPending }

    override suspend fun addTask(task: RoadmapTask): Result<Unit> {
        val id = task.id.ifBlank {
            "task_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        }
        val normalized = task.copy(
            id = id,
            userId = userId,
            columnStatus = KanbanColumnConfig.sanitizeColumnKey(task.columnStatus)
        )
        val now = System.currentTimeMillis()
        taskDao.insert(CachedTaskEntity.fromDomain(normalized, pendingSync = true, updatedAtMillis = now))

        val synced = cloudRepo?.upsertTask(normalized)?.isSuccess == true
        if (synced) {
            taskDao.update(CachedTaskEntity.fromDomain(normalized, pendingSync = false, updatedAtMillis = now))
        }
        return Result.success(Unit)
    }

    override suspend fun updateTask(task: RoadmapTask): Result<Unit> {
        if (task.id.isBlank()) return Result.failure(IllegalArgumentException("Task ID missing"))
        val normalized = task.copy(
            userId = userId,
            columnStatus = KanbanColumnConfig.sanitizeColumnKey(task.columnStatus)
        )
        val now = System.currentTimeMillis()
        val entity = CachedTaskEntity.fromDomain(normalized, pendingSync = true, updatedAtMillis = now)
        if (taskDao.getById(normalized.id) != null) {
            taskDao.update(entity)
        } else {
            taskDao.insert(entity)
        }

        val synced = cloudRepo?.upsertTask(normalized)?.isSuccess == true
        if (synced) {
            taskDao.update(entity.copy(pendingSync = false))
        }
        return Result.success(Unit)
    }

    override suspend fun moveTask(taskId: String, targetColumnKey: String, newOrder: Long): Result<Unit> {
        val safeKey = KanbanColumnConfig.sanitizeColumnKey(targetColumnKey)
        val existing = taskDao.getById(taskId)
        val now = System.currentTimeMillis()
        if (existing != null) {
            taskDao.update(
                existing.copy(
                    columnStatus = safeKey,
                    sortOrder = newOrder.coerceIn(0L, 100000L),
                    updatedAtMillis = now,
                    pendingSync = true
                )
            )
        }
        val synced = cloudRepo?.moveTask(taskId, safeKey, newOrder)?.isSuccess == true
        if (synced && existing != null) {
            taskDao.update(
                existing.copy(
                    columnStatus = safeKey,
                    sortOrder = newOrder.coerceIn(0L, 100000L),
                    updatedAtMillis = now,
                    pendingSync = false
                )
            )
        }
        return Result.success(Unit)
    }

    override suspend fun deleteTask(taskId: String): Result<Unit> {
        val existing = taskDao.getById(taskId)
        if (existing != null) {
            taskDao.update(existing.copy(pendingDelete = true, pendingSync = true))
        }
        val deletedRemotely = cloudRepo == null || cloudRepo.deleteTask(taskId).isSuccess
        if (deletedRemotely) {
            taskDao.deleteById(taskId)
        }
        return Result.success(Unit)
    }

    override suspend fun upsertColumn(column: KanbanColumnConfig): Result<Unit> {
        val safeKey = KanbanColumnConfig.sanitizeColumnKey(column.columnKey.ifBlank { column.title })
        val safeId = column.id.ifBlank { "col_${safeKey.lowercase().take(48)}" }
        val normalized = column.copy(
            id = safeId,
            userId = userId,
            columnKey = safeKey,
            title = column.title.trim().take(40).ifBlank { "Column" },
            wipLimit = column.wipLimit.coerceIn(0, 500)
        )
        val now = System.currentTimeMillis()
        columnDao.upsert(CachedColumnEntity.fromDomain(normalized, pendingSync = true, updatedAtMillis = now))

        val synced = cloudRepo?.upsertBoardColumn(normalized)?.isSuccess == true
        if (synced) {
            columnDao.upsert(CachedColumnEntity.fromDomain(normalized, pendingSync = false, updatedAtMillis = now))
        }
        return Result.success(Unit)
    }

    override suspend fun moveColumnOrder(columnKey: String, delta: Int): Result<Unit> {
        val all = columnDao.getAllByUser(userId)
            .filter { !it.pendingDelete }
            .sortedBy { it.sortOrder }
            .toMutableList()
        val idx = all.indexOfFirst { it.columnKey == columnKey }
        if (idx < 0) return Result.success(Unit)
        val targetIdx = (idx + delta).coerceIn(0, all.lastIndex)
        if (targetIdx == idx) return Result.success(Unit)

        val item = all.removeAt(idx)
        all.add(targetIdx, item)
        val now = System.currentTimeMillis()
        val reindexed = all.mapIndexed { newOrder, col ->
            col.copy(sortOrder = newOrder, updatedAtMillis = now, pendingSync = true)
        }
        columnDao.upsertAll(reindexed)

        reindexed.forEach { entity ->
            val synced = cloudRepo?.upsertBoardColumn(entity.toDomain())?.isSuccess == true
            if (synced) {
                columnDao.upsert(entity.copy(pendingSync = false))
            }
        }
        return Result.success(Unit)
    }

    override suspend fun deleteColumn(columnKey: String, fallbackColumnKey: String): Result<Unit> {
        val all = columnDao.getAllByUser(userId).filter { !it.pendingDelete }
        if (all.size <= 1) {
            return Result.failure(IllegalStateException("At least one Kanban column is required."))
        }
        val target = all.firstOrNull { it.columnKey == columnKey } ?: return Result.success(Unit)
        val safeFallback = KanbanColumnConfig.sanitizeColumnKey(fallbackColumnKey)
        val now = System.currentTimeMillis()

        // Move any tasks in deleted column to fallback column first
        val affectedTasks = taskDao.getAllByUser(userId)
            .filter { !it.pendingDelete && it.columnStatus == columnKey }
        taskDao.reassignColumnStatus(userId, columnKey, safeFallback, now)
        affectedTasks.forEach { task ->
            val moved = cloudRepo?.moveTask(task.id, safeFallback, task.sortOrder)?.isSuccess == true
            if (moved) {
                taskDao.update(task.copy(columnStatus = safeFallback, pendingSync = false, updatedAtMillis = now))
            }
        }

        columnDao.upsert(target.copy(pendingDelete = true, pendingSync = true, updatedAtMillis = now))
        val deletedRemotely = cloudRepo == null || cloudRepo.deleteBoardColumn(target.id).isSuccess
        if (deletedRemotely) {
            columnDao.deleteById(target.id)
        }
        return Result.success(Unit)
    }

    override suspend fun resetDefaultColumns(): Result<Unit> {
        val existing = columnDao.getAllByUser(userId)
        val defaults = KanbanColumnConfig.defaultColumns(userId)
        val defaultKeys = defaults.map { it.columnKey }.toSet()
        val now = System.currentTimeMillis()

        // Move any tasks in custom columns back to BACKLOG
        val tasksInCustomCols = taskDao.getAllByUser(userId)
            .filter { !it.pendingDelete && it.columnStatus !in defaultKeys }
        tasksInCustomCols.forEach { task ->
            taskDao.update(task.copy(columnStatus = defaults.first().columnKey, pendingSync = true, updatedAtMillis = now))
            if (cloudRepo?.moveTask(task.id, defaults.first().columnKey, task.sortOrder)?.isSuccess == true) {
                taskDao.update(task.copy(columnStatus = defaults.first().columnKey, pendingSync = false, updatedAtMillis = now))
            }
        }

        existing.filter { it.columnKey !in defaultKeys }.forEach { col ->
            columnDao.upsert(col.copy(pendingDelete = true, pendingSync = true))
            if (cloudRepo == null || cloudRepo.deleteBoardColumn(col.id).isSuccess) {
                columnDao.deleteById(col.id)
            }
        }

        defaults.forEach { def ->
            upsertColumn(def)
        }
        return Result.success(Unit)
    }

    override suspend fun syncPending(): Result<Int> {
        val remote = cloudRepo ?: return Result.success(0)
        var syncedCount = 0

        val pendingCols = columnDao.getPendingSync(userId)
        for (col in pendingCols) {
            if (col.pendingDelete) {
                if (remote.deleteBoardColumn(col.id).isSuccess) {
                    columnDao.deleteById(col.id)
                    syncedCount++
                }
            } else {
                if (remote.upsertBoardColumn(col.toDomain()).isSuccess) {
                    columnDao.upsert(col.copy(pendingSync = false))
                    syncedCount++
                }
            }
        }

        val pendingTasks = taskDao.getPendingSync(userId)
        for (task in pendingTasks) {
            if (task.pendingDelete) {
                if (remote.deleteTask(task.id).isSuccess) {
                    taskDao.deleteById(task.id)
                    syncedCount++
                }
            } else {
                if (remote.upsertTask(task.toDomain()).isSuccess) {
                    taskDao.update(task.copy(pendingSync = false))
                    syncedCount++
                }
            }
        }

        return Result.success(syncedCount)
    }

    private suspend fun mergeRemoteTasksIntoCache(remoteTasks: List<RoadmapTask>) {
        val localMap = taskDao.getAllByUser(userId).associateBy { it.id }
        val remoteIds = remoteTasks.map { it.id }.toSet()
        val now = System.currentTimeMillis()

        val merged = remoteTasks.mapNotNull { remote ->
            val local = localMap[remote.id]
            if (local != null && (local.pendingSync || local.pendingDelete)) {
                local // Preserve unpushed local edit/delete
            } else {
                CachedTaskEntity.fromDomain(remote, pendingSync = false, updatedAtMillis = now)
            }
        }
        if (merged.isNotEmpty()) {
            taskDao.insertAll(merged)
        }
        // Remove clean local rows that were deleted on another device
        localMap.values
            .filter { !it.pendingSync && !it.pendingDelete && it.id !in remoteIds }
            .forEach { taskDao.deleteById(it.id) }
    }

    private suspend fun mergeRemoteColumnsIntoCache(remoteCols: List<KanbanColumnConfig>) {
        val localMap = columnDao.getAllByUser(userId).associateBy { it.id }
        val remoteIds = remoteCols.map { it.id }.toSet()
        val now = System.currentTimeMillis()

        val merged = remoteCols.map { remote ->
            val local = localMap[remote.id]
            if (local != null && (local.pendingSync || local.pendingDelete)) {
                local
            } else {
                CachedColumnEntity.fromDomain(remote, pendingSync = false, updatedAtMillis = now)
            }
        }
        if (merged.isNotEmpty()) {
            columnDao.upsertAll(merged)
        }
        localMap.values
            .filter { !it.pendingSync && !it.pendingDelete && it.id !in remoteIds }
            .forEach { columnDao.deleteById(it.id) }
    }
}
