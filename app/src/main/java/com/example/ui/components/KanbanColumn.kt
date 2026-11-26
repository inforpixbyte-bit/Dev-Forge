package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoveDown
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.example.R

@Immutable
data class KanbanColumnSpec<S>(
    val status: S,
    val title: String,
    val accentColor: Color,
    val wipLimit: Int = 0
)

/**
 * Reusable KanbanColumn Composable representing a single board stage with WIP limit indicators,
 * drop-target highlights, friendly empty-column illustration & CTA, and long-press drag-and-drop task cards.
 */
@Composable
fun <T, S> KanbanColumn(
    column: KanbanColumnSpec<S>,
    tasks: List<T>,
    taskId: (T) -> String,
    isDropTarget: Boolean,
    isIncomingDropTarget: Boolean,
    draggingTaskId: String?,
    emptyMessage: String,
    onEditColumn: (() -> Unit)?,
    onPositioned: (Rect) -> Unit,
    onUnpositioned: () -> Unit,
    onStartDrag: (T, Offset, IntSize) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onEndDrag: (Boolean) -> Unit,
    cardContent: @Composable (T, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    emptySubtitle: String? = null,
    onAddTaskInColumn: (() -> Unit)? = null
) {
    DisposableEffect(column.status) {
        onDispose { onUnpositioned() }
    }

    val colSlug = column.title.lowercase().replace(" ", "_")
    val isOverWip = column.wipLimit > 0 && tasks.size > column.wipLimit
    val borderColor by animateColorAsState(
        targetValue = when {
            isDropTarget -> column.accentColor
            isOverWip -> MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "kanban_column_border"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isIncomingDropTarget) {
            column.accentColor.copy(alpha = 0.12f)
        } else if (isDropTarget) {
            column.accentColor.copy(alpha = 0.06f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        label = "kanban_column_bg"
    )

    Column(
        modifier = modifier
            .onGloballyPositioned { coords -> onPositioned(coords.boundsInRoot()) }
            .clip(MaterialTheme.shapes.large)
            .background(bgColor)
            .border(
                width = if (isDropTarget) 2.dp else 1.dp,
                color = borderColor,
                shape = MaterialTheme.shapes.large
            )
            .padding(12.dp)
            .testTag("kanban_column_$colSlug")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(column.accentColor)
                )
                Text(
                    text = column.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val countLabel = if (column.wipLimit > 0) "${tasks.size}/${column.wipLimit}" else "${tasks.size}"
                val countBg = if (isOverWip) MaterialTheme.colorScheme.errorContainer else column.accentColor.copy(alpha = 0.16f)
                val countFg = if (isOverWip) MaterialTheme.colorScheme.onErrorContainer else column.accentColor
                Surface(
                    color = countBg,
                    shape = CircleShape
                ) {
                    Text(
                        text = if (isOverWip) "$countLabel WIP!" else countLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = countFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                if (onEditColumn != null) {
                    IconButton(
                        onClick = onEditColumn,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("kanban_edit_column_$colSlug")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = "Customize ${column.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isIncomingDropTarget && tasks.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                color = column.accentColor.copy(alpha = 0.16f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .border(
                        width = 1.dp,
                        color = column.accentColor.copy(alpha = 0.7f),
                        shape = MaterialTheme.shapes.small
                    )
                    .testTag("kanban_drop_banner_$colSlug")
            ) {
                Text(
                    text = "Release to move to ${column.title}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = column.accentColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (tasks.isEmpty()) {
            val emptyBrush = if (isIncomingDropTarget) {
                Brush.verticalGradient(
                    listOf(
                        column.accentColor.copy(alpha = 0.18f),
                        column.accentColor.copy(alpha = 0.06f)
                    )
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        column.accentColor.copy(alpha = 0.08f),
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
                    )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(emptyBrush)
                    .border(
                        width = if (isIncomingDropTarget) 1.5.dp else 1.dp,
                        color = if (isIncomingDropTarget) {
                            column.accentColor
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        },
                        shape = MaterialTheme.shapes.medium
                    )
                    .padding(12.dp)
                    .testTag("kanban_empty_state_$colSlug"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isIncomingDropTarget) {
                        Surface(
                            color = column.accentColor.copy(alpha = 0.2f),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoveDown,
                                contentDescription = "Drop task here",
                                tint = column.accentColor,
                                modifier = Modifier
                                    .padding(14.dp)
                                    .size(28.dp)
                            )
                        }
                        Text(
                            text = "Release to drop into ${column.title}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = column.accentColor,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(width = 120.dp, height = 80.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .border(
                                    width = 1.dp,
                                    color = column.accentColor.copy(alpha = 0.35f),
                                    shape = MaterialTheme.shapes.medium
                                )
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_kanban_empty),
                                contentDescription = stringResource(R.string.kanban_empty_illustration_desc),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .matchParentSize()
                                    .testTag("kanban_empty_illustration_$colSlug")
                            )
                        }
                        Text(
                            text = emptyMessage,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = emptySubtitle ?: stringResource(R.string.kanban_empty_default_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (onAddTaskInColumn != null) {
                            OutlinedButton(
                                onClick = onAddTaskInColumn,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("kanban_empty_add_$colSlug")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(stringResource(R.string.kanban_empty_add_action))
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 64.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(tasks, key = { _, item -> taskId(item) }) { _, item ->
                    val currentId = taskId(item)
                    val isBeingDragged = draggingTaskId == currentId
                    var cardPositionInRoot by remember(currentId) { mutableStateOf(Offset.Zero) }
                    var cardSize by remember(currentId) { mutableStateOf(IntSize.Zero) }
                    val currentItem by rememberUpdatedState(item)
                    val currentOnStartDrag by rememberUpdatedState(onStartDrag)
                    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
                    val currentOnEndDrag by rememberUpdatedState(onEndDrag)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (isBeingDragged) 0.25f else 1f)
                            .onGloballyPositioned { coords ->
                                cardPositionInRoot = coords.positionInRoot()
                                cardSize = coords.size
                            }
                            .pointerInput(currentId, column.status) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        currentOnStartDrag(currentItem, cardPositionInRoot, cardSize)
                                    },
                                    onDragCancel = { currentOnEndDrag(true) },
                                    onDragEnd = { currentOnEndDrag(false) },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        currentOnDragDelta(dragAmount)
                                    }
                                )
                            }
                            .testTag("kanban_card_$currentId")
                    ) {
                        cardContent(item, false)
                    }
                }
            }
        }
    }
}
