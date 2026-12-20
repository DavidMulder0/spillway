package com.spillway.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * A vertical reorderable column driven by an explicit drag handle modifier passed to each item.
 * Because dragging begins immediately on the dedicated handle (instead of long-press),
 * scrolling the surrounding editor screen never conflicts with item reordering.
 */
@Composable
fun <T> DragReorderColumn(
    items: List<T>,
    itemKey: (T) -> Any,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    verticalSpacing: Dp = 8.dp,
    itemContent: @Composable (item: T, index: Int, isDragging: Boolean, dragHandleModifier: Modifier) -> Unit
) {
    val currentItems by rememberUpdatedState(items)
    val currentOnMove by rememberUpdatedState(onMove)
    val spacingPx = with(LocalDensity.current) { verticalSpacing.toPx() }

    val itemHeights = remember { mutableStateMapOf<Any, Int>() }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) {
        items.forEachIndexed { index, item ->
            val k = itemKey(item)
            key(k) {
                val isDragging = index == draggingIndex
                val handleModifier = Modifier.pointerInput(k) {
                    detectDragGestures(
                        onDragStart = {
                            val startIdx = currentItems.indexOfFirst { itemKey(it) == k }
                            draggingIndex = startIdx
                            dragOffsetY = 0f
                        },
                        onDragEnd = {
                            draggingIndex = -1
                            dragOffsetY = 0f
                        },
                        onDragCancel = {
                            draggingIndex = -1
                            dragOffsetY = 0f
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val activeIndex = draggingIndex
                            if (activeIndex !in currentItems.indices) return@detectDragGestures

                            dragOffsetY += dragAmount.y

                            // Check swap downward
                            if (dragOffsetY > 0f && activeIndex < currentItems.lastIndex) {
                                val nextKey = itemKey(currentItems[activeIndex + 1])
                                val nextHeight = (itemHeights[nextKey] ?: 120).toFloat()
                                val threshold = (nextHeight + spacingPx) * 0.55f
                                if (dragOffsetY > threshold) {
                                    currentOnMove(activeIndex, activeIndex + 1)
                                    draggingIndex = activeIndex + 1
                                    dragOffsetY -= (nextHeight + spacingPx)
                                }
                            }
                            // Check swap upward
                            else if (dragOffsetY < 0f && activeIndex > 0) {
                                val prevKey = itemKey(currentItems[activeIndex - 1])
                                val prevHeight = (itemHeights[prevKey] ?: 120).toFloat()
                                val threshold = (prevHeight + spacingPx) * 0.55f
                                if (-dragOffsetY > threshold) {
                                    currentOnMove(activeIndex, activeIndex - 1)
                                    draggingIndex = activeIndex - 1
                                    dragOffsetY += (prevHeight + spacingPx)
                                }
                            }
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .zIndex(if (isDragging) 10f else 0f)
                        .onGloballyPositioned { coords ->
                            itemHeights[k] = coords.size.height
                        }
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                            scaleX = if (isDragging) 1.015f else 1f
                            scaleY = if (isDragging) 1.015f else 1f
                            shadowElevation = if (isDragging) 16f else 0f
                        }
                ) {
                    itemContent(item, index, isDragging, handleModifier)
                }
            }
        }
    }
}

@Composable
fun DragHandleIcon(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Box(
        modifier = modifier.size(36.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val stroke = 2.dp.toPx()
            val xStart = size.width * 0.15f
            val xEnd = size.width * 0.85f
            for (fraction in listOf(0.25f, 0.5f, 0.75f)) {
                val y = size.height * fraction
                drawLine(
                    color = tint,
                    start = Offset(xStart, y),
                    end = Offset(xEnd, y),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
