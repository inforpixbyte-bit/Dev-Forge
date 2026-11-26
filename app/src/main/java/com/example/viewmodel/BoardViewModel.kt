package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.board.KanbanRepository
import com.example.model.KanbanColumnConfig
import com.example.model.RoadmapTask
import com.example.model.TaskColumn
import com.example.model.TaskPriority
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BoardViewModel(
    private val repository: KanbanRepository,
    private val currentUserId: String
) : ViewModel() {

    val tasksState: StateFlow<UiState<List<RoadmapTask>>> = repository.observeTasks()
        .map<List<RoadmapTask>, UiState<List<RoadmapTask>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w("BoardVM", "Error observing tasks", root)
            emit(UiState.Error(root.message ?: "Failed to load roadmap tasks"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val columnsState: StateFlow<List<KanbanColumnConfig>> = repository.observeColumns()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w("BoardVM", "Error observing columns", error)
            emit(KanbanColumnConfig.defaultColumns(currentUserId))
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            KanbanColumnConfig.defaultColumns(currentUserId)
        )

    val pendingSyncCount: StateFlow<Int> = repository.observePendingSyncCount()
        .catch { error ->
            if (error is CancellationException) throw error
            emit(0)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    private val _selectedColumnKey = MutableStateFlow(TaskColumn.BACKLOG.name)
    val selectedColumnKey: StateFlow<String> = _selectedColumnKey.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    fun selectColumn(columnKey: String) {
        _selectedColumnKey.value = columnKey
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
        val safeTotal = checklistTotal.coerceIn(0, 100)
        val safeDone = checklistDone.coerceIn(0, safeTotal)
        viewModelScope.launch {
            val res = repository.addTask(
                RoadmapTask(
                    userId = currentUserId,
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
        val safeTotal = task.checklistTotal.coerceIn(0, 100)
        val safeDone = task.checklistDone.coerceIn(0, safeTotal)
        viewModelScope.launch {
            val res = repository.updateTask(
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

    fun moveTask(taskId: String, newColumnKey: String, newOrder: Long) {
        viewModelScope.launch {
            val res = repository.moveTask(taskId, newColumnKey, newOrder)
            res.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to move task"
            }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            val res = repository.deleteTask(taskId)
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
        val currentCols = columnsState.value
        val columnKey = existingColumn?.columnKey
            ?: generateUniqueColumnKey(cleanTitle, currentCols.map { it.columnKey }.toSet())
        val config = existingColumn?.copy(
            title = cleanTitle,
            colorHex = colorHex,
            wipLimit = wipLimit.coerceIn(0, 500)
        ) ?: KanbanColumnConfig(
            id = "col_${columnKey.lowercase().take(48)}",
            userId = currentUserId,
            columnKey = columnKey,
            title = cleanTitle,
            colorHex = colorHex,
            wipLimit = wipLimit.coerceIn(0, 500),
            sortOrder = currentCols.size,
            systemDefault = false
        )
        viewModelScope.launch {
            val res = repository.upsertColumn(config)
            res.onSuccess {
                _selectedColumnKey.value = columnKey
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to save column"
            }
        }
    }

    fun moveColumnOrder(columnKey: String, delta: Int) {
        viewModelScope.launch {
            repository.moveColumnOrder(columnKey, delta).onFailure { err ->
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
        val fallbackKey = currentCols.firstOrNull { it.columnKey != columnKey }?.columnKey ?: return
        viewModelScope.launch {
            repository.deleteColumn(columnKey, fallbackKey)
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
        viewModelScope.launch {
            repository.resetDefaultColumns()
                .onSuccess { _selectedColumnKey.value = TaskColumn.BACKLOG.name }
                .onFailure { err -> _actionError.value = err.localizedMessage ?: "Failed to reset columns" }
        }
    }

    fun syncPending() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            repository.syncPending()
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
}

