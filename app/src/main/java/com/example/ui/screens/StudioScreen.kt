package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schema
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
import androidx.compose.material3.SecondaryScrollableTabRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.ChatMode
import com.example.model.ProjectDoc
import com.example.model.SyncChatMessage
import com.example.model.UiState
import com.example.ui.components.E2eeVaultDialog
import com.example.ui.components.LiveHtmlPreviewPane
import com.example.ui.components.NewProjectDialog
import com.example.ui.components.SystemDiagramCanvas
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.StudioViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    viewModel: StudioViewModel
) {
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val controls by viewModel.controls.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    var subTab by remember { mutableIntStateOf(0) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showVaultDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val exportHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(controls.htmlDraft)
                }
            } catch (_: Exception) {
            }
        }
    }

    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val activeProject = projects.firstOrNull { it.id == controls.selectedProjectId } ?: projects.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        // Project selector + E2EE + Sync Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                projects.forEach { proj ->
                    FilterChip(
                        selected = proj.id == controls.selectedProjectId,
                        onClick = { viewModel.selectProject(proj) },
                        label = { Text(proj.name) }
                    )
                }
                AssistChip(
                    onClick = { showNewProjectDialog = true },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Project") }
                )
            }
            IconButton(
                onClick = { showVaultDialog = true },
                modifier = Modifier.size(48.dp).testTag("e2ee_vault_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "E2EE Secret Vault",
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }

        SecondaryScrollableTabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Code & AI") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Web/PWA Preview") })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("AI Chat & Think") })
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("Docs & Diagram") })
        }

        if (!controls.statusNotice.isNullOrBlank() || !controls.errorMessage.isNullOrBlank()) {
            val isErr = !controls.errorMessage.isNullOrBlank()
            Surface(
                color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = controls.errorMessage ?: controls.statusNotice.orEmpty(),
                        color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(onClick = viewModel::dismissMessages, label = { Text("OK") })
                }
            }
        }

        if (controls.isProcessingAi || controls.isSyncing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        when (subTab) {
            0 -> CodeEditorTab(
                htmlDraft = controls.htmlDraft,
                kotlinDraft = controls.kotlinDraft,
                isBusy = controls.isProcessingAi || controls.isSyncing,
                onHtmlChange = viewModel::updateHtmlDraft,
                onKotlinChange = viewModel::updateKotlinDraft,
                onSyncCloud = viewModel::saveCodeToCloud,
                onAiComplete = viewModel::refactorCodeWithAi
            )

            1 -> WebPwaPreviewTab(
                htmlDraft = controls.htmlDraft,
                isBusy = controls.isProcessingAi,
                onConvertToPwa = {
                    viewModel.convertHtmlToPwa(activeProject?.name ?: "DevForge App")
                },
                onExportPwa = {
                    exportHtmlLauncher.launch("devforge_pwa.html")
                }
            )

            2 -> ReactiveAiChatTab(
                messages = chatMessages,
                streamingReply = controls.streamingReply,
                chatInput = controls.chatInput,
                chatMode = controls.chatMode,
                isSending = controls.isProcessingAi,
                onModeChange = viewModel::setChatMode,
                onInputChange = viewModel::updateChatInput,
                onSend = viewModel::sendAiChat
            )

            else -> DocsAndDiagramTab(
                project = activeProject,
                docsText = controls.docsDraft,
                diagram = controls.diagram,
                isBusy = controls.isProcessingAi,
                onGenerate = {
                    if (activeProject != null) viewModel.generateArchitectureDocs(activeProject)
                }
            )
        }
    }

    if (showNewProjectDialog) {
        NewProjectDialog(
            onDismiss = { showNewProjectDialog = false },
            onCreate = { name, stack, desc ->
                showNewProjectDialog = false
                viewModel.createNewProject(name, stack, desc)
            }
        )
    }

    if (showVaultDialog) {
        E2eeVaultDialog(
            storedCiphertext = activeProject?.encryptedSecrets,
            decryptedPreview = controls.e2eePreviewPlaintext,
            onSealSecret = { secret -> viewModel.sealE2eeSecret(secret) },
            onUnsealSecret = { viewModel.unsealE2eeSecret(activeProject?.encryptedSecrets) },
            onDismiss = { showVaultDialog = false }
        )
    }
}

@Composable
private fun CodeEditorTab(
    htmlDraft: String,
    kotlinDraft: String,
    isBusy: Boolean,
    onHtmlChange: (String) -> Unit,
    onKotlinChange: (String) -> Unit,
    onSyncCloud: () -> Unit,
    onAiComplete: (Boolean, String) -> Unit
) {
    var editingHtml by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = editingHtml,
                onClick = { editingHtml = true },
                leadingIcon = { Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("HTML / Web") }
            )
            FilterChip(
                selected = !editingHtml,
                onClick = { editingHtml = false },
                leadingIcon = { Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Kotlin / Gradle") }
            )
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AssistChip(
                onClick = {
                    onAiComplete(
                        editingHtml,
                        if (editingHtml) "Add a sleek interactive metrics bar and responsive grid"
                        else "Upgrade dependencies to latest stable releases and add KSP annotations"
                    )
                },
                enabled = !isBusy,
                leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("AI Complete") }
            )
            AssistChip(
                onClick = {
                    onAiComplete(
                        editingHtml,
                        "Harden security, sanitize inputs, and improve performance"
                    )
                },
                enabled = !isBusy,
                label = { Text("Security Refactor") }
            )
        }

        OutlinedTextField(
            value = if (editingHtml) htmlDraft else kotlinDraft,
            onValueChange = { if (editingHtml) onHtmlChange(it) else onKotlinChange(it) },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
            minLines = 12,
            maxLines = 18,
            label = { Text(if (editingHtml) "index.html (Reactive Web Source)" else "build.gradle.kts / Main.kt") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_code_editor")
        )

        Button(
            onClick = onSyncCloud,
            enabled = !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("sync_code_cloud_button")
        ) {
            Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Sync Code & Cache Locally")
        }
    }
}

@Composable
private fun WebPwaPreviewTab(
    htmlDraft: String,
    isBusy: Boolean,
    onConvertToPwa: () -> Unit,
    onExportPwa: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onConvertToPwa,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("convert_pwa_button")
            ) {
                Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("HTML -> PWA")
            }
            OutlinedButton(
                onClick = onExportPwa,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("export_html_button")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export HTML")
            }
        }

        LiveHtmlPreviewPane(
            htmlContent = htmlDraft,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun ReactiveAiChatTab(
    messages: List<SyncChatMessage>,
    streamingReply: String?,
    chatInput: String,
    chatMode: ChatMode,
    isSending: Boolean,
    onModeChange: (ChatMode) -> Unit,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChatMode.entries.forEach { mode ->
                FilterChip(
                    selected = chatMode == mode,
                    onClick = { onModeChange(mode) },
                    leadingIcon = if (mode == ChatMode.DEEP_THINK) {
                        { Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(mode.label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && streamingReply == null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Synced AI Studio Assistant", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Ask for deep architectural reasoning, code audits, APK/PWA optimization, or real-time code suggestions. History syncs across your devices via Cloud Firestore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val isUser = msg.senderRole == "USER"
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Surface(
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(0.9f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${if (isUser) "You" else "DevForge AI"} · ${msg.mode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = msg.body,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (streamingReply != null) {
                item(key = "streaming_reply") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(0.92f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "DevForge AI · Streaming...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = streamingReply.ifBlank { "Thinking..." },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = chatInput,
                onValueChange = onInputChange,
                placeholder = { Text("Ask AI (${chatMode.label})...") },
                maxLines = 3,
                modifier = Modifier
                    .weight(1f)
                    .testTag("studio_chat_input")
            )
            IconButton(
                onClick = onSend,
                enabled = !isSending && chatInput.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("studio_chat_send")
            ) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send prompt",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun DocsAndDiagramTab(
    project: ProjectDoc?,
    docsText: String,
    diagram: com.example.model.SystemDiagramModel,
    isBusy: Boolean,
    onGenerate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Button(
            onClick = onGenerate,
            enabled = !isBusy && project != null,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("generate_docs_diagram_button")
        ) {
            Icon(Icons.Filled.Schema, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Generate Architecture Docs & System Diagram")
        }

        SystemDiagramCanvas(diagram = diagram)

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Standardized Engineering Documentation", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = docsText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
