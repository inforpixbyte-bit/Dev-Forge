package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.KanbanColumnConfig
import com.example.model.RoadmapTask
import com.example.model.UiState
import com.example.ui.components.ColumnEditorDialog
import com.example.ui.components.ColumnManagerDialog
import com.example.ui.components.KanbanBoard as KanbanBoardGrid
import com.example.ui.components.KanbanColumnSpec
import com.example.ui.components.KanbanTaskCard
import com.example.ui.components.MonetizationAndScaleTab
import com.example.ui.components.TaskEditorDialog
import com.example.ui.components.TaskFilterBar
import com.example.viewmodel.TaskViewModel

/**
 * Main KanbanBoard screen consuming [TaskViewModel] for reactive Room/Firestore task & column
 * observation, drag-and-drop gesture state management, and column/task CRUD dialogs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KanbanBoard(
    viewModel: TaskViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val filteredTasksState by viewModel.filteredTasksState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val priorityFilter by viewModel.priorityFilter.collectAsStateWithLifecycle()
    val columns by viewModel.columnsState.collectAsStateWithLifecycle()
    val selectedColumnKey by viewModel.selectedColumnKey.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val dragState by viewModel.dragState.collectAsStateWithLifecycle()

    var subTab by remember { mutableIntStateOf(0) }
    var editingTask by remember { mutableStateOf<RoadmapTask?>(null) }
    var showCreateTaskDialog by remember { mutableStateOf(false) }
    var createTaskTargetColumnKey by remember { mutableStateOf<String?>(null) }
    var showColumnsManager by remember { mutableStateOf(false) }
    var editingColumn by remember { mutableStateOf<KanbanColumnConfig?>(null) }
    var showCreateColumnDialog by remember { mutableStateOf(false) }

    val allTasks = (tasksState as? UiState.Success)?.data.orEmpty()
    val visibleTasks = (filteredTasksState as? UiState.Success)?.data ?: allTasks
    val totalStoryPoints = remember(visibleTasks) { visibleTasks.sumOf { it.storyPoints } }
    val columnSpecs = remember(columns) {
        columns.map { col ->
            KanbanColumnSpec(
                status = col.columnKey,
                title = col.title,
                accentColor = Color(col.colorHex),
                wipLimit = col.wipLimit
            )
        }
    }
    val orderedKeys = remember(columns) { columns.map { it.columnKey } }

    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            if (subTab == 0) {
                FloatingActionButton(
                    onClick = { showCreateTaskDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_task_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add roadmap task")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            SecondaryTabRow(selectedTabIndex = subTab) {
                Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Kanban Board") })
                Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Scale & Plans") })
            }

            if (!actionError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            actionError.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        AssistChip(onClick = viewModel::clearError, label = { Text("OK") })
                    }
                }
            }

            if (subTab == 0) {
                when (tasksState) {
                    is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }

                    is UiState.Error -> Box(
                        Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = (tasksState as UiState.Error).message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    is UiState.Success -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Long-press & drag cards across columns.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AssistChip(
                                    onClick = viewModel::syncPending,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (pendingSyncCount > 0) Icons.Filled.CloudUpload else Icons.Filled.CloudDone,
                                            contentDescription = "Persistence sync status",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            when {
                                                isSyncing -> "Syncing..."
                                                pendingSyncCount > 0 -> "$pendingSyncCount Pending"
                                                else -> "Synced"
                                            }
                                        )
                                    },
                                    modifier = Modifier.testTag("sync_status_chip")
                                )
                                AssistChip(
                                    onClick = { showColumnsManager = true },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Columns") },
                                    modifier = Modifier.testTag("customize_columns_button")
                                )
                            }
                        }

                        AnimatedVisibility(visible = dragState.isDragging) {
                            val activeTask = dragState.draggingTask
                            val targetTitle = columnSpecs
                                .firstOrNull { it.status == dragState.hoveredColumnKey }
                                ?.title
                                ?: dragState.hoveredColumnKey.orEmpty()
                            if (activeTask != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .testTag("drag_status_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DragIndicator,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Moving \"${activeTask.title}\" → $targetTitle",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        TaskFilterBar(
                            searchQuery = searchQuery,
                            selectedPriority = priorityFilter,
                            totalCount = allTasks.size,
                            visibleCount = visibleTasks.size,
                            totalStoryPoints = totalStoryPoints,
                            onSearchChange = viewModel::setSearchQuery,
                            onPriorityChange = viewModel::setPriorityFilter
                        )

                        val hasActiveFilter = searchQuery.isNotBlank() || priorityFilter != null
                        KanbanBoardGrid(
                            columns = columnSpecs,
                            tasks = visibleTasks,
                            taskId = { it.id },
                            taskStatus = { task ->
                                val key = KanbanColumnConfig.sanitizeColumnKey(task.columnStatus)
                                if (key in orderedKeys) key else orderedKeys.firstOrNull() ?: key
                            },
                            selectedStatus = selectedColumnKey,
                            onSelectStatus = viewModel::selectColumn,
                            onEditColumn = { spec ->
                                editingColumn = columns.firstOrNull { it.columnKey == spec.status }
                            },
                            emptyColumnMessage = { spec ->
                                if (hasActiveFilter) {
                                    "No matching tasks in ${spec.title}"
                                } else {
                                    when (spec.status) {
                                        com.example.model.TaskColumn.BACKLOG.name -> "Your ${spec.title} is crystal clear"
                                        com.example.model.TaskColumn.IN_PROGRESS.name -> "Nothing in flight right now"
                                        com.example.model.TaskColumn.AUDIT_QA.name -> "Audit & QA queue is all caught up"
                                        com.example.model.TaskColumn.SHIPPED.name -> "Ready for your next win"
                                        else -> "Nothing in ${spec.title} yet"
                                    }
                                }
                            },
                            emptyColumnSubtitle = { spec ->
                                if (hasActiveFilter) {
                                    "Adjust your search or priority filter, or add a new card here."
                                } else {
                                    when (spec.status) {
                                        com.example.model.TaskColumn.BACKLOG.name ->
                                            "Capture fresh ideas or upcoming roadmap items here."
                                        com.example.model.TaskColumn.IN_PROGRESS.name ->
                                            "Long-press and drag a ready card here when you start building."
                                        com.example.model.TaskColumn.AUDIT_QA.name ->
                                            "Drop cards here when they are ready for code audit or QA."
                                        com.example.model.TaskColumn.SHIPPED.name ->
                                            "Completed work lands here — drag finished tasks across!"
                                        else ->
                                            "Drag any card here or tap Add task to start tracking ${spec.title}."
                                    }
                                }
                            },
                            onAddTaskInColumn = { spec ->
                                viewModel.selectColumn(spec.status)
                                createTaskTargetColumnKey = spec.status
                                showCreateTaskDialog = true
                            },
                            onMoveTask = { task, targetKey ->
                                viewModel.selectColumn(targetKey)
                                viewModel.moveTask(task.id, targetKey, task.sortOrder)
                            },
                            onReorderTask = { task, delta ->
                                viewModel.reorderTask(task, delta)
                            },
                            externalDraggingTask = dragState.draggingTask,
                            externalHoveredStatus = dragState.hoveredColumnKey,
                            externalDragOverlayOrigin = dragState.dragOverlayOrigin,
                            externalDragOverlaySize = dragState.dragOverlaySize,
                            onStartDragTask = { task, origin, size ->
                                viewModel.startDrag(task, origin, size)
                            },
                            onDragTaskDelta = { delta, hoveredKey ->
                                viewModel.updateDrag(delta, hoveredKey)
                            },
                            onHoveredColumnChanged = { hoveredKey ->
                                viewModel.updateHoveredColumn(hoveredKey)
                            },
                            onEndDragTask = { cancelled ->
                                viewModel.endDrag(cancelled)
                            },
                            modifier = Modifier.weight(1f)
                        ) { task, isDragging ->
                            val currentKey = KanbanColumnConfig.sanitizeColumnKey(task.columnStatus)
                            val colIndex = orderedKeys.indexOf(currentKey).coerceAtLeast(0)
                            KanbanTaskCard(
                                task = task,
                                canMovePrev = colIndex > 0,
                                canMoveNext = colIndex < orderedKeys.lastIndex,
                                isDragging = isDragging,
                                onEdit = { editingTask = task },
                                onMoveLeft = {
                                    if (colIndex > 0) {
                                        val prevKey = orderedKeys[colIndex - 1]
                                        viewModel.selectColumn(prevKey)
                                        viewModel.moveTask(task.id, prevKey, task.sortOrder)
                                    }
                                },
                                onMoveRight = {
                                    if (colIndex < orderedKeys.lastIndex) {
                                        val nextKey = orderedKeys[colIndex + 1]
                                        viewModel.selectColumn(nextKey)
                                        viewModel.moveTask(task.id, nextKey, task.sortOrder)
                                    }
                                },
                                onDelete = { viewModel.deleteTask(task.id) },
                                onCyclePriority = { viewModel.cycleTaskPriority(task) },
                                onAdvanceChecklist = { viewModel.advanceTaskChecklist(task) },
                                onDuplicate = { viewModel.duplicateTask(task) }
                            )
                        }
                    }
                }
            } else {
                MonetizationAndScaleTab(totalTasks = allTasks.size)
            }
        }
    }

    if (showCreateTaskDialog || editingTask != null) {
        val target = editingTask
        TaskEditorDialog(
            initialTask = target,
            columns = columns,
            defaultColumnKey = target?.columnStatus ?: createTaskTargetColumnKey ?: selectedColumnKey,
            onDismiss = {
                showCreateTaskDialog = false
                createTaskTargetColumnKey = null
                editingTask = null
            },
            onSave = { title, summary, columnKey, priority, assignee, tagsCsv, points, due, done, total ->
                if (target == null) {
                    viewModel.addTask(
                        title = title,
                        summary = summary,
                        columnKey = columnKey,
                        priority = priority,
                        assignee = assignee,
                        tagsCsv = tagsCsv,
                        storyPoints = points,
                        dueDateLabel = due,
                        checklistDone = done,
                        checklistTotal = total,
                        nextOrder = allTasks.size.toLong()
                    )
                } else {
                    viewModel.updateTask(
                        target.copy(
                            title = title,
                            summary = summary,
                            columnStatus = columnKey,
                            priority = priority.name,
                            assignee = assignee,
                            tagsCsv = tagsCsv,
                            storyPoints = points,
                            dueDateLabel = due,
                            checklistDone = done,
                            checklistTotal = total
                        )
                    )
                }
                showCreateTaskDialog = false
                createTaskTargetColumnKey = null
                editingTask = null
            }
        )
    }

    if (showColumnsManager) {
        ColumnManagerDialog(
            columns = columns,
            tasks = allTasks,
            onDismiss = { showColumnsManager = false },
            onAddColumn = { showCreateColumnDialog = true },
            onEditColumn = { col -> editingColumn = col },
            onMoveOrder = { key, delta -> viewModel.moveColumnOrder(key, delta) },
            onDeleteColumn = { key -> viewModel.deleteColumn(key) },
            onResetDefaults = { viewModel.resetColumns() }
        )
    }

    if (showCreateColumnDialog || editingColumn != null) {
        val colTarget = editingColumn
        ColumnEditorDialog(
            initialColumn = colTarget,
            onDismiss = {
                showCreateColumnDialog = false
                editingColumn = null
            },
            onSave = { title, colorHex, wipLimit ->
                viewModel.saveColumn(colTarget, title, colorHex, wipLimit)
                showCreateColumnDialog = false
                editingColumn = null
            }
        )
    }
}
