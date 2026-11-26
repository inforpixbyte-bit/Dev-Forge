package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.KanbanColumnConfig
import com.example.model.RoadmapTask
import com.example.model.TaskPriority
import com.example.ui.theme.AmberWarning

@Composable
fun TaskFilterBar(
    searchQuery: String,
    selectedPriority: TaskPriority?,
    totalCount: Int,
    visibleCount: Int,
    totalStoryPoints: Int,
    onSearchChange: (String) -> Unit,
    onPriorityChange: (TaskPriority?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Filter tasks by title, tag, or assignee...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear task filter")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("task_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = "$visibleCount/$totalCount tasks · $totalStoryPoints pts",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            FilterChip(
                selected = selectedPriority == null,
                onClick = { onPriorityChange(null) },
                label = { Text("All") },
                modifier = Modifier.testTag("filter_priority_all")
            )
            TaskPriority.entries.forEach { priority ->
                FilterChip(
                    selected = selectedPriority == priority,
                    onClick = {
                        onPriorityChange(if (selectedPriority == priority) null else priority)
                    },
                    label = { Text(priority.label) },
                    modifier = Modifier.testTag("filter_priority_${priority.name.lowercase()}")
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KanbanTaskCard(
    task: RoadmapTask,
    canMovePrev: Boolean,
    canMoveNext: Boolean,
    isDragging: Boolean,
    onEdit: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDelete: () -> Unit,
    onCyclePriority: (() -> Unit)? = null,
    onAdvanceChecklist: (() -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null
) {
    val priority = TaskPriority.fromRaw(task.priority)
    val prioColor = when (priority) {
        TaskPriority.CRITICAL -> MaterialTheme.colorScheme.error
        TaskPriority.HIGH -> AmberWarning
        TaskPriority.MEDIUM -> MaterialTheme.colorScheme.primary
        TaskPriority.LOW -> MaterialTheme.colorScheme.secondary
    }
    val tags = remember(task.tagsCsv) { task.parsedTags() }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isDragging) 1.5.dp else 1.dp,
                color = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = MaterialTheme.shapes.medium
            )
            .clickable(onClick = onEdit)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Filled.DragIndicator,
                        contentDescription = "Drag to move",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Surface(
                        color = prioColor.copy(alpha = 0.16f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .then(
                                if (onCyclePriority != null) Modifier.clickable(onClick = onCyclePriority)
                                else Modifier
                            )
                            .testTag("task_priority_${task.id}")
                    ) {
                        Text(
                            text = priority.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = prioColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (task.storyPoints > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = "${task.storyPoints} pts",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = task.assignee,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onDuplicate != null) {
                        IconButton(
                            onClick = onDuplicate,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("task_duplicate_${task.id}")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate task", modifier = Modifier.size(15.dp))
                        }
                    }
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("task_edit_${task.id}")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit task", modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("task_delete_${task.id}")
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete task", modifier = Modifier.size(16.dp))
                    }
                }
            }

            Text(task.title, style = MaterialTheme.typography.titleMedium)
            if (task.summary.isNotBlank()) {
                Text(
                    task.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (tags.isNotEmpty() || task.dueDateLabel.isNotBlank() || task.checklistTotal > 0) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tags.forEach { tag ->
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (task.dueDateLabel.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(12.dp))
                                Text(task.dueDateLabel, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (task.checklistTotal > 0) {
                        val checklistCompleted = task.checklistDone >= task.checklistTotal
                        Surface(
                            color = if (checklistCompleted) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .then(
                                    if (onAdvanceChecklist != null) Modifier.clickable(onClick = onAdvanceChecklist)
                                    else Modifier
                                )
                                .testTag("task_checklist_${task.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircleOutline,
                                    contentDescription = "Advance checklist progress",
                                    tint = if (checklistCompleted) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${task.checklistDone}/${task.checklistTotal}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (checklistCompleted) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AssistChip(
                    onClick = onMoveLeft,
                    enabled = canMovePrev,
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    label = { Text("Prev") }
                )
                AssistChip(
                    onClick = onMoveRight,
                    enabled = canMoveNext,
                    trailingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    label = { Text("Next") }
                )
            }
        }
    }
}

@Composable
fun TaskEditorDialog(
    initialTask: RoadmapTask?,
    columns: List<KanbanColumnConfig>,
    defaultColumnKey: String,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        summary: String,
        columnKey: String,
        priority: TaskPriority,
        assignee: String,
        tagsCsv: String,
        points: Int,
        dueDate: String,
        checklistDone: Int,
        checklistTotal: Int
    ) -> Unit
) {
    var title by remember { mutableStateOf(initialTask?.title.orEmpty()) }
    var summary by remember { mutableStateOf(initialTask?.summary.orEmpty()) }
    var assignee by remember { mutableStateOf(initialTask?.assignee ?: "Core Team") }
    var columnKey by remember { mutableStateOf(defaultColumnKey) }
    var priority by remember { mutableStateOf(TaskPriority.fromRaw(initialTask?.priority ?: TaskPriority.MEDIUM.name)) }
    var tagsCsv by remember { mutableStateOf(initialTask?.tagsCsv.orEmpty()) }
    var storyPoints by remember { mutableIntStateOf(initialTask?.storyPoints ?: 3) }
    var dueDateLabel by remember { mutableStateOf(initialTask?.dueDateLabel.orEmpty()) }
    var checklistDone by remember { mutableIntStateOf(initialTask?.checklistDone ?: 0) }
    var checklistTotal by remember { mutableIntStateOf(initialTask?.checklistTotal ?: 0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialTask == null) "Add Roadmap Task" else "Edit Roadmap Task") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_title_input")
                )
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Summary") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = assignee,
                        onValueChange = { assignee = it },
                        label = { Text("Assignee") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = dueDateLabel,
                        onValueChange = { dueDateLabel = it },
                        label = { Text("Sprint / Due") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = tagsCsv,
                    onValueChange = { tagsCsv = it },
                    label = { Text("Tags (comma separated)") },
                    placeholder = { Text("compose, security, pwa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Column", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    columns.forEach { col ->
                        FilterChip(
                            selected = columnKey == col.columnKey,
                            onClick = { columnKey = col.columnKey },
                            label = { Text(col.title) }
                        )
                    }
                }
                Text("Priority", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) }
                        )
                    }
                }
                Text("Story Points", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 5, 8).forEach { pts ->
                        FilterChip(
                            selected = storyPoints == pts,
                            onClick = { storyPoints = pts },
                            label = { Text("$pts") }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Checklist ($checklistDone / $checklistTotal)", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            checklistDone = (checklistDone + 1).coerceAtMost(checklistTotal.coerceAtLeast(1))
                            if (checklistTotal < checklistDone) checklistTotal = checklistDone
                        }) { Text("+Done") }
                        OutlinedButton(onClick = {
                            checklistTotal = (checklistTotal + 1).coerceAtMost(20)
                        }) { Text("+Item") }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        title,
                        summary,
                        columnKey,
                        priority,
                        assignee,
                        tagsCsv,
                        storyPoints,
                        dueDateLabel,
                        checklistDone,
                        checklistTotal
                    )
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_task_button")
            ) {
                Text(if (initialTask == null) "Add Task" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
