package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AuditSeverity
import com.example.model.PackageArtifact
import com.example.model.PackageEcosystem
import com.example.model.WorkspaceFileItem
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.DiscoverViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    onOpenFileInStudio: (WorkspaceFileItem) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cachedPackages by viewModel.cachedPackages.collectAsStateWithLifecycle()
    val workspaceFiles by viewModel.workspaceFiles.collectAsStateWithLifecycle()
    var selectedSubTab by remember { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importFile(uri)
    }

    val openDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) viewModel.importDirectory(treeUri)
    }

    val exportConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(uiState.auditInputConfig)
                }
            } catch (_: Exception) {
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SecondaryTabRow(selectedTabIndex = selectedSubTab) {
            Tab(
                selected = selectedSubTab == 0,
                onClick = { selectedSubTab = 0 },
                text = { Text("OSS Finder") },
                modifier = Modifier.testTag("tab_oss_finder")
            )
            Tab(
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                text = { Text("Dep Auditor") },
                modifier = Modifier.testTag("tab_dep_auditor")
            )
            Tab(
                selected = selectedSubTab == 2,
                onClick = { selectedSubTab = 2 },
                text = { Text("Files (${workspaceFiles.size})") },
                modifier = Modifier.testTag("tab_saf_files")
            )
        }

        if (!uiState.errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = uiState.errorMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(onClick = { viewModel.clearError() }, label = { Text("Dismiss") })
                }
            }
        }

        when (selectedSubTab) {
            0 -> PackageFinderTab(
                query = uiState.query,
                selectedEcosystem = uiState.selectedEcosystem,
                results = uiState.searchResults,
                cachedPackages = cachedPackages,
                isSearching = uiState.isSearching,
                fromOfflineCache = uiState.fromOfflineCache,
                statusBanner = uiState.statusBanner,
                onQueryChange = viewModel::updateQuery,
                onSearch = { viewModel.searchRegistry() },
                onAiSearch = viewModel::discoverWithAi,
                onSelectEcosystem = viewModel::selectEcosystem,
                onTogglePin = viewModel::togglePin,
                onCopyCoord = { text ->
                    clipboard.setText(AnnotatedString(text))
                }
            )

            1 -> DependencyAuditorTab(
                configText = uiState.auditInputConfig,
                isAuditing = uiState.isAuditing,
                report = uiState.auditReport,
                onConfigChange = viewModel::updateAuditInput,
                onRunAudit = viewModel::runDependencyAudit,
                onApplyAll = viewModel::applyAllVersionUpdates,
                onImportConfig = { openFileLauncher.launch(arrayOf("*/*")) },
                onExportConfig = { exportConfigLauncher.launch("dependencies.gradle.kts") }
            )

            else -> SafFilesTab(
                files = workspaceFiles,
                onPickFile = { openFileLauncher.launch(arrayOf("*/*")) },
                onPickDirectory = { openDirLauncher.launch(null) },
                onOpenFile = onOpenFileInStudio,
                onDeleteFile = viewModel::deleteFile
            )
        }
    }
}

@Composable
private fun PackageFinderTab(
    query: String,
    selectedEcosystem: PackageEcosystem?,
    results: List<PackageArtifact>,
    cachedPackages: List<PackageArtifact>,
    isSearching: Boolean,
    fromOfflineCache: Boolean,
    statusBanner: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onAiSearch: () -> Unit,
    onSelectEcosystem: (PackageEcosystem?) -> Unit,
    onTogglePin: (PackageArtifact) -> Unit,
    onCopyCoord: (String) -> Unit
) {
    var showOfflineVault by remember { mutableStateOf(false) }
    val displayList = if (showOfflineVault) cachedPackages else results

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("package_search_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSearch,
                    enabled = !isSearching,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("search_registries_button")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Live Search")
                }
                OutlinedButton(
                    onClick = onAiSearch,
                    enabled = !isSearching,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ai_package_search_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AI Find")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !showOfflineVault && selectedEcosystem == null,
                    onClick = {
                        showOfflineVault = false
                        onSelectEcosystem(null)
                    },
                    label = { Text("All Registries") }
                )
                PackageEcosystem.entries.filter { it != PackageEcosystem.AI }.forEach { eco ->
                    FilterChip(
                        selected = !showOfflineVault && selectedEcosystem == eco,
                        onClick = {
                            showOfflineVault = false
                            onSelectEcosystem(eco)
                        },
                        label = { Text(eco.label) }
                    )
                }
                FilterChip(
                    selected = showOfflineVault,
                    onClick = { showOfflineVault = !showOfflineVault },
                    label = { Text("Offline Cache (${cachedPackages.size})") }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (fromOfflineCache || showOfflineVault) Icons.Filled.CloudOff else Icons.Filled.CloudDone,
                    contentDescription = null,
                    tint = if (fromOfflineCache || showOfflineVault) AmberWarning else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (showOfflineVault) "Showing Room SQLite offline cache (${cachedPackages.size} items)" else statusBanner,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(displayList, key = { it.id }) { pkg ->
                PackageCard(
                    pkg = pkg,
                    onTogglePin = { onTogglePin(pkg) },
                    onCopy = {
                        val snippet = when (pkg.ecosystem) {
                            PackageEcosystem.MAVEN -> """implementation("${pkg.groupOrOwner}:${pkg.name}:${pkg.latestVersion}")"""
                            PackageEcosystem.NPM -> """"${pkg.name}": "^${pkg.latestVersion}""""
                            else -> pkg.downloadUrl
                        }
                        onCopyCoord(snippet)
                    }
                )
            }
        }
    }
}

@Composable
private fun PackageCard(
    pkg: PackageArtifact,
    onTogglePin: () -> Unit,
    onCopy: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = pkg.ecosystem.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "v${pkg.latestVersion}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pkg.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = pkg.groupOrOwner,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (pkg.pinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (pkg.pinned) "Unpin offline" else "Pin offline",
                        tint = if (pkg.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = pkg.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${pkg.license} • SHA256:${pkg.checksumSha256.take(10)} • ${pkg.popularityLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                AssistChip(
                    onClick = onCopy,
                    label = { Text("Copy Dep") }
                )
            }
        }
    }
}

@Composable
private fun DependencyAuditorTab(
    configText: String,
    isAuditing: Boolean,
    report: com.example.model.DependencyAuditReport?,
    onConfigChange: (String) -> Unit,
    onRunAudit: () -> Unit,
    onApplyAll: () -> Unit,
    onImportConfig: () -> Unit,
    onExportConfig: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Dependency Auditor & Auto-Version Updater",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Load build.gradle.kts, package.json, or requirements.txt from storage or edit below to run a security & version upgrade audit.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onImportConfig,
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Load File")
            }
            OutlinedButton(
                onClick = onExportConfig,
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export")
            }
        }

        OutlinedTextField(
            value = configText,
            onValueChange = onConfigChange,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
            minLines = 6,
            maxLines = 12,
            label = { Text("Managed Configuration") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dependency_config_input")
        )

        Button(
            onClick = onRunAudit,
            enabled = !isAuditing,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("run_dependency_audit_button")
        ) {
            if (isAuditing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(8.dp))
                Text("Auditing CVEs & Versions...")
            } else {
                Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Run Comprehensive Audit")
            }
        }

        if (report != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text("Security Score: ${report.securityScore}/100", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = onApplyAll,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier.testTag("apply_version_updates_button")
                        ) {
                            Icon(Icons.Filled.Update, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Apply Updates")
                        }
                    }

                    Text(report.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    report.findings.forEach { finding ->
                        val badgeColor = when (finding.severity) {
                            AuditSeverity.SAFE -> MaterialTheme.colorScheme.secondary
                            AuditSeverity.UPDATE_AVAILABLE -> AmberWarning
                            AuditSeverity.VULNERABLE -> MaterialTheme.colorScheme.error
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = finding.coordinate,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${finding.currentVersion} -> ${finding.latestVersion}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = badgeColor
                                )
                            }
                            Text(
                                text = "[${finding.severity.name}] ${finding.note}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SafFilesTab(
    files: List<WorkspaceFileItem>,
    onPickFile: () -> Unit,
    onPickDirectory: () -> Unit,
    onOpenFile: (WorkspaceFileItem) -> Unit,
    onDeleteFile: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Local & Cloud Storage Sync (SAF)",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Connect local folders or cloud providers (Google Drive, OneDrive) via Android Storage Access Framework without broad storage permissions.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onPickDirectory,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("mount_directory_button")
            ) {
                Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Mount Folder")
            }
            OutlinedButton(
                onClick = onPickFile,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("import_file_button")
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import File")
            }
        }

        if (files.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        Icons.Filled.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("No cached workspace files yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Mount a folder or import a config/HTML file to cache it locally with SHA-256 verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(files, key = { it.id }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${item.sourceType} • SHA256:${item.sha256} • ${item.content.length} chars",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AssistChip(
                                onClick = { onOpenFile(item) },
                                label = { Text("Open") }
                            )
                            IconButton(onClick = { onDeleteFile(item.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete file")
                            }
                        }
                    }
                }
            }
        }
    }
}
