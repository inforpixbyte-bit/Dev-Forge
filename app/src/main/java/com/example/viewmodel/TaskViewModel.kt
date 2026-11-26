package com.example.viewmodel

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.board.KanbanRepository
import com.example.data.board.OfflineFirstKanbanRepository
import com.example.data.cloud.FirestoreWorkspaceRepository
import com.example.data.local.BoardInitDao
import com.example.data.local.ColumnCacheDao
import com.example.data.local.TaskDao
import com.example.model.KanbanColumnConfig
import com.example.model.RoadmapTask
import com.example.model.TaskColumn
import com.example.model.TaskPriority
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class KanbanDragState(
    val draggingTask: RoadmapTask? = null,
    val sourceColumnKey: String? = null,
    val hoveredColumnKey: String? = null,
    val dragOverlayOrigin: Offset = Offset.Zero,
    val dragOverlaySize: IntSize = IntSize.Zero,
    val totalDragDelta: Offset = Offset.Zero
) {
    val isDragging: Boolean get() = draggingTask != null
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModel @Inject constructor(
    private val taskDao: TaskDao,
    private val columnCacheDao: ColumnCacheDao,
    private val boardInitDao: BoardInitDao
) : ViewModel() {

    private data class BoardSession(
        val userId: String,
        val repository: KanbanRepository
    )

    private val _session = MutableStateFlow(
        BoardSession(
            userId = DEFAULT_LOCAL_USER,
            repository = OfflineFirstKanbanRepository(
                taskDao = taskDao,
                columnDao = columnCacheDao,
                boardInitDao = boardInitDao,
                cloudRepo = null,
                userId = DEFAULT_LOCAL_USER
            )
        )
    )

    fun bindUserSession(userId: String, cloudRepo: FirestoreWorkspaceRepository?) {
        val normalizedUid = userId.ifBlank { DEFAULT_LOCAL_USER }
        val current = _session.value
        val currentHasCloud = (current.repository as? OfflineFirstKanbanRepository) != null && cloudRepo != null
        if (current.userId == normalizedUid && currentHasCloud) return
        _session.value = BoardSession(
            userId = normalizedUid,
            repository = OfflineFirstKanbanRepository(
                taskDao = taskDao,
                columnDao = columnCacheDao,
                boardInitDao = boardInitDao,
                cloudRepo = cloudRepo,
                userId = normalizedUid
            )
        )
    }

    val tasksState: StateFlow<UiState<List<RoadmapTask>>> = _session
        .flatMapLatest { session ->
            session.repository.observeTasks()
                .map<List<RoadmapTask>, UiState<List<RoadmapTask>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    Log.w("TaskVM", "Error observing tasks", root)
                    emit(UiState.Error(root.message ?: "Failed to load roadmap tasks"))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _priorityFilter = MutableStateFlow<TaskPriority?>(null)
    val priorityFilter: StateFlow<TaskPriority?> = _priorityFilter.asStateFlow()

    val filteredTasksState: StateFlow<UiState<List<RoadmapTask>>> = combine(
        tasksState,
        _searchQuery,
        _priorityFilter
    ) { state, query, prioFilter ->
        when (state) {
            is UiState.Success -> {
                val q = query.trim().lowercase()
                val filtered = state.data.filter { task ->
                    val matchesPrio = prioFilter == null || TaskPriority.fromRaw(task.priority) == prioFilter
                    val matchesQuery = q.isEmpty() ||
                        task.title.lowercase().contains(q) ||
                        task.summary.lowercase().contains(q) ||
                        task.assignee.lowercase().contains(q) ||
                        task.tagsCsv.lowercase().contains(q)
                    matchesPrio && matchesQuery
                }
                UiState.Success(filtered)
            }
            else -> state
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val columnsState: StateFlow<List<KanbanColumnConfig>> = _session
        .flatMapLatest { session ->
            session.repository.observeColumns()
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w("TaskVM", "Error observing columns", error)
                    emit(KanbanColumnConfig.defaultColumns(session.userId))
                }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            KanbanColumnConfig.defaultColumns(DEFAULT_LOCAL_USER)
        )

    val pendingSyncCount: StateFlow<Int> = _session
        .flatMapLatest { session ->
            session.repository.observePendingSyncCount()
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(0)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    private val _selectedColumnKey = MutableStateFlow(TaskColumn.BACKLOG.name)
    val selectedColumnKey: StateFlow<String> = _selectedColumnKey.asStateFlow()

    private val _dragState = MutableStateFlow(KanbanDragState())
    val dragState: StateFlow<KanbanDragState> = _dragState.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setPriorityFilter(priority: TaskPriority?) {
        _priorityFilter.value = priority
    }

    fun selectColumn(columnKey: String) {
        _selectedColumnKey.value = columnKey
    }

    fun startDrag(task: RoadmapTask, overlayOrigin: Offset, cardSize: IntSize) {
        val sourceKey = KanbanColumnConfig.sanitizeColumnKey(task.columnStatus)
        _dragState.value = KanbanDragState(
            draggingTask = task,
            sourceColumnKey = sourceKey,
            hoveredColumnKey = sourceKey,
            dragOverlayOrigin = overlayOrigin,
            dragOverlaySize = cardSize,
            totalDragDelta = Offset.Zero
        )
    }

    fun updateDrag(delta: Offset, resolvedHoveredColumnKey: String?) {
        _dragState.update { current ->
            if (!current.isDragging) current
            else current.copy(
                dragOverlayOrigin = current.dragOverlayOrigin + delta,
                totalDragDelta = current.totalDragDelta + delta,
                hoveredColumnKey = resolvedHoveredColumnKey ?: current.hoveredColumnKey
            )
        }
    }

    fun updateHoveredColumn(hoveredColumnKey: String?) {
        _dragState.update { current ->
            if (!current.isDragging || hoveredColumnKey == null) current
            else current.copy(hoveredColumnKey = hoveredColumnKey)
        }
    }

    fun endDrag(cancelled: Boolean) {
        val snapshot = _dragState.value
        _dragState.value = KanbanDragState()

        val releasedTask = snapshot.draggingTask ?: return
        if (cancelled) return

        val sourceKey = snapshot.sourceColumnKey ?: KanbanColumnConfig.sanitizeColumnKey(releasedTask.columnStatus)
        val dropKey = snapshot.hoveredColumnKey
        val deltaY = snapshot.totalDragDelta.y

        if (dropKey != null && dropKey != sourceKey) {
            selectColumn(dropKey)
            moveTask(releasedTask.id, dropKey, releasedTask.sortOrder)
        } else if (deltaY > 80f) {
            reorderTask(releasedTask, 1)
        } else if (deltaY < -80f) {
            reorderTask(releasedTask, -1)
        }
    }

    fun addTask(
        title: String,
        summary: String,
        columnKey: String,
        priority: TaskPriority,
        assignee: String,
        tagsCsv: String,
        storyPoints: Int,
        dueDateLabel: String,
        checklistDone: Int,
        checklistTotal: Int,
        nextOrder: Long
    ) {
        if (title.isBlank()) return
        val session = _session.value
        val safeTotal = checklistTotal.coerceIn(0, 100)
        val safeDone = checklistDone.coerceIn(0, safeTotal)
        viewModelScope.launch {
            val res = session.repository.addTask(
                RoadmapTask(
                    userId = session.userId,
                    projectId = "starter_core_pwa",
                    title = title.trim(),
                    summary = summary.trim(),
                    columnStatus = KanbanColumnConfig.sanitizeColumnKey(columnKey),
                    priority = priority.name,
                    assignee = assignee.trim().ifBlank { "Core Team" },
                    sortOrder = nextOrder,
                    tagsCsv = tagsCsv.trim(),
                    storyPoints = storyPoints.coerceIn(0, 100),
                    dueDateLabel = dueDateLabel.trim(),
                    checklistDone = safeDone,
                    checklistTotal = safeTotal
                )
            )
            res.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to create task"
            }
        }
    }

    fun updateTask(task: RoadmapTask) {
        if (task.title.isBlank()) return
        val session = _session.value
        val safeTotal = task.checklistTotal.coerceIn(0, 100)
        val safeDone = task.checklistDone.coerceIn(0, safeTotal)
        viewModelScope.launch {
            val res = session.repository.updateTask(
                task.copy(
                    title = task.title.trim(),
                    summary = task.summary.trim(),
                    assignee = task.assignee.trim().ifBlank { "Core Team" },
                    tagsCsv = task.tagsCsv.trim(),
                    storyPoints = task.storyPoints.coerceIn(0, 100),
                    dueDateLabel = task.dueDateLabel.trim(),
                    checklistDone = safeDone,
                    checklistTotal = safeTotal
                )
            )
            res.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to update task"
            }
        }
    }

    fun advanceTaskChecklist(task: RoadmapTask) {
        if (task.checklistTotal <= 0) return
        val nextDone = if (task.checklistDone >= task.checklistTotal) 0 else task.checklistDone + 1
        updateTask(task.copy(checklistDone = nextDone))
    }

    fun cycleTaskPriority(task: RoadmapTask) {
        val current = TaskPriority.fromRaw(task.priority)
        val entries = TaskPriority.entries
        val next = entries[(entries.indexOf(current) + 1) % entries.size]
        updateTask(task.copy(priority = next.name))
    }

    fun duplicateTask(task: RoadmapTask) {
        val existingCount = (tasksState.value as? UiState.Success)?.data?.size ?: 0
        addTask(
            title = "${task.title} (Copy)",
            summary = task.summary,
            columnKey = task.columnStatus,
            priority = TaskPriority.fromRaw(task.priority),
            assignee = task.assignee,
            tagsCsv = task.tagsCsv,
            storyPoints = task.storyPoints,
            dueDateLabel = task.dueDateLabel,
            checklistDone = 0,
            checklistTotal = task.checklistTotal,
            nextOrder = existingCount.toLong()
        )
    }

    fun clearColumnTasks(columnKey: String) {
        val session = _session.value
        val safeKey = KanbanColumnConfig.sanitizeColumnKey(columnKey)
        val targets = (tasksState.value as? UiState.Success)?.data.orEmpty()
            .filter { KanbanColumnConfig.sanitizeColumnKey(it.columnStatus) == safeKey }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            targets.forEach { task ->
                session.repository.deleteTask(task.id).onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Failed to clear tasks"
                }
            }
        }
    }

    fun moveTask(taskId: String, newColumnKey: String, newOrder: Long) {
        val session = _session.value
        viewModelScope.launch {
            val res = session.repository.moveTask(taskId, newColumnKey, newOrder)
            res.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to move task"
            }
        }
    }

    fun reorderTask(task: RoadmapTask, delta: Int) {
        val allTasks = (tasksState.value as? UiState.Success)?.data.orEmpty()
        val colKey = KanbanColumnConfig.sanitizeColumnKey(task.columnStatus)
        val colTasks = allTasks.filter {
            KanbanColumnConfig.sanitizeColumnKey(it.columnStatus) == colKey
        }
        val idx = colTasks.indexOfFirst { it.id == task.id }
        if (idx >= 0) {
            val targetIdx = (idx + delta).coerceIn(0, colTasks.lastIndex)
            if (targetIdx != idx) {
                val targetOrder = colTasks[targetIdx].sortOrder
                moveTask(
                    taskId = task.id,
                    newColumnKey = colKey,
                    newOrder = targetOrder + if (delta > 0) 1L else 0L
                )
            }
        }
    }

    fun deleteTask(taskId: String) {
        val session = _session.value
        viewModelScope.launch {
            val res = session.repository.deleteTask(taskId)
            res.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to delete task"
            }
        }
    }

    fun saveColumn(
        existingColumn: KanbanColumnConfig?,
        title: String,
        colorHex: Long,
        wipLimit: Int
    ) {
        val cleanTitle = title.trim().take(40)
        if (cleanTitle.isBlank()) return
        val session = _session.value
        val currentCols = columnsState.value
        val columnKey = existingColumn?.columnKey
            ?: generateUniqueColumnKey(cleanTitle, currentCols.map { it.columnKey }.toSet())
        val config = existingColumn?.copy(
            title = cleanTitle,
            colorHex = colorHex,
            wipLimit = wipLimit.coerceIn(0, 500)
        ) ?: KanbanColumnConfig(
            id = "col_${columnKey.lowercase().take(48)}",
            userId = session.userId,
            columnKey = columnKey,
            title = cleanTitle,
            colorHex = colorHex,
            wipLimit = wipLimit.coerceIn(0, 500),
            sortOrder = currentCols.size,
            systemDefault = false
        )
        viewModelScope.launch {
            val res = session.repository.upsertColumn(config)
            res.onSuccess {
                _selectedColumnKey.value = columnKey
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to save column"
            }
        }
    }

    fun moveColumnOrder(columnKey: String, delta: Int) {
        val session = _session.value
        viewModelScope.launch {
            session.repository.moveColumnOrder(columnKey, delta).onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to reorder column"
            }
        }
    }

    fun deleteColumn(columnKey: String) {
        val currentCols = columnsState.value
        if (currentCols.size <= 1) {
            _actionError.value = "Cannot delete the last column."
            return
        }
        val session = _session.value
        val fallbackKey = currentCols.firstOrNull { it.columnKey != columnKey }?.columnKey ?: return
        viewModelScope.launch {
            session.repository.deleteColumn(columnKey, fallbackKey)
                .onSuccess {
                    if (_selectedColumnKey.value == columnKey) {
                        _selectedColumnKey.value = fallbackKey
                    }
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Failed to delete column"
                }
        }
    }

    fun resetColumns() {
        val session = _session.value
        viewModelScope.launch {
            session.repository.resetDefaultColumns()
                .onSuccess { _selectedColumnKey.value = TaskColumn.BACKLOG.name }
                .onFailure { err -> _actionError.value = err.localizedMessage ?: "Failed to reset columns" }
        }
    }

    fun syncPending() {
        if (_isSyncing.value) return
        val session = _session.value
        viewModelScope.launch {
            _isSyncing.value = true
            session.repository.syncPending()
                .onFailure { err -> _actionError.value = err.localizedMessage ?: "Sync failed" }
            _isSyncing.value = false
        }
    }

    fun clearError() {
        _actionError.value = null
    }

    private fun generateUniqueColumnKey(title: String, existingKeys: Set<String>): String {
        val base = KanbanColumnConfig.sanitizeColumnKey(title)
        if (base !in existingKeys) return base
        var idx = 2
        while ("${base.take(35)}_$idx" in existingKeys) {
            idx++
        }
        return "${base.take(35)}_$idx"
    }

    companion object {
        const val DEFAULT_LOCAL_USER = "local_workspace"
    }
}
