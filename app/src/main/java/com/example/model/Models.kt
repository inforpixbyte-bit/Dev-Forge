package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class TaskColumn(val label: String) {
    BACKLOG("Backlog"),
    IN_PROGRESS("In Progress"),
    AUDIT_QA("Audit & QA"),
    SHIPPED("Shipped");

    companion object {
        fun fromRaw(raw: String): TaskColumn =
            entries.firstOrNull { it.name == raw } ?: BACKLOG
    }
}

enum class TaskPriority(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    CRITICAL("Critical");

    companion object {
        fun fromRaw(raw: String): TaskPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class PlanTier(val label: String, val price: String) {
    FREE_CONTRIBUTOR("Free Contributor", "$0/mo"),
    TEAM_PRO("Team Pro", "$29/seat"),
    ENTERPRISE_SCALE("Enterprise Scale", "Custom");

    companion object {
        fun fromRaw(raw: String): PlanTier =
            entries.firstOrNull { it.name == raw } ?: FREE_CONTRIBUTOR
    }
}

enum class AuditCategory(val label: String) {
    SECURITY("Security"),
    CICD("CI/CD"),
    DEPENDENCY("Dependency"),
    WORKSPACE("Workspace"),
    SYNC("Sync");

    companion object {
        fun fromRaw(raw: String): AuditCategory =
            entries.firstOrNull { it.name == raw } ?: WORKSPACE
    }
}

enum class AuditStatus(val label: String) {
    SUCCESS("Success"),
    WARNING("Warning"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String): AuditStatus =
            entries.firstOrNull { it.name == raw } ?: SUCCESS
    }
}

enum class ChatMode(val label: String) {
    CHAT("Reactive Chat"),
    DEEP_THINK("Deep Think"),
    CODE_AUDIT("Code Audit"),
    DOCS("System Docs");

    companion object {
        fun fromRaw(raw: String): ChatMode =
            entries.firstOrNull { it.name == raw } ?: CHAT
    }
}

@Keep
@IgnoreExtraProperties
data class ProjectDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val stack: String = "Kotlin + Compose",
    val tier: String = "FREE",
    val encryptedSecrets: String? = null,
    val htmlContent: String = "",
    val kotlinContent: String = "",
    val architectureDoc: String = "",
    val diagramNodesJson: String = "[]",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mapOf(
            "userId" to uid,
            "name" to name.take(80).ifBlank { "Untitled Project" },
            "description" to description.take(300),
            "stack" to stack.take(40).ifBlank { "Kotlin + Compose" },
            "tier" to tier.takeIf { it in listOf("FREE", "PRO", "ENTERPRISE") }.orEmpty().ifBlank { "FREE" },
            "encryptedSecrets" to encryptedSecrets?.take(16000),
            "htmlContent" to htmlContent.take(120000),
            "kotlinContent" to kotlinContent.take(120000),
            "architectureDoc" to architectureDoc.take(60000),
            "diagramNodesJson" to diagramNodesJson.take(30000).ifBlank { "[]" },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class RoadmapTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val title: String = "",
    val summary: String = "",
    val columnStatus: String = TaskColumn.BACKLOG.name,
    val priority: String = TaskPriority.MEDIUM.name,
    val assignee: String = "Unassigned",
    val sortOrder: Long = 0L,
    val tagsCsv: String = "",
    val storyPoints: Int = 1,
    val dueDateLabel: String = "",
    val checklistDone: Int = 0,
    val checklistTotal: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedTags(): List<String> =
        tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(6)

    fun toCreateMap(uid: String): Map<String, Any> {
        val safeColumnKey = KanbanColumnConfig.sanitizeColumnKey(columnStatus)
        val safeTotal = checklistTotal.coerceIn(0, 100)
        val safeDone = checklistDone.coerceIn(0, safeTotal)
        return mapOf(
            "userId" to uid,
            "projectId" to projectId.take(128).ifBlank { "default" },
            "title" to title.take(120).ifBlank { "Untitled Task" },
            "summary" to summary.take(500),
            "columnStatus" to safeColumnKey,
            "priority" to TaskPriority.fromRaw(priority).name,
            "assignee" to assignee.take(80),
            "sortOrder" to sortOrder.coerceIn(0L, 100000L),
            "tagsCsv" to tagsCsv.take(200),
            "storyPoints" to storyPoints.coerceIn(0, 100),
            "dueDateLabel" to dueDateLabel.take(40),
            "checklistDone" to safeDone,
            "checklistTotal" to safeTotal,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    companion object {
        fun starterTasks(uid: String, projectId: String = "starter_core_pwa"): List<RoadmapTask> = listOf(
            RoadmapTask(
                id = "starter_task_0",
                userId = uid,
                projectId = projectId,
                title = "Audit build.gradle.kts dependencies",
                summary = "Verify latest stable Jetpack & Firebase BoM versions with CVE check.",
                columnStatus = TaskColumn.BACKLOG.name,
                priority = TaskPriority.HIGH.name,
                assignee = "Security Bot",
                sortOrder = 0L,
                tagsCsv = "security, gradle",
                storyPoints = 3,
                dueDateLabel = "Sprint 14",
                checklistDone = 1,
                checklistTotal = 3
            ),
            RoadmapTask(
                id = "starter_task_1",
                userId = uid,
                projectId = projectId,
                title = "Convert landing template to offline PWA",
                summary = "Inject manifest + service worker and test inside reactive WebView preview.",
                columnStatus = TaskColumn.IN_PROGRESS.name,
                priority = TaskPriority.MEDIUM.name,
                assignee = "Frontend Lead",
                sortOrder = 1L,
                tagsCsv = "pwa, webview",
                storyPoints = 5,
                dueDateLabel = "Sprint 14",
                checklistDone = 2,
                checklistTotal = 4
            ),
            RoadmapTask(
                id = "starter_task_2",
                userId = uid,
                projectId = projectId,
                title = "Enable AES-256-GCM E2EE secret sealing",
                summary = "Seal API & webhook configs in AndroidKeyStore prior to Firestore sync.",
                columnStatus = TaskColumn.AUDIT_QA.name,
                priority = TaskPriority.CRITICAL.name,
                assignee = "Platform Sec",
                sortOrder = 2L,
                tagsCsv = "e2ee, keystore",
                storyPoints = 8,
                dueDateLabel = "Release Gate",
                checklistDone = 3,
                checklistTotal = 3
            )
        )
    }
}

@Keep
@IgnoreExtraProperties
data class KanbanColumnConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val columnKey: String = TaskColumn.BACKLOG.name,
    val title: String = "Backlog",
    val colorHex: Long = 0xFF8B949EL,
    val wipLimit: Int = 0,
    val sortOrder: Int = 0,
    val systemDefault: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "columnKey" to sanitizeColumnKey(columnKey.ifBlank { title }),
        "title" to title.take(40).ifBlank { "Column" },
        "colorHex" to colorHex,
        "wipLimit" to wipLimit.coerceIn(0, 500),
        "sortOrder" to sortOrder.coerceIn(0, 100),
        "systemDefault" to systemDefault,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    companion object {
        val COLUMN_ACCENT_PALETTE: List<Long> = listOf(
            0xFF8B949EL, // Slate
            0xFF58A6FFL, // Electric Blue
            0xFFD29922L, // Amber Warning
            0xFF3FB950L, // Neon Emerald
            0xFFA371F7L, // Violet
            0xFF22D3EEL, // Cyan
            0xFFFB7185L, // Rose
            0xFFF97316L  // Orange
        )

        fun sanitizeColumnKey(raw: String): String {
            val cleaned = raw.uppercase()
                .replace(Regex("[^A-Z0-9]+"), "_")
                .trim('_')
                .take(40)
            return when {
                cleaned.length >= 2 -> cleaned
                cleaned.length == 1 -> "${cleaned}_COL"
                else -> "CUSTOM_COL"
            }
        }

        fun defaultColumns(uid: String = ""): List<KanbanColumnConfig> = listOf(
            KanbanColumnConfig(
                id = "col_backlog",
                userId = uid,
                columnKey = TaskColumn.BACKLOG.name,
                title = "Backlog",
                colorHex = 0xFF8B949EL,
                wipLimit = 0,
                sortOrder = 0,
                systemDefault = true
            ),
            KanbanColumnConfig(
                id = "col_in_progress",
                userId = uid,
                columnKey = TaskColumn.IN_PROGRESS.name,
                title = "In Progress",
                colorHex = 0xFF58A6FFL,
                wipLimit = 4,
                sortOrder = 1,
                systemDefault = true
            ),
            KanbanColumnConfig(
                id = "col_audit_qa",
                userId = uid,
                columnKey = TaskColumn.AUDIT_QA.name,
                title = "Audit & QA",
                colorHex = 0xFFD29922L,
                wipLimit = 3,
                sortOrder = 2,
                systemDefault = true
            ),
            KanbanColumnConfig(
                id = "col_shipped",
                userId = uid,
                columnKey = TaskColumn.SHIPPED.name,
                title = "Done",
                colorHex = 0xFF3FB950L,
                wipLimit = 0,
                sortOrder = 3,
                systemDefault = true
            )
        )
    }
}

@Keep
@IgnoreExtraProperties
data class TenantWorkspace(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val tenantSlug: String = "",
    val planTier: String = PlanTier.FREE_CONTRIBUTOR.name,
    val mfaEnforced: Boolean = true,
    val e2eeEnabled: Boolean = true,
    val memberCount: Long = 1L,
    val roleSummary: String = "Owner: 1",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.take(80).ifBlank { "Personal Workspace" },
        "tenantSlug" to tenantSlug.take(60).ifBlank { "personal" },
        "planTier" to PlanTier.fromRaw(planTier).name,
        "mfaEnforced" to mfaEnforced,
        "e2eeEnabled" to e2eeEnabled,
        "memberCount" to memberCount.coerceIn(1L, 10000L),
        "roleSummary" to roleSummary.take(500),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class AuditLogEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = "",
    val category: String = AuditCategory.WORKSPACE.name,
    val target: String = "",
    val detail: String = "",
    val status: String = AuditStatus.SUCCESS.name,
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "action" to action.take(80).ifBlank { "EVENT" },
        "category" to AuditCategory.fromRaw(category).name,
        "target" to target.take(160).ifBlank { "workspace" },
        "detail" to detail.take(600),
        "status" to AuditStatus.fromRaw(status).name,
        "durationMs" to durationMs.coerceIn(0L, 3600000L),
        "createdAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class SyncChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val senderRole: String = "USER",
    val mode: String = ChatMode.CHAT.name,
    val body: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "projectId" to projectId.take(128).ifBlank { "default" },
        "senderRole" to senderRole.takeIf { it in listOf("USER", "ASSISTANT") }.orEmpty().ifBlank { "USER" },
        "mode" to ChatMode.fromRaw(mode).name,
        "body" to body.take(40000).ifBlank { "..." },
        "createdAt" to FieldValue.serverTimestamp()
    )
}

enum class PackageEcosystem(val label: String) {
    MAVEN("Maven Central"),
    NPM("npm"),
    GITHUB("GitHub"),
    AI("AI Curated")
}

data class PackageArtifact(
    val id: String,
    val ecosystem: PackageEcosystem,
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
)

enum class AuditSeverity { SAFE, UPDATE_AVAILABLE, VULNERABLE }

data class DependencyFinding(
    val coordinate: String,
    val currentVersion: String,
    val latestVersion: String,
    val ecosystem: String,
    val severity: AuditSeverity,
    val note: String
)

data class DependencyAuditReport(
    val summary: String,
    val securityScore: Int,
    val findings: List<DependencyFinding>,
    val updatedConfigText: String
)

data class DiagramNode(
    val id: String,
    val label: String,
    val layer: String, // CLIENT, EDGE, COMPUTE, DATA, SECURITY
    val subtitle: String
)

data class DiagramEdge(
    val fromId: String,
    val toId: String,
    val protocol: String
)

data class SystemDiagramModel(
    val title: String,
    val nodes: List<DiagramNode>,
    val edges: List<DiagramEdge>
)

data class WorkspaceFileItem(
    val id: String,
    val name: String,
    val relativePath: String,
    val content: String,
    val sha256: String,
    val sourceType: String, // LOCAL_SAF or CLOUD_SYNC
    val updatedAtMillis: Long
)

enum class PipelineStageState { IDLE, RUNNING, PASSED, WARNING }

data class PipelineStage(
    val id: String,
    val name: String,
    val command: String,
    val state: PipelineStageState,
    val durationMs: Long,
    val output: String
)

data class TelemetrySample(
    val timestampLabel: String,
    val heapUsedMb: Float,
    val syncLatencyMs: Float,
    val cacheHitRatePct: Float,
    val throughputRps: Float
)
