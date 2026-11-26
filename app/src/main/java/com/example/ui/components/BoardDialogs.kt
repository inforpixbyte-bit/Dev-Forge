package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.KanbanColumnConfig
import com.example.model.PlanTier
import com.example.model.RoadmapTask

@Composable
fun ColumnManagerDialog(
    columns: List<KanbanColumnConfig>,
    tasks: List<RoadmapTask>,
    onDismiss: () -> Unit,
    onAddColumn: () -> Unit,
    onEditColumn: (KanbanColumnConfig) -> Unit,
    onMoveOrder: (String, Int) -> Unit,
    onDeleteColumn: (String) -> Unit,
    onResetDefaults: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize Columns") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Rename columns, set WIP limits, pick accent colors, or reorder stages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                columns.forEachIndexed { idx, col ->
                    val count = tasks.count {
                        KanbanColumnConfig.sanitizeColumnKey(it.columnStatus) == col.columnKey
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(col.colorHex))
                                )
                                Column {
                                    Text(col.title, style = MaterialTheme.typography.titleSmall)
                                    val wipText = if (col.wipLimit > 0) "WIP ${col.wipLimit}" else "Unlimited"
                                    Text(
                                        "$count tasks · $wipText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onMoveOrder(col.columnKey, -1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move column left", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onMoveOrder(col.columnKey, 1) },
                                    enabled = idx < columns.lastIndex,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move column right", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onEditColumn(col) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Edit column ${col.title}", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteColumn(col.columnKey) },
                                    enabled = columns.size > 1,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete column ${col.title}", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onResetDefaults) {
                        Text("Reset Defaults")
                    }
                    Button(
                        onClick = onAddColumn,
                        modifier = Modifier.testTag("add_custom_column_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Add Column")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun ColumnEditorDialog(
    initialColumn: KanbanColumnConfig?,
    onDismiss: () -> Unit,
    onSave: (title: String, colorHex: Long, wipLimit: Int) -> Unit
) {
    var title by remember { mutableStateOf(initialColumn?.title.orEmpty()) }
    var selectedColor by remember {
        mutableLongStateOf(initialColumn?.colorHex ?: KanbanColumnConfig.COLUMN_ACCENT_PALETTE[4])
    }
    var wipLimit by remember { mutableIntStateOf(initialColumn?.wipLimit ?: 0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialColumn == null) "New Column" else "Customize Column") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Column Title") },
                    placeholder = { Text("e.g., Code Review, Blocked") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("column_title_input")
                )

                Text("Accent Color", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KanbanColumnConfig.COLUMN_ACCENT_PALETTE.forEach { colorHex ->
                        val isSelected = selectedColor == colorHex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(colorHex))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = colorHex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Selected color",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("WIP Limit", style = MaterialTheme.typography.labelMedium)
                        Text(
                            if (wipLimit == 0) "Unlimited tasks" else "Max $wipLimit tasks",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { wipLimit = (wipLimit - 1).coerceAtLeast(0) }
                        ) { Text("-") }
                        OutlinedButton(
                            onClick = { wipLimit = (wipLimit + 1).coerceAtMost(50) }
                        ) { Text("+") }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, selectedColor, wipLimit) },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_column_button")
            ) {
                Text(if (initialColumn == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun MonetizationAndScaleTab(totalTasks: Int) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Platform Monetization & Hyperscale Roadmap", style = MaterialTheme.typography.titleLarge)
        Text(
            "Keep core package search, offline caching, and individual workspaces free forever while scaling team analytics and enterprise compliance.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        PlanTierCard(
            tier = PlanTier.FREE_CONTRIBUTOR,
            highlight = "Individual Contributors",
            bullets = listOf(
                "Unlimited Room offline package cache & SAF file sync",
                "Live Maven Central, npm & GitHub search + SHA-256 checks",
                "HTML/WebView live editor, PWA converter & 3 synced projects",
                "Hardware AndroidKeyStore AES-256-GCM local secret sealing"
            )
        )

        PlanTierCard(
            tier = PlanTier.TEAM_PRO,
            highlight = "Growing Engineering Teams",
            bullets = listOf(
                "Multi-tenant RBAC policies & collaborative real-time Kanban ($totalTasks active tasks)",
                "Automated dependency upgrade PRs & CVE SLA alerts",
                "Deep Think AI architecture & diagram synthesis",
                "90-day immutable compliance & deployment audit retention"
            )
        )

        PlanTierCard(
            tier = PlanTier.ENTERPRISE_SCALE,
            highlight = "Millions of Active Users",
            bullets = listOf(
                "Multi-region edge CDN + sharded Cloud Firestore & Redis L1 cache",
                "Enforced SAML/SSO + hardware MFA + BYOK KMS encryption",
                "Dedicated CI/CD build runners (APK/AAB + Web/PWA)",
                "Real-time OpenTelemetry export & SOC2/ISO2001 audit feeds"
            )
        )
    }
}

@Composable
private fun PlanTierCard(
    tier: PlanTier,
    highlight: String,
    bullets: List<String>
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = if (tier == PlanTier.ENTERPRISE_SCALE) Icons.Filled.RocketLaunch else Icons.Filled.MonetizationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(tier.label, style = MaterialTheme.typography.titleMedium)
                        Text(highlight, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(
                        text = tier.price,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            bullets.forEach { bullet ->
                Text("• $bullet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
