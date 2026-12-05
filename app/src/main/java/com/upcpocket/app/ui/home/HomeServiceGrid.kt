package com.upcpocket.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.campusReducedReflowFade
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class ServiceGridEntry<T>(val id: String, var value: T, index: Int, columns: Int) {
    var from by mutableIntStateOf(index)
    var to by mutableIntStateOf(index)
    var removing by mutableStateOf(false)
    var entering by mutableStateOf(false)
    val progress = Animatable(1f)
    var job: Job? = null
    var drawnAlpha = 1f
    var drawnX = 0f
    var drawnY = 0f
    var drawnRow = index / columns
    var hasDrawn = false
    var retargeting = false
    var startX = 0f
    var startY = 0f
    var startRow = index / columns
    var startAlpha = 1f
    var exitAlpha = 1f
    var exitX = 0f
    var exitY = 0f
}

private fun <T> serviceGridAlpha(entry: ServiceGridEntry<T>, columns: Int, reduced: Boolean): Float {
    val p = entry.progress.value.coerceIn(0f, 1f)
    return when {
        entry.removing -> entry.exitAlpha * (1f - p / 0.3f).coerceIn(0f, 1f)
        entry.entering -> ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)
        !reduced && entry.retargeting && entry.startRow != entry.to / columns -> {
            if (p < 0.5f) entry.startAlpha * (1f - p * 4f).coerceIn(0f, 1f)
            else ((p - 0.5f) * 4f).coerceIn(0f, 1f)
        }
        !reduced && entry.retargeting -> entry.startAlpha + (1f - entry.startAlpha) * p
        else -> 1f
    }
}

/** A single keyed parent preserves each shortcut when it crosses a row boundary. */
@Composable
internal fun <T> HomeServiceGrid(
    items: List<T>,
    keyOf: (T) -> String,
    content: @Composable (T, Modifier) -> Unit,
) {
    val reduced = rememberCampusReducedMotion()
    val scope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current
    val ids = items.map(keyOf)
    val values = items.associateBy(keyOf)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gridWidth = maxWidth
        val columns = if (gridWidth >= 560.dp) 3 else 2
        val entries = remember {
            mutableStateListOf<ServiceGridEntry<T>>().apply {
                items.forEachIndexed { index, item -> add(ServiceGridEntry(keyOf(item), item, index, columns)) }
            }
        }
        var previousWidth by remember { mutableStateOf(gridWidth) }
        LaunchedEffect(ids, gridWidth, columns, reduced) {
            val widthChanged = previousWidth != gridWidth
            previousWidth = gridWidth
            val oldEntries = entries.toList()
            val updated = ids.mapIndexed { index, id ->
                val existing = oldEntries.firstOrNull { it.id == id }
                val entry = existing ?: ServiceGridEntry(id, values.getValue(id), index, columns)
                entry.value = values.getValue(id)
                val wasRemoving = entry.removing
                val wasEntering = entry.entering
                val oldIndex = entry.to
                val entering = existing == null || wasRemoving
                val moving = existing != null && !wasRemoving && oldIndex != index
                if (reduced || widthChanged) {
                    entry.job?.cancel()
                    entry.progress.snapTo(1f)
                    entry.from = index
                    entry.to = index
                    entry.removing = false
                    entry.entering = false
                    entry.retargeting = false
                } else if (entering || moving) {
                    entry.job?.cancel()
                    entry.retargeting = existing != null && entry.hasDrawn
                    if (entry.retargeting) {
                        entry.startX = entry.drawnX
                        entry.startY = entry.drawnY
                        entry.startRow = entry.drawnRow
                        entry.startAlpha = entry.drawnAlpha
                    }
                    entry.progress.snapTo(0f)
                    entry.from = if (moving) oldIndex else index
                    entry.to = index
                    entry.removing = false
                    entry.entering = (entering || wasEntering) && !entry.retargeting
                    entry.job = scope.launch {
                        delay((index.coerceAtMost(1) * 25).toLong())
                        entry.progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                        entry.entering = false
                        entry.retargeting = false
                        entry.from = entry.to
                    }
                }
                // An unaffected entry keeps its own running job and its original from/to state.
                if (existing == null) entries.add(entry)
                entry
            }
            oldEntries.filter { old -> updated.none { it.id == old.id } }.forEach { entry ->
                if (reduced || widthChanged || !entry.hasDrawn) {
                    entry.job?.cancel()
                    entries.remove(entry)
                } else if (!entry.removing) {
                    entry.job?.cancel()
                    entry.exitAlpha = entry.drawnAlpha
                    entry.exitX = entry.drawnX
                    entry.exitY = entry.drawnY
                    entry.removing = true
                    entry.entering = false
                    entry.from = entry.to
                    entry.progress.snapTo(0f)
                    entry.job = scope.launch {
                        entry.progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                        entries.remove(entry)
                    }
                }
            }
            // Preserve semantic traversal in the current order; outgoing entries are hidden.
            entries.sortWith(compareBy<ServiceGridEntry<T>> { it.removing }.thenBy { it.to })
        }
        val visibleEntryIds = if (reduced) {
            remember(entries.size, values) { entries.filterNot { it.removing }.map { it.id } }
        } else {
            emptyList()
        }
        Layout(
            modifier = Modifier.fillMaxWidth()
                .campusReducedReflowFade(visibleEntryIds, gridWidth),
            content = {
                    entries.forEach { entry ->
                        key(entry.id) {
                            val interactive by remember(entry, columns, reduced) {
                                derivedStateOf { !entry.removing && serviceGridAlpha(entry, columns, reduced) > 0.01f }
                            }
                            val exitGuard = if (!interactive) Modifier
                                .focusProperties { canFocus = false }
                                .onPreviewKeyEvent { true }
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                    }
                                }
                                .clearAndSetSemantics { hideFromAccessibility() } else Modifier
                            content(values[entry.id] ?: entry.value, exitGuard)
                        }
                    }
                },
            ) { measurables, constraints ->
                val gap = 10.dp.roundToPx()
                val width = constraints.maxWidth
                val availableWidth = (width - gap * (columns - 1)).coerceAtLeast(0)
                val baseWidth = availableWidth / columns
                val remainder = availableWidth % columns
                val colWidths = IntArray(columns) { col -> baseWidth + if (col < remainder) 1 else 0 }
                val colLefts = IntArray(columns)
                for (col in 1 until columns) {
                    colLefts[col] = colLefts[col - 1] + colWidths[col - 1] + gap
                }
                val measured = measurables.mapIndexed { index, measurable ->
                    val col = entries[index].to % columns
                    measurable.measure(Constraints.fixedWidth(colWidths[col]))
                }
                val maxIndex = entries.filterNot { it.removing }.maxOfOrNull { it.to } ?: -1
                val rowCount = if (maxIndex < 0) 0 else (maxIndex / columns) + 1
                val heights = IntArray(rowCount)
                entries.forEachIndexed { index, entry ->
                    val row = entry.to / columns
                    if (!entry.removing && row in heights.indices) heights[row] = maxOf(heights[row], measured[index].height)
                }
                val tops = IntArray(rowCount)
                for (row in 1 until rowCount) tops[row] = tops[row - 1] + heights[row - 1] + gap
                val height = if (rowCount == 0) 0 else tops.last() + heights.last()
                layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
                    entries.forEachIndexed { index, entry ->
                        val target = entry.to
                        val targetCol = target % columns
                        val targetRow = target / columns
                        val targetX = colLefts[targetCol]
                        val targetY = tops.getOrElse(targetRow) { 0 }
                        val tileWidth = measured[index].width
                        measured[index].placeRelativeWithLayer(targetX, targetY) {
                            val p = entry.progress.value.coerceIn(0f, 1f)
                            alpha = serviceGridAlpha(entry, columns, reduced)
                            var logicalX = targetX.toFloat()
                            var logicalY = targetY.toFloat()
                            var visibleRow = targetRow
                            if (entry.removing) {
                                logicalX = entry.exitX
                                logicalY = entry.exitY
                                visibleRow = entry.drawnRow
                            } else if (!entry.entering && !reduced && entry.retargeting) {
                                val startX = entry.startX
                                val startY = entry.startY
                                val startRow = entry.startRow
                                if (startRow == targetRow) {
                                    logicalX = startX + (targetX - startX) * p
                                    logicalY = startY + (targetY - startY) * p
                                } else if (p < 0.5f) {
                                    val t = p * 2f
                                    val edge = if (targetRow > startRow) width.toFloat() else -tileWidth.toFloat()
                                    logicalX = startX + (edge - startX) * t
                                    logicalY = startY
                                    visibleRow = startRow
                                } else {
                                    val t = (p - 0.5f) * 2f
                                    val edge = if (targetRow > startRow) -tileWidth.toFloat() else width.toFloat()
                                    logicalX = edge + (targetX - edge) * t
                                }
                            }
                            val dx = logicalX - targetX
                            translationX = if (layoutDirection == LayoutDirection.Rtl) -dx else dx
                            translationY = logicalY - targetY
                            entry.drawnAlpha = alpha
                            entry.drawnX = logicalX
                            entry.drawnY = logicalY
                            entry.drawnRow = visibleRow
                            entry.hasDrawn = true
                        }
                    }
                }
        }
    }
}
