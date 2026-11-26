package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CachedTaskEntity
import com.example.di.DatabaseModule
import com.example.model.TaskColumn
import com.example.model.TaskPriority
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TaskRoomDaoTest {

    @Test
    fun `app database getInstance and Hilt DatabaseModule return same singleton and TaskDao`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = AppDatabase.getInstance(context)
        val second = DatabaseModule.provideAppDatabase(context)
        assertSame(first, second)
        assertSame(first.taskDao(), DatabaseModule.provideTaskDao(second))
    }

    @Test
    fun `task dao handles full CRUD lifecycle`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = db.taskDao()
            val task = CachedTaskEntity(
                id = "crud_task_1",
                userId = "uid_1",
                projectId = "proj_1",
                title = "Initial Task",
                summary = "Verify Room DAO CRUD",
                columnStatus = TaskColumn.BACKLOG.name,
                priority = TaskPriority.MEDIUM.name,
                assignee = "Core Team",
                sortOrder = 0L,
                tagsCsv = "room, crud",
                storyPoints = 3,
                dueDateLabel = "Sprint 15",
                checklistDone = 0,
                checklistTotal = 2,
                updatedAtMillis = 1000L
            )

            // Create & real-time Flow observation
            dao.insert(task)
            val created = dao.getById("crud_task_1")
            assertEquals("Initial Task", created?.title)
            assertEquals(1, dao.observeAllTasks().first().size)
            assertEquals(1, dao.observeByColumn("uid_1", TaskColumn.BACKLOG.name).first().size)

            // Update
            val updatedEntity = task.copy(
                title = "Updated Task",
                columnStatus = TaskColumn.IN_PROGRESS.name,
                checklistDone = 2,
                updatedAtMillis = 2000L
            )
            dao.update(updatedEntity)
            val afterUpdate = dao.getById("crud_task_1")
            assertEquals("Updated Task", afterUpdate?.title)
            assertEquals(TaskColumn.IN_PROGRESS.name, afterUpdate?.columnStatus)
            assertEquals(0, dao.observeByColumn("uid_1", TaskColumn.BACKLOG.name).first().size)
            assertEquals(1, dao.observeByColumn("uid_1", TaskColumn.IN_PROGRESS.name).first().size)

            // Delete
            dao.delete(updatedEntity)
            assertNull(dao.getById("crud_task_1"))
            assertEquals(0, dao.observeAllTasks().first().size)
        } finally {
            db.close()
        }
    }
}
