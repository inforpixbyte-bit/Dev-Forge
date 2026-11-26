package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStudioRepository
import com.example.data.cloud.FirestoreWorkspaceRepository
import com.example.data.remote.PackageSearchRepository
import com.example.model.AuditCategory
import com.example.model.AuditStatus
import com.example.model.ChatMode
import com.example.model.DiagramEdge
import com.example.model.DiagramNode
import com.example.model.ProjectDoc
import com.example.model.SyncChatMessage
import com.example.model.SystemDiagramModel
import com.example.model.UiState
import com.example.security.CryptoVault
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class StudioControlsState(
    val selectedProjectId: String = "starter_core_pwa",
    val htmlDraft: String = FirestoreWorkspaceRepository.DEFAULT_STARTER_HTML,
    val kotlinDraft: String = FirestoreWorkspaceRepository.DEFAULT_STARTER_KOTLIN,
    val docsDraft: String = FirestoreWorkspaceRepository.DEFAULT_ARCHITECTURE_DOC,
    val diagram: SystemDiagramModel = parseDiagramJson(FirestoreWorkspaceRepository.DEFAULT_DIAGRAM_JSON),
    val chatMode: ChatMode = ChatMode.CHAT,
    val chatInput: String = "",
    val streamingReply: String? = null,
    val isProcessingAi: Boolean = false,
    val isSyncing: Boolean = false,
    val e2eePreviewPlaintext: String = "",
    val statusNotice: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModel(
    private val cloudRepo: FirestoreWorkspaceRepository,
    private val aiRepo: AiStudioRepository,
    private val packageRepo: PackageSearchRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _controls = MutableStateFlow(StudioControlsState())
    val controls: StateFlow<StudioControlsState> = _controls.asStateFlow()

    val projectsState: StateFlow<UiState<List<ProjectDoc>>> = cloudRepo.observeProjects(currentUserId)
        .map<List<ProjectDoc>, UiState<List<ProjectDoc>>> { list ->
            syncDraftsWithActiveProject(list)
            UiState.Success(list)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w("StudioVM", "Error observing projects", root)
            emit(UiState.Error(root.message ?: "Failed to sync projects"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val chatMessages: StateFlow<List<SyncChatMessage>> = _controls
        .map { it.selectedProjectId }
        .flatMapLatest { projectId ->
            if (projectId.isBlank()) flowOf(emptyList())
            else cloudRepo.observeChatMessages(currentUserId, projectId)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private var loadedProjectId: String? = null

    init {
        viewModelScope.launch {
            cloudRepo.ensureStarterWorkspace(currentUserId)
        }
    }

    private fun syncDraftsWithActiveProject(projects: List<ProjectDoc>) {
        if (projects.isEmpty()) return
        val currentId = _controls.value.selectedProjectId
        val active = projects.firstOrNull { it.id == currentId } ?: projects.first()
        if (loadedProjectId != active.id) {
            loadedProjectId = active.id
            _controls.update {
                it.copy(
                    selectedProjectId = active.id,
                    htmlDraft = active.htmlContent,
                    kotlinDraft = active.kotlinContent,
                    docsDraft = active.architectureDoc,
                    diagram = parseDiagramJson(active.diagramNodesJson)
                )
            }
        }
    }

    fun selectProject(project: ProjectDoc) {
        loadedProjectId = project.id
        _controls.update {
            it.copy(
                selectedProjectId = project.id,
                htmlDraft = project.htmlContent,
                kotlinDraft = project.kotlinContent,
                docsDraft = project.architectureDoc,
                diagram = parseDiagramJson(project.diagramNodesJson),
                e2eePreviewPlaintext = ""
            )
        }
    }

    fun createNewProject(name: String, stack: String, description: String) {
        viewModelScope.launch {
            val proj = ProjectDoc(
                userId = currentUserId,
                name = name.ifBlank { "Cloud Service" },
                description = description.ifBlank { "Managed multi-platform workspace" },
                stack = stack.ifBlank { "Kotlin + PWA" },
                tier = "FREE",
                htmlContent = FirestoreWorkspaceRepository.DEFAULT_STARTER_HTML,
                kotlinContent = FirestoreWorkspaceRepository.DEFAULT_STARTER_KOTLIN,
                architectureDoc = FirestoreWorkspaceRepository.DEFAULT_ARCHITECTURE_DOC,
                diagramNodesJson = FirestoreWorkspaceRepository.DEFAULT_DIAGRAM_JSON
            )
            val res = cloudRepo.createProject(proj)
            res.onSuccess { newId ->
                loadedProjectId = null
                _controls.update {
                    it.copy(selectedProjectId = newId, statusNotice = "Project '$name' synced to cloud")
                }
            }.onFailure { err ->
                _controls.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to create project") }
            }
        }
    }

    fun updateHtmlDraft(value: String) {
        _controls.update { it.copy(htmlDraft = value) }
    }

    fun updateKotlinDraft(value: String) {
        _controls.update { it.copy(kotlinDraft = value) }
    }

    fun updateChatInput(value: String) {
        _controls.update { it.copy(chatInput = value) }
    }

    fun setChatMode(mode: ChatMode) {
        _controls.update { it.copy(chatMode = mode) }
    }

    fun saveCodeToCloud() {
        val state = _controls.value
        if (state.selectedProjectId.isBlank()) return
        viewModelScope.launch {
            _controls.update { it.copy(isSyncing = true) }
            val res = cloudRepo.updateProjectCodeAndDocs(
                projectId = state.selectedProjectId,
                htmlContent = state.htmlDraft,
                kotlinContent = state.kotlinDraft,
                architectureDoc = state.docsDraft
            )
            res.onSuccess {
                packageRepo.saveWorkspaceFile("index.html", state.htmlDraft)
                cloudRepo.recordAuditLog(
                    action = "REALTIME_CODE_SYNC",
                    category = AuditCategory.SYNC,
                    target = state.selectedProjectId,
                    detail = "Synced HTML (${state.htmlDraft.length} chars) & Kotlin (${state.kotlinDraft.length} chars)",
                    status = AuditStatus.SUCCESS
                )
                _controls.update { it.copy(isSyncing = false, statusNotice = "Synced to Cloud Firestore & local cache") }
            }.onFailure { err ->
                _controls.update { it.copy(isSyncing = false, errorMessage = err.localizedMessage ?: "Sync failed") }
            }
        }
    }

    fun sendAiChat() {
        val state = _controls.value
        val prompt = state.chatInput.trim()
        if (prompt.isBlank() || state.isProcessingAi) return

        viewModelScope.launch {
            _controls.update {
                it.copy(
                    chatInput = "",
                    isProcessingAi = true,
                    streamingReply = "",
                    errorMessage = null
                )
            }
            cloudRepo.addChatMessage(
                projectId = state.selectedProjectId,
                senderRole = "USER",
                mode = state.chatMode,
                body = prompt
            )
            val contextCode = buildString {
                appendLine("=== HTML/WEB ===")
                appendLine(state.htmlDraft.take(2500))
                appendLine("=== KOTLIN/GRADLE ===")
                appendLine(state.kotlinDraft.take(2500))
            }
            try {
                var finalReply = ""
                aiRepo.streamWorkspaceAssistant(prompt, state.chatMode, contextCode)
                    .collect { partial ->
                        finalReply = partial
                        _controls.update { it.copy(streamingReply = partial) }
                    }
                if (finalReply.isNotBlank()) {
                    cloudRepo.addChatMessage(
                        projectId = state.selectedProjectId,
                        senderRole = "ASSISTANT",
                        mode = state.chatMode,
                        body = finalReply
                    )
                }
                _controls.update { it.copy(isProcessingAi = false, streamingReply = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _controls.update {
                    it.copy(
                        isProcessingAi = false,
                        streamingReply = null,
                        errorMessage = e.localizedMessage ?: "AI request failed"
                    )
                }
            }
        }
    }

    fun refactorCodeWithAi(isHtmlTarget: Boolean, instruction: String) {
        val state = _controls.value
        val source = if (isHtmlTarget) state.htmlDraft else state.kotlinDraft
        viewModelScope.launch {
            _controls.update { it.copy(isProcessingAi = true, errorMessage = null) }
            val res = aiRepo.generateCodeCompletionOrRefactor(source, instruction)
            res.onSuccess { updated ->
                _controls.update {
                    if (isHtmlTarget) it.copy(htmlDraft = updated, isProcessingAi = false, statusNotice = "AI code completion applied to HTML")
                    else it.copy(kotlinDraft = updated, isProcessingAi = false, statusNotice = "AI refactor applied to Kotlin/Gradle")
                }
                saveCodeToCloud()
            }.onFailure { err ->
                _controls.update { it.copy(isProcessingAi = false, errorMessage = err.localizedMessage ?: "Code completion failed") }
            }
        }
    }

    fun convertHtmlToPwa(projectName: String) {
        val state = _controls.value
        viewModelScope.launch {
            _controls.update { it.copy(isProcessingAi = true, errorMessage = null) }
            val res = aiRepo.convertHtmlToPwa(state.htmlDraft, projectName)
            res.onSuccess { pwaHtml ->
                _controls.update {
                    it.copy(
                        htmlDraft = pwaHtml,
                        isProcessingAi = false,
                        statusNotice = "Converted to offline-ready PWA with Service Worker & Manifest"
                    )
                }
                packageRepo.saveWorkspaceFile("pwa_bundle.html", pwaHtml)
                cloudRepo.updateProjectCodeAndDocs(state.selectedProjectId, htmlContent = pwaHtml)
                cloudRepo.recordAuditLog(
                    action = "HTML_TO_PWA_BUILD",
                    category = AuditCategory.CICD,
                    target = projectName,
                    detail = "Generated installable PWA HTML5 bundle (${pwaHtml.length} bytes)",
                    status = AuditStatus.SUCCESS
                )
            }.onFailure { err ->
                _controls.update { it.copy(isProcessingAi = false, errorMessage = err.localizedMessage ?: "PWA conversion failed") }
            }
        }
    }

    fun generateArchitectureDocs(project: ProjectDoc) {
        viewModelScope.launch {
            _controls.update { it.copy(isProcessingAi = true, errorMessage = null) }
            val res = aiRepo.generateArchitectureAndDiagram(
                projectName = project.name,
                stack = project.stack,
                description = project.description
            )
            res.onSuccess { (markdown, diagram) ->
                val serializedDiagram = serializeDiagram(diagram)
                _controls.update {
                    it.copy(
                        docsDraft = markdown,
                        diagram = diagram,
                        isProcessingAi = false,
                        statusNotice = "Generated Architecture Docs & System Diagram"
                    )
                }
                cloudRepo.updateProjectCodeAndDocs(
                    projectId = project.id,
                    architectureDoc = markdown,
                    diagramNodesJson = serializedDiagram
                )
                packageRepo.saveWorkspaceFile("ARCHITECTURE.md", markdown)
            }.onFailure { err ->
                _controls.update { it.copy(isProcessingAi = false, errorMessage = err.localizedMessage ?: "Doc generation failed") }
            }
        }
    }

    fun sealE2eeSecret(secretText: String) {
        val state = _controls.value
        if (secretText.isBlank() || state.selectedProjectId.isBlank()) return
        viewModelScope.launch {
            try {
                val sealed = CryptoVault.encrypt(secretText)
                cloudRepo.updateProjectCodeAndDocs(state.selectedProjectId, encryptedSecrets = sealed)
                cloudRepo.recordAuditLog(
                    action = "E2EE_VAULT_SEAL",
                    category = AuditCategory.SECURITY,
                    target = state.selectedProjectId,
                    detail = "Encrypted workspace secrets via AndroidKeyStore AES-256-GCM",
                    status = AuditStatus.SUCCESS
                )
                _controls.update {
                    it.copy(
                        e2eePreviewPlaintext = secretText,
                        statusNotice = "Encrypted with AES-256-GCM & synced ciphertext"
                    )
                }
            } catch (e: Exception) {
                _controls.update { it.copy(errorMessage = "E2EE encryption failed: ${e.localizedMessage}") }
            }
        }
    }

    fun unsealE2eeSecret(ciphertext: String?) {
        if (ciphertext.isNullOrBlank()) {
            _controls.update { it.copy(statusNotice = "No encrypted secrets stored on this project yet") }
            return
        }
        try {
            val plain = CryptoVault.decrypt(ciphertext)
            _controls.update { it.copy(e2eePreviewPlaintext = plain, statusNotice = "Decrypted locally in Hardware KeyStore") }
        } catch (e: Exception) {
            _controls.update { it.copy(errorMessage = "Decryption failed (device key mismatch or invalid envelope)") }
        }
    }

    fun dismissMessages() {
        _controls.update { it.copy(statusNotice = null, errorMessage = null) }
    }
}

fun parseDiagramJson(raw: String): SystemDiagramModel {
    return try {
        val obj = JSONObject(raw)
        val title = obj.optString("title", "System Architecture")
        val nodesArr = obj.optJSONArray("nodes") ?: JSONArray()
        val edgesArr = obj.optJSONArray("edges") ?: JSONArray()
        val nodes = (0 until nodesArr.length()).map { i ->
            val n = nodesArr.getJSONObject(i)
            DiagramNode(
                id = n.optString("id", "n$i"),
                label = n.optString("label", "Node"),
                layer = n.optString("layer", "COMPUTE"),
                subtitle = n.optString("subtitle", "")
            )
        }
        val edges = (0 until edgesArr.length()).map { i ->
            val e = edgesArr.getJSONObject(i)
            DiagramEdge(
                fromId = e.optString("fromId", ""),
                toId = e.optString("toId", ""),
                protocol = e.optString("protocol", "HTTPS")
            )
        }
        SystemDiagramModel(title, nodes, edges)
    } catch (_: Exception) {
        SystemDiagramModel("System Architecture", emptyList(), emptyList())
    }
}

private fun serializeDiagram(model: SystemDiagramModel): String {
    val root = JSONObject()
    root.put("title", model.title)
    val nodesArr = JSONArray()
    model.nodes.forEach { n ->
        nodesArr.put(
            JSONObject().apply {
                put("id", n.id)
                put("label", n.label)
                put("layer", n.layer)
                put("subtitle", n.subtitle)
            }
        )
    }
    val edgesArr = JSONArray()
    model.edges.forEach { e ->
        edgesArr.put(
            JSONObject().apply {
                put("fromId", e.fromId)
                put("toId", e.toId)
                put("protocol", e.protocol)
            }
        )
    }
    root.put("nodes", nodesArr)
    root.put("edges", edgesArr)
    return root.toString()
}
