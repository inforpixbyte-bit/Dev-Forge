# Data & Persistence Guide

DevForge uses a **dual-layer offline-first architecture**:
1. **Local SQLite (Room v3)** via `AppDatabase` (`devforge_offline_cache.db`) for immediate reads, offline resilience, and queued writes.
2. **Cloud Firestore** (scoped per authenticated Firebase user under `/users/{userId}/...`) for cross-device real-time synchronization.

---

## 1. Room Database (`AppDatabase`)

Defined in `app/src/main/java/com/example/data/local/AppDatabase.kt` (`version = 3`, `exportSchema = false`, destructive migration fallback enabled) and provided as a `@Singleton` via Hilt `DatabaseModule`.

### Exposed DAOs
- `taskDao(): TaskDao` (`app/src/main/java/com/example/data/local/TaskDao.kt`)
- `packageCacheDao(): PackageCacheDao` (`LocalCacheDatabase.kt`)
- `fileCacheDao(): FileCacheDao` (`LocalCacheDatabase.kt`)
- `columnCacheDao(): ColumnCacheDao` (`LocalCacheDatabase.kt`)
- `boardInitDao(): BoardInitDao` (`LocalCacheDatabase.kt`)

### Entities (`LocalCacheDatabase.kt`)

| Entity Class | Table Name | Primary Key | Purpose |
| :--- | :--- | :--- | :--- |
| `CachedTaskEntity` | `cached_tasks` | `id` | Stores Kanban tasks (`userId`, `projectId`, `title`, `summary`, `columnStatus`, `priority`, `assignee`, `sortOrder`, `tagsCsv`, `storyPoints`, `dueDateLabel`, `checklistDone`, `checklistTotal`, `updatedAtMillis`, `pendingSync`, `pendingDelete`) |
| `CachedColumnEntity` | `cached_columns` | `id` | Stores Kanban columns (`userId`, `columnKey`, `title`, `colorHex`, `wipLimit`, `sortOrder`, `systemDefault`, `updatedAtMillis`, `pendingSync`, `pendingDelete`) |
| `BoardInitEntity` | `board_init_state` | `userId` | One-time per-user starter seed marker (`seededAtMillis`) |
| `CachedPackageEntity` | `cached_packages` | `id` | Cached Maven/npm/GitHub/AI package metadata and `pinned` state |
| `CachedFileEntity` | `cached_files` | `id` | Cached workspace source files with SHA-256 checksums |

### `TaskDao` Operations (`TaskDao.kt`)
- **Reactive `Flow` Queries**:
  - `observeAllTasks(): Flow<List<CachedTaskEntity>>`
  - `observeByUser(userId: String): Flow<List<CachedTaskEntity>>`
  - `observeByColumn(userId: String, columnStatus: String): Flow<List<CachedTaskEntity>>`
  - `observePendingCount(userId: String): Flow<Int>`
- **Suspend Queries & Mutations**:
  - `getAllByUser(userId: String): List<CachedTaskEntity>`
  - `getById(taskId: String): CachedTaskEntity?`
  - `getPendingSync(userId: String): List<CachedTaskEntity>`
  - `@Insert(onConflict = REPLACE) insert(task)` and `insertAll(tasks)`
  - `@Update update(task)`
  - `reassignColumnStatus(userId, fromKey, targetKey, now)`
  - `@Delete delete(task)` and `deleteById(taskId)`

---

## 2. Offline-First Kanban Sync (`OfflineFirstKanbanRepository`)

Implemented in `app/src/main/java/com/example/data/board/KanbanPersistenceRepository.kt`:

1. **First-Time Seeding (`ensureLocalBoardInitialized`)**:
   - Guarded by an in-memory `Mutex` + persistent `BoardInitDao`.
   - Seeds 4 default columns (`BACKLOG`, `IN_PROGRESS` [WIP 4], `AUDIT_QA` [WIP 3], `SHIPPED` ["Done"]) from `KanbanColumnConfig.defaultColumns(userId)`.
   - Seeds 3 starter tasks from `RoadmapTask.starterTasks(userId)`.
   - Marks `BoardInitEntity(userId, now)` so deleted starter items are not re-seeded on subsequent launches.
2. **Optimistic Local Writes + Deferred Sync Queue**:
   - `addTask`, `updateTask`, `moveTask`, `upsertColumn`, and `moveColumnOrder` write to Room immediately with `pendingSync = true`, then attempt Firestore write. On success, `pendingSync` is cleared to `false`.
   - `deleteTask` and `deleteColumn` mark `pendingDelete = true, pendingSync = true` locally before attempting remote deletion, removing the local row once remote delete succeeds.
   - `deleteColumn(columnKey, fallbackColumnKey)` safeguards against leaving zero columns and reassigns all tasks from the deleted column to `fallbackColumnKey` via `taskDao.reassignColumnStatus`.
   - `syncPending()` flushes all queued column and task mutations/deletions to Firestore and returns the synced count.
3. **Remote Merge Conflict Rule**:
   - `mergeRemoteTasksIntoCache` and `mergeRemoteColumnsIntoCache` preserve any local record where `pendingSync || pendingDelete` is `true`, and remove clean local records deleted remotely.

---

## 3. Cloud Firestore Schema & Security Rules

Defined in `firebase-blueprint.json` and enforced in `firestore.rules`. The app accesses the Firestore instance configured by `@string/firestore_database_id`.

### User-Scoped Collections

| Path | Entity | Mutability |
| :--- | :--- | :--- |
| `/users/{userId}/projects/{projectId}` | `ProjectDoc` | Create, Read, Update (`userId` & `createdAt` immutable), Delete |
| `/users/{userId}/tasks/{taskId}` | `RoadmapTask` | Create, Read, Update (`userId` & `createdAt` immutable), Delete |
| `/users/{userId}/boardColumns/{columnId}` | `KanbanColumnConfig` | Create, Read, Update (`userId`, `columnKey`, `createdAt` immutable), Delete |
| `/users/{userId}/workspaces/{workspaceId}` | `TenantWorkspace` | Create, Read, Update (`userId` & `createdAt` immutable), Delete |
| `/users/{userId}/auditLogs/{logId}` | `AuditLogEntry` | **Append-only** (Create & Read only; `update, delete: if false`) |
| `/users/{userId}/chatMessages/{messageId}` | `SyncChatMessage` | Create, Read, Delete (`update: if false`) |

### Security Rule Invariants (`firestore.rules`)
- Default deny (`match /{document=**} { allow read, write: if false; }`).
- Owner-only access (`request.auth != null && request.auth.uid == userId`).
- Strict document ID validation (`^[a-zA-Z0-9_-]+$`, 1–128 chars).
- Exact field allow-lists (`hasAll` + `hasOnly` on create, `affectedKeys().hasOnly(...)` on update).
- Server timestamp enforcement (`ts is timestamp && ts <= request.time`) via `FieldValue.serverTimestamp()`.
- Uppercase column key validation (`^[A-Z0-9_]+$`, 2–40 chars) and bounded numeric ranges (`sortOrder` 0..100000, `storyPoints` 0..100, `wipLimit` 0..500).
