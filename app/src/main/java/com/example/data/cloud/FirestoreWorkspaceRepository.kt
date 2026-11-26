package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.AuditCategory
import com.example.model.AuditLogEntry
import com.example.model.AuditStatus
import com.example.model.ChatMode
import com.example.model.KanbanColumnConfig
import com.example.model.PlanTier
import com.example.model.ProjectDoc
import com.example.model.RoadmapTask
import com.example.model.SyncChatMessage
import com.example.model.TaskColumn
import com.example.model.TaskPriority
import com.example.model.TenantWorkspace
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreWorkspaceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeProjects(uid: String): Flow<List<ProjectDoc>> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$uid/projects"
        emitAll(
            userDoc(uid).collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ProjectDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, uid, path)
                    throw error
                }
        )
    }

    fun observeTasks(uid: String): Flow<List<RoadmapTask>> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$uid/tasks"
        emitAll(
            userDoc(uid).collection("tasks")
                .orderBy("sortOrder", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RoadmapTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, uid, path)
                    throw error
                }
        )
    }

    fun observeBoardColumns(uid: String): Flow<List<KanbanColumnConfig>> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$uid/boardColumns"
        emitAll(
            userDoc(uid).collection("boardColumns")
                .orderBy("sortOrder", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(KanbanColumnConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, uid, path)
                    throw error
                }
        )
    }

    fun observeWorkspaces(uid: String): Flow<List<TenantWorkspace>> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$uid/workspaces"
        emitAll(
            userDoc(uid).collection("workspaces")
                .snapshots()
                .map { snap ->
                    snap.toObjects(TenantWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, uid, path)
                    throw error
                }
        )
    }

    fun observeAuditLogs(uid: String): Flow<List<AuditLogEntry>> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$uid/auditLogs"
        emitAll(
            userDoc(uid).collection("auditLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AuditLogEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, uid, path)
                    throw error
                }
        )
    }

    fun observeChatMessages(uid: String, projectId: String): Flow<List<SyncChatMessage>> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$uid/chatMessages"
        emitAll(
            userDoc(uid).collection("chatMessages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SyncChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.projectId == projectId }
                }
                .catch { error ->
                    logStreamError(error, uid, path)
                    throw error
                }
        )
    }

    private fun logStreamError(error: Throwable, uid: String, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
    }

    suspend fun ensureStarterWorkspace(uid: String): Result<Unit> {
        val path = "users/$uid/projects"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val existingProjects = userDoc(uid).collection("projects").limit(1).get().await()
            if (existingProjects.isEmpty) {
                val starterProjectId = "starter_core_pwa"
                val starterProject = ProjectDoc(
                    userId = uid,
                    name = "DevForge Starter PWA",
                    description = "Reactive cloud-synced HTML/Web & Kotlin/Compose starter workspace.",
                    stack = "Kotlin + Web PWA",
                    tier = "FREE",
                    htmlContent = DEFAULT_STARTER_HTML,
                    kotlinContent = DEFAULT_STARTER_KOTLIN,
                    architectureDoc = DEFAULT_ARCHITECTURE_DOC,
                    diagramNodesJson = DEFAULT_DIAGRAM_JSON
                )
                userDoc(uid).collection("projects").document(starterProjectId)
                    .set(starterProject.toCreateMap(uid)).await()

                val starterTasks = RoadmapTask.starterTasks(uid, starterProjectId)
                starterTasks.forEach { task ->
                    userDoc(uid).collection("tasks").document(task.id)
                        .set(task.toCreateMap(uid)).await()
                }

                ensureDefaultBoardColumnsLocked(uid)

                val defaultWorkspace = TenantWorkspace(
                    userId = uid,
                    name = "Core Cloud Tenant",
                    tenantSlug = "core-cloud",
                    planTier = PlanTier.FREE_CONTRIBUTOR.name,
                    mfaEnforced = true,
                    e2eeEnabled = true,
                    memberCount = 1L,
                    roleSummary = "Owner: You (Google SSO + MFA)"
                )
                userDoc(uid).collection("workspaces").document("default_tenant")
                    .set(defaultWorkspace.toCreateMap(uid)).await()

                val initLog = AuditLogEntry(
                    userId = uid,
                    action = "WORKSPACE_INITIALIZED",
                    category = AuditCategory.WORKSPACE.name,
                    target = starterProjectId,
                    detail = "Provisioned E2EE-ready cloud project, Kanban roadmap, and tenant policy.",
                    status = AuditStatus.SUCCESS.name,
                    durationMs = 145L
                )
                userDoc(uid).collection("auditLogs").document()
                    .set(initLog.toCreateMap(uid)).await()
            } else {
                ensureDefaultBoardColumnsLocked(uid)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createProject(project: ProjectDoc): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = userDoc(uid).collection("projects").document()
        return try {
            docRef.set(project.toCreateMap(uid)).await()
            logAudit(uid, "PROJECT_CREATED", AuditCategory.WORKSPACE, project.name, "Created project (${project.stack})", AuditStatus.SUCCESS, 90L)
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProjectCodeAndDocs(
        projectId: String,
        htmlContent: String? = null,
        kotlinContent: String? = null,
        architectureDoc: String? = null,
        diagramNodesJson: String? = null,
        encryptedSecrets: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        require(projectId.isNotBlank()) { "Project ID must not be blank" }
        val docRef = userDoc(uid).collection("projects").document(projectId)
        return try {
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            htmlContent?.let { updates["htmlContent"] = it.take(120000) }
            kotlinContent?.let { updates["kotlinContent"] = it.take(120000) }
            architectureDoc?.let { updates["architectureDoc"] = it.take(60000) }
            diagramNodesJson?.let { updates["diagramNodesJson"] = it.take(30000) }
            encryptedSecrets?.let { updates["encryptedSecrets"] = it.take(16000) }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    private suspend fun ensureDefaultBoardColumnsLocked(uid: String) {
        val existingCols = userDoc(uid).collection("boardColumns").limit(1).get().await()
        if (existingCols.isEmpty) {
            KanbanColumnConfig.defaultColumns(uid).forEach { col ->
                userDoc(uid).collection("boardColumns").document(col.id)
                    .set(col.toCreateMap(uid)).await()
            }
        }
    }

    suspend fun ensureDefaultBoardColumns(uid: String): Result<Unit> {
        val path = "users/$uid/boardColumns"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            ensureDefaultBoardColumnsLocked(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertTask(task: RoadmapTask): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val tasksCol = userDoc(uid).collection("tasks")
        val sanitizedId = task.id.takeIf { it.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")) }
        val docRef = if (sanitizedId != null) tasksCol.document(sanitizedId) else tasksCol.document()
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(task.toCreateMap(uid)).await()
                logAudit(uid, "TASK_CREATED", AuditCategory.WORKSPACE, task.title, "Added to ${task.columnStatus}", AuditStatus.SUCCESS, 65L)
            } else {
                val safeTotal = task.checklistTotal.coerceIn(0, 100)
                val safeDone = task.checklistDone.coerceIn(0, safeTotal)
                docRef.update(
                    mapOf(
                        "projectId" to task.projectId.take(128).ifBlank { "default" },
                        "title" to task.title.take(120).ifBlank { "Untitled Task" },
                        "summary" to task.summary.take(500),
                        "columnStatus" to KanbanColumnConfig.sanitizeColumnKey(task.columnStatus),
                        "priority" to TaskPriority.fromRaw(task.priority).name,
                        "assignee" to task.assignee.take(80),
                        "sortOrder" to task.sortOrder.coerceIn(0L, 100000L),
                        "tagsCsv" to task.tagsCsv.take(200),
                        "storyPoints" to task.storyPoints.coerceIn(0, 100),
                        "dueDateLabel" to task.dueDateLabel.take(40),
                        "checklistDone" to safeDone,
                        "checklistTotal" to safeTotal,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun addTask(task: RoadmapTask): Result<Unit> =
        upsertTask(task).map { }

    suspend fun moveTask(taskId: String, newColumnKey: String, newOrder: Long): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        require(taskId.isNotBlank()) { "Task ID must not be blank" }
        val docRef = userDoc(uid).collection("tasks").document(taskId)
        return try {
            docRef.update(
                mapOf(
                    "columnStatus" to KanbanColumnConfig.sanitizeColumnKey(newColumnKey),
                    "sortOrder" to newOrder.coerceIn(0L, 100000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun moveTask(taskId: String, newColumn: TaskColumn, newOrder: Long): Result<Unit> =
        moveTask(taskId, newColumn.name, newOrder)

    suspend fun deleteTask(taskId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        require(taskId.isNotBlank())
        val docRef = userDoc(uid).collection("tasks").document(taskId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun upsertBoardColumn(column: KanbanColumnConfig): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeKey = KanbanColumnConfig.sanitizeColumnKey(column.columnKey.ifBlank { column.title })
        val safeDocId = column.id
            .takeIf { it.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")) }
            ?: "col_${safeKey.lowercase().take(48)}"
        val docRef = userDoc(uid).collection("boardColumns").document(safeDocId)
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(column.copy(columnKey = safeKey).toCreateMap(uid)).await()
            } else {
                docRef.update(
                    mapOf(
                        "title" to column.title.take(40).ifBlank { "Column" },
                        "colorHex" to column.colorHex,
                        "wipLimit" to column.wipLimit.coerceIn(0, 500),
                        "sortOrder" to column.sortOrder.coerceIn(0, 100),
                        "systemDefault" to column.systemDefault,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteBoardColumn(columnId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        require(columnId.isNotBlank())
        val docRef = userDoc(uid).collection("boardColumns").document(columnId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun upsertWorkspacePolicy(
        workspaceId: String?,
        workspace: TenantWorkspace
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val col = userDoc(uid).collection("workspaces")
        val docRef = if (workspaceId.isNullOrBlank()) col.document() else col.document(workspaceId)
        return try {
            if (workspaceId.isNullOrBlank()) {
                docRef.set(workspace.toCreateMap(uid)).await()
            } else {
                docRef.update(
                    mapOf(
                        "name" to workspace.name.take(80).ifBlank { "Workspace" },
                        "tenantSlug" to workspace.tenantSlug.take(60).ifBlank { "tenant" },
                        "planTier" to PlanTier.fromRaw(workspace.planTier).name,
                        "mfaEnforced" to workspace.mfaEnforced,
                        "e2eeEnabled" to workspace.e2eeEnabled,
                        "memberCount" to workspace.memberCount.coerceIn(1L, 10000L),
                        "roleSummary" to workspace.roleSummary.take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            logAudit(
                uid,
                "RBAC_POLICY_UPDATED",
                AuditCategory.SECURITY,
                workspace.tenantSlug,
                "Plan=${workspace.planTier}, MFA=${workspace.mfaEnforced}, E2EE=${workspace.e2eeEnabled}",
                AuditStatus.SUCCESS,
                80L
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun addChatMessage(
        projectId: String,
        senderRole: String,
        mode: ChatMode,
        body: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = userDoc(uid).collection("chatMessages").document()
        return try {
            val msg = SyncChatMessage(
                userId = uid,
                projectId = projectId,
                senderRole = senderRole,
                mode = mode.name,
                body = body
            )
            docRef.set(msg.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordAuditLog(
        action: String,
        category: AuditCategory,
        target: String,
        detail: String,
        status: AuditStatus = AuditStatus.SUCCESS,
        durationMs: Long = 120L
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            logAudit(uid, action, category, target, detail, status, durationMs)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun logAudit(
        uid: String,
        action: String,
        category: AuditCategory,
        target: String,
        detail: String,
        status: AuditStatus,
        durationMs: Long
    ) {
        val docRef = userDoc(uid).collection("auditLogs").document()
        val entry = AuditLogEntry(
            userId = uid,
            action = action,
            category = category.name,
            target = target,
            detail = detail,
            status = status.name,
            durationMs = durationMs
        )
        docRef.set(entry.toCreateMap(uid)).await()
    }

    companion object {
        const val DEFAULT_STARTER_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>DevForge Cloud Edge App</title>
  <style>
    body { margin: 0; font-family: system-ui, -apple-system, sans-serif; background: #090d16; color: #f1f5f9; padding: 24px; }
    .card { background: linear-gradient(135deg, #0f172a, #162033); border: 1px solid #334155; border-radius: 16px; padding: 20px; }
    .badge { display: inline-block; background: #083344; color: #22d3ee; padding: 4px 10px; border-radius: 999px; font-size: 12px; font-weight: 600; }
    h1 { margin: 12px 0 8px; font-size: 22px; }
    p { color: #94a3b8; line-height: 1.5; font-size: 14px; }
    button { background: #10b981; color: #022c22; border: 0; border-radius: 10px; padding: 10px 16px; font-weight: 700; cursor: pointer; }
  </style>
</head>
<body>
  <div class="card">
    <span class="badge">LIVE SYNC · PWA READY</span>
    <h1>DevForge Edge Console</h1>
    <p>Edit this HTML in the Studio tab or tap Convert to PWA to bundle a service worker and responsive manifest.</p>
    <button onclick="document.getElementById('status').innerText='Health Check: 200 OK (12ms)'">Ping Edge Node</button>
    <p id="status" style="color:#22d3ee;margin-top:12px;"></p>
  </div>
</body>
</html>"""

        const val DEFAULT_STARTER_KOTLIN = """// app/build.gradle.kts - Managed by DevForge Dependency Auditor
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.room:room-runtime:2.6.1")
}"""

        const val DEFAULT_ARCHITECTURE_DOC = """# DevForge Cloud Architecture & Scale Plan

## 1. Multi-Region High-Scale Topology
- **Edge & CDN**: Anycast edge routing with Brotli compression & PWA offline caching.
- **Sync Plane**: Cloud Firestore Enterprise with real-time snapshot streams & Room local SQLite fallback.
- **Security**: Google Sign-In (Credential Manager), Firebase App Check attestation, AES-256-GCM AndroidKeyStore E2EE vault, and immutable audit trails.

## 2. Standard CLI Commands & CI/CD
```bash
# Audit & assemble signed Android APK
gradle :app:lintDebug :app:assembleRelease

# Run Firestore zero-trust security rules suite
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

## 3. Monetization Blueprint
- **Free Contributor ($0/mo)**: Unlimited local Room package cache, SAF file sync, 3 cloud projects, AI search & HTML preview.
- **Team Pro ($29/seat)**: Multi-tenant RBAC, automated CVE auto-PRs, shared Kanban boards, 90-day compliance logs.
- **Enterprise Scale (Custom)**: Dedicated VPC peering, SSO/SAML, custom SLAs for millions of concurrent requests."""

        const val DEFAULT_DIAGRAM_JSON = """{"title":"DevForge High-Scale Architecture","nodes":[{"id":"client","label":"Android / PWA Client","layer":"CLIENT","subtitle":"Compose + Room Cache"},{"id":"auth","label":"Zero-Trust Gate","layer":"SECURITY","subtitle":"CredentialMgr + AppCheck"},{"id":"ai","label":"Gemini AI Engine","layer":"COMPUTE","subtitle":"Firebase AI Logic"},{"id":"sync","label":"Cloud Firestore","layer":"DATA","subtitle":"Real-Time Sync"},{"id":"cdn","label":"Package Registries","layer":"EDGE","subtitle":"Maven / npm / GitHub"}],"edges":[{"fromId":"client","toId":"auth","protocol":"TLS 1.3"},{"fromId":"auth","toId":"sync","protocol":"gRPC Stream"},{"fromId":"auth","toId":"ai","protocol":"Attested API"},{"fromId":"client","toId":"cdn","protocol":"HTTPS + SHA256"}]}"""
    }
}
