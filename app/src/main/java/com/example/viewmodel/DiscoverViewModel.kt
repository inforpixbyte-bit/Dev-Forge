package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStudioRepository
import com.example.data.cloud.FirestoreWorkspaceRepository
import com.example.data.remote.PackageSearchRepository
import com.example.model.AuditCategory
import com.example.model.AuditStatus
import com.example.model.DependencyAuditReport
import com.example.model.PackageArtifact
import com.example.model.PackageEcosystem
import com.example.model.WorkspaceFileItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoverUiState(
    val query: String = "",
    val selectedEcosystem: PackageEcosystem? = null,
    val searchResults: List<PackageArtifact> = emptyList(),
    val isSearching: Boolean = false,
    val fromOfflineCache: Boolean = false,
    val statusBanner: String = "Search Maven Central, npm, GitHub, or ask Gemini AI",
    val auditInputConfig: String = DEFAULT_AUDIT_SAMPLE,
    val auditReport: DependencyAuditReport? = null,
    val isAuditing: Boolean = false,
    val errorMessage: String? = null
) {
    companion object {
        const val DEFAULT_AUDIT_SAMPLE = """// build.gradle.kts / package.json sample
dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("com.squareup.okhttp3:okhttp:4.9.3")
    implementation("com.google.code.gson:gson:2.8.9")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.1")
}"""
    }
}

class DiscoverViewModel(
    private val packageRepo: PackageSearchRepository,
    private val aiRepo: AiStudioRepository,
    private val cloudRepo: FirestoreWorkspaceRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    val cachedPackages: StateFlow<List<PackageArtifact>> = packageRepo.observeCachedPackages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val workspaceFiles: StateFlow<List<WorkspaceFileItem>> = packageRepo.observeWorkspaceFiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        searchRegistry("retrofit")
    }

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
    }

    fun selectEcosystem(eco: PackageEcosystem?) {
        _uiState.update { it.copy(selectedEcosystem = eco) }
        val q = _uiState.value.query.ifBlank { "kotlin" }
        searchRegistry(q)
    }

    fun searchRegistry(explicitQuery: String? = null) {
        val query = (explicitQuery ?: _uiState.value.query).trim().ifBlank { "compose" }
        val filter = _uiState.value.selectedEcosystem
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, errorMessage = null) }
            try {
                val res = packageRepo.searchPackages(query, filter)
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = res.packages,
                        fromOfflineCache = res.fromOfflineCache,
                        statusBanner = res.statusMessage
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = e.localizedMessage ?: "Search failed"
                    )
                }
            }
        }
    }

    fun discoverWithAi() {
        val query = _uiState.value.query.trim().ifBlank { "high-performance offline storage & crypto" }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, errorMessage = null) }
            val result = aiRepo.discoverPackagesWithAi(query)
            result.onSuccess { packages ->
                packageRepo.cacheAiPackages(packages)
                cloudRepo.recordAuditLog(
                    action = "AI_PACKAGE_DISCOVERY",
                    category = AuditCategory.DEPENDENCY,
                    target = query.take(80),
                    detail = "Discovered & cached ${packages.size} OSS libraries via Gemini AI.",
                    status = AuditStatus.SUCCESS
                )
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = packages,
                        fromOfflineCache = false,
                        statusBanner = "Gemini AI curated ${packages.size} verified OSS packages"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = err.localizedMessage ?: "AI package discovery failed"
                    )
                }
            }
        }
    }

    fun togglePin(pkg: PackageArtifact) {
        viewModelScope.launch {
            packageRepo.togglePin(pkg.id, !pkg.pinned)
        }
    }

    fun updateAuditInput(text: String) {
        _uiState.update { it.copy(auditInputConfig = text) }
    }

    fun runDependencyAudit() {
        val config = _uiState.value.auditInputConfig
        if (config.isBlank()) return
        viewModelScope.launch {
            val start = System.currentTimeMillis()
            _uiState.update { it.copy(isAuditing = true, errorMessage = null) }
            val result = aiRepo.auditDependencies(config)
            val elapsed = System.currentTimeMillis() - start
            result.onSuccess { report ->
                cloudRepo.recordAuditLog(
                    action = "DEPENDENCY_AUDIT",
                    category = AuditCategory.DEPENDENCY,
                    target = "${report.findings.size} artifacts",
                    detail = "Security score ${report.securityScore}/100: ${report.summary.take(200)}",
                    status = if (report.securityScore >= 75) AuditStatus.SUCCESS else AuditStatus.WARNING,
                    durationMs = elapsed
                )
                _uiState.update {
                    it.copy(isAuditing = false, auditReport = report)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAuditing = false,
                        errorMessage = err.localizedMessage ?: "Dependency audit failed"
                    )
                }
            }
        }
    }

    fun applyAllVersionUpdates() {
        val report = _uiState.value.auditReport ?: return
        _uiState.update {
            it.copy(
                auditInputConfig = report.updatedConfigText,
                statusBanner = "Applied automated version updates cleanly"
            )
        }
        viewModelScope.launch {
            packageRepo.saveWorkspaceFile(
                name = "updated_dependencies.gradle.kts",
                content = report.updatedConfigText,
                sourceType = "CLOUD_SYNC"
            )
            cloudRepo.recordAuditLog(
                action = "AUTO_VERSION_UPGRADE",
                category = AuditCategory.DEPENDENCY,
                target = "updated_dependencies.gradle.kts",
                detail = "Applied ${report.findings.size} dependency upgrades to local cache.",
                status = AuditStatus.SUCCESS
            )
        }
    }

    fun importFile(uri: Uri) {
        viewModelScope.launch {
            val res = packageRepo.importSafFile(uri)
            res.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        auditInputConfig = file.content,
                        statusBanner = "Imported ${file.name} (SHA-256: ${file.sha256})"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "File import failed") }
            }
        }
    }

    fun importDirectory(treeUri: Uri) {
        viewModelScope.launch {
            val res = packageRepo.importSafDirectory(treeUri)
            res.onSuccess { files ->
                _uiState.update {
                    it.copy(statusBanner = "Indexed ${files.size} files from local/cloud directory into offline cache")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Directory import failed") }
            }
        }
    }

    fun deleteFile(fileId: String) {
        viewModelScope.launch {
            packageRepo.deleteWorkspaceFile(fileId)
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
