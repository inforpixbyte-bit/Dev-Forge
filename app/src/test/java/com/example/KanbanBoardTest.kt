package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.board.OfflineFirstKanbanRepository
import com.example.data.local.AppDatabase
import com.example.model.KanbanColumnConfig
import com.example.model.RoadmapTask
import com.example.model.TaskColumn
import com.example.model.TaskPriority
import com.example.ui.components.KanbanBoard
import com.example.ui.components.KanbanColumnSpec
import com.example.ui.screens.KanbanBoard as KanbanBoardScreen
import com.example.ui.theme.DevForgeTheme
import com.example.viewmodel.TaskViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h640dp-mdpi")
class KanbanBoardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `kanban board groups tasks by status, shows WIP limits, and supports cross-column drag and drop`() {
        var tasks by mutableStateOf(
            listOf(
                RoadmapTask(id = "t1", title = "Task Alpha", columnStatus = TaskColumn.BACKLOG.name),
                RoadmapTask(id = "t2", title = "Task Beta", columnStatus = TaskColumn.IN_PROGRESS.name),
                RoadmapTask(id = "t3", title = "Task Gamma", columnStatus = TaskColumn.SHIPPED.name)
            )
        )
        var selectedColumn by mutableStateOf(TaskColumn.BACKLOG.name)
        var movedToStatus: String? = null

        val columns = listOf(
            KanbanColumnSpec(TaskColumn.BACKLOG.name, "Backlog", Color(0xFF8B949E), wipLimit = 0),
            KanbanColumnSpec(TaskColumn.IN_PROGRESS.name, "In Progress", Color(0xFF58A6FF), wipLimit = 1),
            KanbanColumnSpec(TaskColumn.SHIPPED.name, "Done", Color(0xFF3FB950), wipLimit = 0)
        )

        composeTestRule.setContent {
            DevForgeTheme {
                Box(modifier = Modifier.size(width = 960.dp, height = 640.dp)) {
                    KanbanBoard(
                        columns = columns,
                        tasks = tasks,
                        taskId = { it.id },
                        taskStatus = { it.columnStatus },
                        selectedStatus = selectedColumn,
                        onSelectStatus = { selectedColumn = it },
                        onMoveTask = { task, targetStatus ->
                            movedToStatus = targetStatus
                            selectedColumn = targetStatus
                            tasks = tasks.map {
                                if (it.id == task.id) it.copy(columnStatus = targetStatus) else it
                            }
                        },
                        onReorderTask = { _, _ -> },
                        modifier = Modifier.fillMaxSize()
                    ) { task, _ ->
                        Card(modifier = Modifier.padding(4.dp)) {
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Backlog (1)").assertIsDisplayed()
        composeTestRule.onNodeWithText("In Progress (1)").assertIsDisplayed()
        composeTestRule.onNodeWithText("1/1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Done (1)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Task Alpha").assertIsDisplayed()

        val cardBounds = composeTestRule.onNodeWithTag("kanban_card_t1").fetchSemanticsNode().boundsInRoot
        val targetColBounds = composeTestRule.onNodeWithTag("kanban_column_in_progress").fetchSemanticsNode().boundsInRoot
        val delta = targetColBounds.center - cardBounds.center

        composeTestRule.onNodeWithTag("kanban_card_t1").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 150L)
            moveBy(Offset(delta.x * 0.5f, delta.y * 0.5f))
            moveBy(Offset(delta.x * 0.5f, delta.y * 0.5f))
            up()
        }

        composeTestRule.waitForIdle()

        assertEquals(TaskColumn.IN_PROGRESS.name, movedToStatus)
        assertEquals(TaskColumn.IN_PROGRESS.name, tasks.first { it.id == "t1" }.columnStatus)
        composeTestRule.onNodeWithText("Backlog (0)").assertIsDisplayed()
        composeTestRule.onNodeWithText("In Progress (2)").assertIsDisplayed()
        composeTestRule.onNodeWithText("2/1 WIP!").assertIsDisplayed()
    }

    @Test
    fun `offline persistence layer stores enriched tasks and custom columns and reassigns tasks on column delete`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val repo = OfflineFirstKanbanRepository(
                localDb = db,
                cloudRepo = null,
                userId = "test_user"
            )

            // Seed default columns and starter tasks on initial Room DB creation
            val initialCols = repo.observeColumns().first()
            assertEquals(4, initialCols.size)
            val initialTasks = repo.observeTasks().first()
            assertEquals(3, initialTasks.size)

            // Add custom column
            val customCol = KanbanColumnConfig(
                id = "col_code_review",
                userId = "test_user",
                columnKey = "CODE_REVIEW",
                title = "Code Review",
                colorHex = 0xFFA371F7L,
                wipLimit = 2,
                sortOrder = 4,
                systemDefault = false
            )
            repo.upsertColumn(customCol)

            val colsAfterAdd = repo.observeColumns().first()
            assertEquals(5, colsAfterAdd.size)
            assertTrue(colsAfterAdd.any { it.columnKey == "CODE_REVIEW" && it.wipLimit == 2 })

            // Add enriched task into custom column
            repo.addTask(
                RoadmapTask(
                    id = "task_custom_1",
                    userId = "test_user",
                    projectId = "proj_1",
                    title = "Verify Room offline queue",
                    summary = "Ensure deferred sync marks pending rows",
                    columnStatus = "CODE_REVIEW",
                    priority = TaskPriority.HIGH.name,
                    assignee = "Core Team",
                    sortOrder = 3L,
                    tagsCsv = "room, offline",
                    storyPoints = 5,
                    dueDateLabel = "Sprint 15",
                    checklistDone = 2,
                    checklistTotal = 3
                )
            )

            val savedTasks = repo.observeTasks().first()
            assertEquals(4, savedTasks.size)
            val savedTask = savedTasks.first { it.id == "task_custom_1" }
            assertEquals(listOf("room", "offline"), savedTask.parsedTags())
            assertEquals(5, savedTask.storyPoints)
            assertEquals("Sprint 15", savedTask.dueDateLabel)
            assertEquals(2, savedTask.checklistDone)
            assertEquals(3, savedTask.checklistTotal)
            assertTrue(repo.observePendingSyncCount().first() >= 2)

            // Deleting custom column moves tasks safely to fallback column
            repo.deleteColumn("CODE_REVIEW", TaskColumn.BACKLOG.name)
            val colsAfterDelete = repo.observeColumns().first()
            assertEquals(4, colsAfterDelete.size)
            val movedTask = repo.observeTasks().first().first { it.id == "task_custom_1" }
            assertEquals(TaskColumn.BACKLOG.name, movedTask.columnStatus)
        } finally {
            db.close()
        }
    }

    @Test
    fun `kanban board screen consumes TaskViewModel and moves tasks across columns via drag and drop`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val viewModel = TaskViewModel(
                taskDao = db.taskDao(),
                columnCacheDao = db.columnCacheDao(),
                boardInitDao = db.boardInitDao()
            )

            composeTestRule.setContent {
                DevForgeTheme {
                    Box(modifier = Modifier.size(width = 960.dp, height = 640.dp)) {
                        KanbanBoardScreen(viewModel = viewModel)
                    }
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                viewModel.tasksState.value is com.example.model.UiState.Success
            }
            composeTestRule.waitForIdle()

            // Starter task 0 starts in BACKLOG
            composeTestRule.onNodeWithText("Audit build.gradle.kts dependencies").assertIsDisplayed()

            val cardBounds = composeTestRule.onNodeWithTag("kanban_card_starter_task_0").fetchSemanticsNode().boundsInRoot
            val targetColBounds = composeTestRule.onNodeWithTag("kanban_column_in_progress").fetchSemanticsNode().boundsInRoot
            val delta = targetColBounds.center - cardBounds.center

            composeTestRule.onNodeWithTag("kanban_card_starter_task_0").performTouchInput {
                down(center)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 150L)
                moveBy(Offset(delta.x * 0.5f, delta.y * 0.5f))
                moveBy(Offset(delta.x * 0.5f, delta.y * 0.5f))
                up()
            }

            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                val tasks = (viewModel.tasksState.value as? com.example.model.UiState.Success)?.data.orEmpty()
                tasks.firstOrNull { it.id == "starter_task_0" }?.columnStatus == TaskColumn.IN_PROGRESS.name
            }
            composeTestRule.waitForIdle()

            val updatedTask = kotlinx.coroutines.runBlocking {
                db.taskDao().getById("starter_task_0")?.toDomain()
            }
            assertEquals(TaskColumn.IN_PROGRESS.name, updatedTask?.columnStatus)
            assertEquals(false, viewModel.dragState.value.isDragging)

            // Verify checklist advancement, priority cycling, search/priority filtering, and duplication
            viewModel.advanceTaskChecklist(updatedTask!!)
            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                kotlinx.coroutines.runBlocking { db.taskDao().getById("starter_task_0")?.checklistDone } == 2
            }

            val afterChecklist = kotlinx.coroutines.runBlocking {
                db.taskDao().getById("starter_task_0")!!.toDomain()
            }
            viewModel.cycleTaskPriority(afterChecklist)
            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                kotlinx.coroutines.runBlocking { db.taskDao().getById("starter_task_0")?.priority } == TaskPriority.CRITICAL.name
            }

            val afterPriority = kotlinx.coroutines.runBlocking {
                db.taskDao().getById("starter_task_0")!!.toDomain()
            }
            viewModel.duplicateTask(afterPriority)
            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                kotlinx.coroutines.runBlocking { db.taskDao().getAllByUser(TaskViewModel.DEFAULT_LOCAL_USER) }.size == 4
            }

            viewModel.setSearchQuery("PWA")
            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                val filtered = (viewModel.filteredTasksState.value as? com.example.model.UiState.Success)?.data
                filtered?.size == 1 && filtered.first().id == "starter_task_1"
            }
            viewModel.setPriorityFilter(TaskPriority.CRITICAL)
            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                val filtered = (viewModel.filteredTasksState.value as? com.example.model.UiState.Success)?.data
                filtered?.isEmpty() == true
            }
            viewModel.setSearchQuery("")
            viewModel.setPriorityFilter(null)

            viewModel.clearColumnTasks(TaskColumn.IN_PROGRESS.name)
            composeTestRule.waitUntil(timeoutMillis = 5000L) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                val remaining = kotlinx.coroutines.runBlocking {
                    db.taskDao().getAllByUser(TaskViewModel.DEFAULT_LOCAL_USER)
                        .filter { !it.pendingDelete }
                }
                remaining.none { it.columnStatus == TaskColumn.IN_PROGRESS.name }
            }
            composeTestRule.waitForIdle()

            // Verify friendly empty-state illustration, message, and Add task action render for empty column
            composeTestRule.onNodeWithTag("kanban_empty_state_in_progress").assertIsDisplayed()
            composeTestRule.onNodeWithTag("kanban_empty_illustration_in_progress").assertIsDisplayed()
            composeTestRule.onNodeWithText("Nothing in flight right now").assertIsDisplayed()
            composeTestRule.onNodeWithTag("kanban_empty_add_in_progress").assertIsDisplayed()
        } finally {
            db.close()
        }
    }
}
