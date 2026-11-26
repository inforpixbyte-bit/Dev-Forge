package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import com.example.model.KanbanColumnConfig
import com.example.model.PackageArtifact
import com.example.model.PackageEcosystem
import com.example.model.RoadmapTask
import com.example.model.WorkspaceFileItem
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_packages")
data class CachedPackageEntity(
    @PrimaryKey val id: String,
    val ecosystem: String,
    val name: String,
    val groupOrOwner: String,
    val latestVersion: String,
    val license: String,
    val description: String,
    val popularityLabel: String,
    val downloadUrl: String,
    val checksumSha256: String,
    val cachedAtMillis: Long,
    val pinned: Boolean = false
) {
    fun toDomain(): PackageArtifact = PackageArtifact(
        id = id,
        ecosystem = PackageEcosystem.entries.firstOrNull { it.name == ecosystem } ?: PackageEcosystem.MAVEN,
        name = name,
        groupOrOwner = groupOrOwner,
        latestVersion = latestVersion,
        license = license,
        description = description,
        popularityLabel = popularityLabel,
        downloadUrl = downloadUrl,
        checksumSha256 = checksumSha256,
        cachedAtMillis = cachedAtMillis,
        pinned = pinned
    )

    companion object {
        fun fromDomain(item: PackageArtifact): CachedPackageEntity = CachedPackageEntity(
            id = item.id,
            ecosystem = item.ecosystem.name,
            name = item.name,
            groupOrOwner = item.groupOrOwner,
            latestVersion = item.latestVersion,
            license = item.license,
            description = item.description,
            popularityLabel = item.popularityLabel,
            downloadUrl = item.downloadUrl,
            checksumSha256 = item.checksumSha256,
            cachedAtMillis = item.cachedAtMillis,
            pinned = item.pinned
        )
    }
}

@Entity(tableName = "cached_files")
data class CachedFileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val relativePath: String,
    val content: String,
    val sha256: String,
    val sourceType: String,
    val updatedAtMillis: Long
) {
    fun toDomain(): WorkspaceFileItem = WorkspaceFileItem(
        id = id,
        name = name,
        relativePath = relativePath,
        content = content,
        sha256 = sha256,
        sourceType = sourceType,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "cached_tasks")
data class CachedTaskEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val projectId: String,
    val title: String,
    val summary: String,
    val columnStatus: String,
    val priority: String,
    val assignee: String,
    val sortOrder: Long,
    val tagsCsv: String,
    val storyPoints: Int,
    val dueDateLabel: String,
    val checklistDone: Int,
    val checklistTotal: Int,
    val updatedAtMillis: Long,
    val pendingSync: Boolean = false,
    val pendingDelete: Boolean = false
) {
    fun toDomain(): RoadmapTask = RoadmapTask(
        id = id,
        userId = userId,
        projectId = projectId,
        title = title,
        summary = summary,
        columnStatus = columnStatus,
        priority = priority,
        assignee = assignee,
        sortOrder = sortOrder,
        tagsCsv = tagsCsv,
        storyPoints = storyPoints,
        dueDateLabel = dueDateLabel,
        checklistDone = checklistDone,
        checklistTotal = checklistTotal
    )

    companion object {
        fun fromDomain(
            task: RoadmapTask,
            pendingSync: Boolean = false,
            pendingDelete: Boolean = false,
            updatedAtMillis: Long = System.currentTimeMillis()
        ): CachedTaskEntity = CachedTaskEntity(
            id = task.id,
            userId = task.userId,
            projectId = task.projectId,
            title = task.title,
            summary = task.summary,
            columnStatus = task.columnStatus,
            priority = task.priority,
            assignee = task.assignee,
            sortOrder = task.sortOrder,
            tagsCsv = task.tagsCsv,
            storyPoints = task.storyPoints,
            dueDateLabel = task.dueDateLabel,
            checklistDone = task.checklistDone,
            checklistTotal = task.checklistTotal,
            updatedAtMillis = updatedAtMillis,
            pendingSync = pendingSync,
            pendingDelete = pendingDelete
        )
    }
}

@Entity(tableName = "cached_columns")
data class CachedColumnEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val columnKey: String,
    val title: String,
    val colorHex: Long,
    val wipLimit: Int,
    val sortOrder: Int,
    val systemDefault: Boolean,
    val updatedAtMillis: Long,
    val pendingSync: Boolean = false,
    val pendingDelete: Boolean = false
) {
    fun toDomain(): KanbanColumnConfig = KanbanColumnConfig(
        id = id,
        userId = userId,
        columnKey = columnKey,
        title = title,
        colorHex = colorHex,
        wipLimit = wipLimit,
        sortOrder = sortOrder,
        systemDefault = systemDefault
    )

    companion object {
        fun fromDomain(
            col: KanbanColumnConfig,
            pendingSync: Boolean = false,
            pendingDelete: Boolean = false,
            updatedAtMillis: Long = System.currentTimeMillis()
        ): CachedColumnEntity = CachedColumnEntity(
            id = col.id.ifBlank { "col_${col.columnKey.lowercase()}" },
            userId = col.userId,
            columnKey = col.columnKey,
            title = col.title,
            colorHex = col.colorHex,
            wipLimit = col.wipLimit,
            sortOrder = col.sortOrder,
            systemDefault = col.systemDefault,
            updatedAtMillis = updatedAtMillis,
            pendingSync = pendingSync,
            pendingDelete = pendingDelete
        )
    }
}

@Entity(tableName = "board_init_state")
data class BoardInitEntity(
    @PrimaryKey val userId: String,
    val seededAtMillis: Long
)

@Dao
interface PackageCacheDao {
    @Query("SELECT * FROM cached_packages ORDER BY pinned DESC, cachedAtMillis DESC LIMIT 120")
    fun observeAll(): Flow<List<CachedPackageEntity>>

    @Query("SELECT * FROM cached_packages WHERE name LIKE '%' || :query || '%' OR groupOrOwner LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%' ORDER BY pinned DESC, cachedAtMillis DESC")
    suspend fun searchOffline(query: String): List<CachedPackageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedPackageEntity>)

    @Query("UPDATE cached_packages SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("SELECT COUNT(*) FROM cached_packages")
    suspend fun count(): Int
}

@Dao
interface FileCacheDao {
    @Query("SELECT * FROM cached_files ORDER BY updatedAtMillis DESC")
    fun observeFiles(): Flow<List<CachedFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: CachedFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(files: List<CachedFileEntity>)

    @Query("DELETE FROM cached_files WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ColumnCacheDao {
    @Query("SELECT * FROM cached_columns WHERE userId = :userId AND pendingDelete = 0 ORDER BY sortOrder ASC")
    fun observeByUser(userId: String): Flow<List<CachedColumnEntity>>

    @Query("SELECT * FROM cached_columns WHERE userId = :userId")
    suspend fun getAllByUser(userId: String): List<CachedColumnEntity>

    @Query("SELECT * FROM cached_columns WHERE userId = :userId AND (pendingSync = 1 OR pendingDelete = 1)")
    suspend fun getPendingSync(userId: String): List<CachedColumnEntity>

    @Query("SELECT COUNT(*) FROM cached_columns WHERE userId = :userId AND (pendingSync = 1 OR pendingDelete = 1)")
    fun observePendingCount(userId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(column: CachedColumnEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(columns: List<CachedColumnEntity>)

    @Query("DELETE FROM cached_columns WHERE id = :columnId")
    suspend fun deleteById(columnId: String)

    @Query("DELETE FROM cached_columns WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}

@Dao
interface BoardInitDao {
    @Query("SELECT * FROM board_init_state WHERE userId = :userId LIMIT 1")
    suspend fun getInitState(userId: String): BoardInitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markSeeded(state: BoardInitEntity)
}
