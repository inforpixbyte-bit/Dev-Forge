package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AuditLogEntry
import com.example.model.AuditStatus
import com.example.model.PipelineStage
import com.example.model.PipelineStageState
import com.example.model.PlanTier
import com.example.model.TelemetrySample
import com.example.model.TenantWorkspace
import com.example.model.UiState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.CloudViewModel

@Composable
fun CloudScreen(
    viewModel: CloudViewModel,
    userEmail: String,
    onSignOut: () -> Unit
) {
    val dashboard by viewModel.dashboard.collectAsStateWithLifecycle()
    val workspacesState by viewModel.workspacesState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()

    val workspaces = (workspacesState as? UiState.Success)?.data.orEmpty()
    val activeWorkspace = workspaces.firstOrNull()
    val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Cloud Banner & Session Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(144.dp)
                .clip(MaterialTheme.shapes.large)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_cloud_banner),
                contentDescription = "Cloud Telemetry Dashboard",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.55f)
                            )
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Central Cloud Control", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = userEmail.ifBlank { "Authenticated Google Account" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Multi-Tenant RBAC · CI/CD · Live Telemetry",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_sign_out))
                }
            }
        }

        if (!dashboard.statusMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = dashboard.statusMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Real-Time Telemetry Monitoring
        TelemetryChartCard(samples = dashboard.telemetrySamples)

        // Automated CI/CD Pipeline Runner
        CiCdPipelineCard(
            stages = dashboard.pipelineStages,
            isRunning = dashboard.isPipelineRunning,
            onRunPipeline = viewModel::runCiCdPipeline
        )

        // Multi-Tenant RBAC Access Control
        if (activeWorkspace != null) {
            MultiTenantRbacCard(
                workspace = activeWorkspace,
                onSave = { name, tier, mfa, e2ee, members, roles ->
                    viewModel.updateTenantPolicy(activeWorkspace, name, tier, mfa, e2ee, members, roles)
                }
            )
        }

        // Immutable Compliance Audit Logs
        AuditLogsCard(logs = auditLogs)
    }
}

@Composable
private fun TelemetryChartCard(samples: List<TelemetrySample>) {
    val latest = samples.lastOrNull()
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Live System Telemetry", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = latest?.timestampLabel ?: "--:--:--",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = "JVM Heap",
                    value = "${latest?.heapUsedMb?.toInt() ?: 0} MB",
                    color = primary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Sync Latency",
                    value = "${latest?.syncLatencyMs?.toInt() ?: 0} ms",
                    color = secondary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Cache Hit",
                    value = "${latest?.cacheHitRatePct?.toInt() ?: 0}%",
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(10.dp)
            ) {
                if (samples.size < 2) return@Canvas
                val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                val maxHeap = (samples.maxOf { it.heapUsedMb } * 1.3f).coerceAtLeast(64f)
                val maxLatency = 50f

                val heapPath = Path()
                val latencyPath = Path()

                samples.forEachIndexed { i, s ->
                    val x = i * stepX
                    val yHeap = size.height - (s.heapUsedMb / maxHeap).coerceIn(0f, 1f) * size.height
                    val yLat = size.height - (s.syncLatencyMs / maxLatency).coerceIn(0f, 1f) * size.height
                    if (i == 0) {
                        heapPath.moveTo(x, yHeap)
                        latencyPath.moveTo(x, yLat)
                    } else {
                        heapPath.lineTo(x, yHeap)
                        latencyPath.lineTo(x, yLat)
                    }
                }

                drawPath(heapPath, color = primary, style = Stroke(width = 4f, cap = StrokeCap.Round))
                drawPath(latencyPath, color = secondary, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

                val lastX = (samples.size - 1) * stepX
                val lastYHeap = size.height - (samples.last().heapUsedMb / maxHeap).coerceIn(0f, 1f) * size.height
                drawCircle(color = primary, radius = 6f, center = Offset(lastX, lastYHeap))
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surface)
            .padding(10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun CiCdPipelineCard(
    stages: List<PipelineStage>,
    isRunning: Boolean,
    onRunPipeline: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Automated CI/CD Pipeline", style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = onRunPipeline,
                    enabled = !isRunning,
                    modifier = Modifier.testTag("run_cicd_button")
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isRunning) "Running" else "Run Pipeline")
                }
            }

            stages.forEach { stage ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        when (stage.state) {
                            PipelineStageState.PASSED -> Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            PipelineStageState.RUNNING -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            else -> Icon(
                                Icons.Filled.Sync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(stage.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                stage.command,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        stage.output,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (stage.state == PipelineStageState.PASSED) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiTenantRbacCard(
    workspace: TenantWorkspace,
    onSave: (String, PlanTier, Boolean, Boolean, Long, String) -> Unit
) {
    var name by remember(workspace.id) { mutableStateOf(workspace.name) }
    var tier by remember(workspace.id) { mutableStateOf(PlanTier.fromRaw(workspace.planTier)) }
    var mfa by remember(workspace.id) { mutableStateOf(workspace.mfaEnforced) }
    var e2ee by remember(workspace.id) { mutableStateOf(workspace.e2eeEnabled) }
    var roles by remember(workspace.id) { mutableStateOf(workspace.roleSummary) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Multi-Tenant Access Controls (RBAC)", style = MaterialTheme.typography.titleMedium)
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Tenant Organization") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlanTier.entries.forEach { pt ->
                    FilterChip(
                        selected = tier == pt,
                        onClick = { tier = pt },
                        label = { Text(pt.label) }
                    )
                }
            }

            OutlinedTextField(
                value = roles,
                onValueChange = { roles = it },
                label = { Text("Role Matrix (Owner / Admin / Contributor)") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Enforce Multi-Factor Auth (MFA)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = mfa, onCheckedChange = { mfa = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hardware AES-256-GCM E2EE", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = e2ee, onCheckedChange = { e2ee = it })
            }

            Button(
                onClick = { onSave(name, tier, mfa, e2ee, workspace.memberCount, roles) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_rbac_button")
            ) {
                Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Tenant Policy")
            }
        }
    }
}

@Composable
private fun AuditLogsCard(logs: List<AuditLogEntry>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Compliance & Deployment Audit Logs (${logs.size})", style = MaterialTheme.typography.titleMedium)
            if (logs.isEmpty()) {
                Text(
                    "Audit events appear automatically as you run dependency audits, CI/CD pipelines, and E2EE operations.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                logs.take(12).forEach { log ->
                    val statusColor = when (AuditStatus.fromRaw(log.status)) {
                        AuditStatus.SUCCESS -> MaterialTheme.colorScheme.secondary
                        AuditStatus.WARNING -> AmberWarning
                        AuditStatus.FAILED -> MaterialTheme.colorScheme.error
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
                                text = "${log.category} · ${log.action}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${log.status} (${log.durationMs}ms)",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor
                            )
                        }
                        Text(
                            text = "${log.target}: ${log.detail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
