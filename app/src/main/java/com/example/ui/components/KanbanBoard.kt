package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Reusable Kanban board Composable that arranges [KanbanColumn] stages side-by-side with
 * cross-column long-press drag-and-drop, horizontal edge auto-scroll, WIP indicators,
 * and optional external gesture-state hoisting (e.g. from TaskViewModel).
 */
@Composable
fun <T, S> KanbanBoard(
    columns: List<KanbanColumnSpec<S>>,
    tasks: List<T>,
    taskId: (T) -> String,
    taskStatus: (T) -> S,
    selectedStatus: S,
    onSelectStatus: (S) -> Unit,
    onMoveTask: (T, S) -> Unit,
    onReorderTask: (T, Int) -> Unit,
    modifier: Modifier = Modifier,
    onEditColumn: ((KanbanColumnSpec<S>) -> Unit)? = null,
    emptyColumnMessage: (KanbanColumnSpec<S>) -> String = { "All clear in ${it.title}" },
    emptyColumnSubtitle: (KanbanColumnSpec<S>) -> String? = { null },
    onAddTaskInColumn: ((KanbanColumnSpec<S>) -> Unit)? = null,
    externalDraggingTask: T? = null,
    externalHoveredStatus: S? = null,
    externalDragOverlayOrigin: Offset = Offset.Zero,
    externalDragOverlaySize: IntSize = IntSize.Zero,
    onStartDragTask: ((T, Offset, IntSize) -> Unit)? = null,
    onDragTaskDelta: ((Offset, S?) -> Unit)? = null,
    onHoveredColumnChanged: ((S?) -> Unit)? = null,
    onEndDragTask: ((Boolean) -> Unit)? = null,
    cardContent: @Composable (task: T, isDragging: Boolean) -> Unit
) {
    val rowState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val useExternalDragState = onStartDragTask != null && onDragTaskDelta != null && onEndDragTask != null

    var boardOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var rowViewportBounds by remember { mutableStateOf(Rect.Zero) }
    val columnBounds = remember { mutableStateMapOf<S, Rect>() }

    var internalDraggingTask by remember { mutableStateOf<T?>(null) }
    var liveDragOverlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var liveDragOverlaySize by remember { mutableStateOf(IntSize.Zero) }
    var internalTotalDragDelta by remember { mutableStateOf(Offset.Zero) }
    var internalHoveredStatus by remember { mutableStateOf<S?>(null) }

    val draggingTask = if (useExternalDragState) externalDraggingTask else internalDraggingTask
    val dragOverlayOrigin = if (useExternalDragState && externalDraggingTask != null && externalDragOverlayOrigin != Offset.Zero) {
        externalDragOverlayOrigin
    } else {
        liveDragOverlayOrigin
    }
    val dragOverlaySize = if (useExternalDragState && externalDragOverlaySize != IntSize.Zero) {
        externalDragOverlaySize
    } else {
        liveDragOverlaySize
    }
    val hoveredStatus = if (useExternalDragState) externalHoveredStatus else internalHoveredStatus

    fun resolveHoveredStatus(centerX: Float): S? =
        columnBounds.entries.firstOrNull { (_, rect) ->
            centerX >= rect.left && centerX <= rect.right
        }?.key

    LaunchedEffect(hoveredStatus) {
        if (draggingTask != null && hoveredStatus != null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Auto-scroll horizontally when dragging near the left/right edges of the viewport
    LaunchedEffect(draggingTask) {
        val edgeThresholdPx = with(density) { 48.dp.toPx() }
        val maxStepPx = with(density) { 14.dp.toPx() }
        while (isActive && draggingTask != null) {
            val viewport = rowViewportBounds
            if (viewport.width > 0f && liveDragOverlaySize.width > 0) {
                val centerX = boardOriginInRoot.x + liveDragOverlayOrigin.x + liveDragOverlaySize.width / 2f
                val scrollStep = when {
                    centerX > viewport.right - edgeThresholdPx -> {
                        val ratio = ((centerX - (viewport.right - edgeThresholdPx)) / edgeThresholdPx)
                            .coerceIn(0.25f, 1f)
                        maxStepPx * ratio
                    }
                    centerX < viewport.left + edgeThresholdPx -> {
                        val ratio = (((viewport.left + edgeThresholdPx) - centerX) / edgeThresholdPx)
                            .coerceIn(0.25f, 1f)
                        -maxStepPx * ratio
                    }
                    else -> 0f
                }
                if (scrollStep != 0f) {
                    val consumed = rowState.scrollBy(scrollStep)
                    if (consumed != 0f) {
                        val resolved = resolveHoveredStatus(centerX)
                        if (useExternalDragState) {
                            onHoveredColumnChanged?.invoke(resolved)
                        } else {
                            internalHoveredStatus = resolved ?: internalHoveredStatus
                        }
                    }
                }
            }
            delay(16L)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                boardOriginInRoot = coords.positionInRoot()
            }
            .testTag("kanban_board")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Quick column jump chips with live counts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                columns.forEachIndexed { index, col ->
                    val count = tasks.count { taskStatus(it) == col.status }
                    FilterChip(
                        selected = selectedStatus == col.status,
                        onClick = {
                            onSelectStatus(col.status)
                            coroutineScope.launch {
                                rowState.animateScrollToItem(index)
                            }
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(col.accentColor)
                            )
                        },
                        label = { Text("${col.title} ($count)") },
                        modifier = Modifier.testTag("kanban_chip_${col.title.lowercase().replace(" ", "_")}")
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val columnWidth = if (maxWidth >= 680.dp) {
                    ((maxWidth - 32.dp - (12.dp * (columns.size - 1).coerceAtLeast(0))) / columns.size.coerceAtLeast(1))
                        .coerceAtLeast(250.dp)
                } else {
                    (maxWidth * 0.80f).coerceIn(250.dp, 340.dp)
                }

                LazyRow(
                    state = rowState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coords ->
                            rowViewportBounds = coords.boundsInRoot()
                        }
                ) {
                    itemsIndexed(columns, key = { _, col -> col.title }) { _, col ->
                        val colTasks = tasks.filter { taskStatus(it) == col.status }
                        val activeTask = draggingTask
                        val isDropTarget = activeTask != null && hoveredStatus == col.status
                        val isIncomingDropTarget = isDropTarget && taskStatus(activeTask) != col.status

                        KanbanColumn(
                            column = col,
                            tasks = colTasks,
                            taskId = taskId,
                            isDropTarget = isDropTarget,
                            isIncomingDropTarget = isIncomingDropTarget,
                            draggingTaskId = activeTask?.let(taskId),
                            emptyMessage = emptyColumnMessage(col),
                            emptySubtitle = emptyColumnSubtitle(col),
                            onAddTaskInColumn = onAddTaskInColumn?.let { callback -> { callback(col) } },
                            onEditColumn = onEditColumn?.let { callback -> { callback(col) } },
                            onPositioned = { rect -> columnBounds[col.status] = rect },
                            onUnpositioned = { columnBounds.remove(col.status) },
                            onStartDrag = { task, cardRootPos, cardSize ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val localOrigin = cardRootPos - boardOriginInRoot
                                liveDragOverlayOrigin = localOrigin
                                liveDragOverlaySize = cardSize
                                if (useExternalDragState) {
                                    onStartDragTask?.invoke(task, localOrigin, cardSize)
                                } else {
                                    internalDraggingTask = task
                                    internalTotalDragDelta = Offset.Zero
                                    internalHoveredStatus = col.status
                                }
                            },
                            onDragDelta = { delta ->
                                liveDragOverlayOrigin += delta
                                val centerInRoot = boardOriginInRoot + liveDragOverlayOrigin + Offset(
                                    liveDragOverlaySize.width / 2f,
                                    liveDragOverlaySize.height / 2f
                                )
                                val resolved = resolveHoveredStatus(centerInRoot.x)
                                if (useExternalDragState) {
                                    onDragTaskDelta?.invoke(delta, resolved)
                                } else {
                                    internalTotalDragDelta += delta
                                    internalHoveredStatus = resolved ?: internalHoveredStatus
                                }
                            },
                            onEndDrag = { cancelled ->
                                liveDragOverlayOrigin = Offset.Zero
                                liveDragOverlaySize = IntSize.Zero
                                if (useExternalDragState) {
                                    onEndDragTask?.invoke(cancelled)
                                } else {
                                    val releasedTask = internalDraggingTask
                                    val dropStatus = internalHoveredStatus
                                    val deltaY = internalTotalDragDelta.y
                                    internalDraggingTask = null
                                    internalHoveredStatus = null
                                    internalTotalDragDelta = Offset.Zero

                                    if (!cancelled && releasedTask != null) {
                                        if (dropStatus != null && dropStatus != taskStatus(releasedTask)) {
                                            onMoveTask(releasedTask, dropStatus)
                                        } else if (deltaY > 80f) {
                                            onReorderTask(releasedTask, 1)
                                        } else if (deltaY < -80f) {
                                            onReorderTask(releasedTask, -1)
                                        }
                                    }
                                }
                            },
                            cardContent = cardContent,
                            modifier = Modifier
                                .width(columnWidth)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        // Floating drag overlay rendered above all columns so dragged cards are never clipped
        val activeDragTask = draggingTask
        if (activeDragTask != null && dragOverlaySize.width > 0) {
            val widthDp = with(density) { dragOverlaySize.width.toDp() }
            Box(
                modifier = Modifier
                    .zIndex(10f)
                    .offset {
                        IntOffset(
                            dragOverlayOrigin.x.roundToInt(),
                            dragOverlayOrigin.y.roundToInt()
                        )
                    }
                    .width(widthDp)
                    .graphicsLayer {
                        scaleX = 1.03f
                        scaleY = 1.03f
                        rotationZ = 1.2f
                    }
                    .shadow(16.dp, MaterialTheme.shapes.medium)
                    .testTag("kanban_drag_overlay")
            ) {
                cardContent(activeDragTask, true)
            }
        }
    }
}
