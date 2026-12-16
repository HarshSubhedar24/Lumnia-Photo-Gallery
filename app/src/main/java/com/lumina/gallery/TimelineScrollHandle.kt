package com.lumina.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal data class TimelineMonth(val firstIndex: Int, val label: String)

internal fun timelineMonths(groups: Collection<List<Media>>): List<TimelineMonth> = buildList {
    val formatter = DateTimeFormatter.ofPattern("MMM yyyy")
    val zone = ZoneId.systemDefault()
    var index = 0
    var previousMonth: YearMonth? = null
    for (group in groups) {
        val month = YearMonth.from(Instant.ofEpochMilli(group.first().date).atZone(zone))
        if (month != previousMonth) add(TimelineMonth(index, month.format(formatter)))
        previousMonth = month
        index += group.size + 1 // The date header occupies a lazy-grid index too.
    }
}

@Composable
internal fun BoxScope.TimelineScrollHandle(grid: LazyGridState, months: List<TimelineMonth>, lastIndex: Int, onJump: () -> Unit) {
    val canScroll by remember(grid) { derivedStateOf { grid.canScrollBackward || grid.canScrollForward } }
    if (months.isEmpty() || !canScroll || lastIndex <= 0) return

    fun scrollFraction(): Float = when {
        !grid.canScrollBackward -> 0f
        !grid.canScrollForward -> 1f
        else -> grid.firstVisibleItemIndex.toFloat() / lastIndex
    }
    val drag = remember { mutableStateOf<Float?>(null) }
    var dragFraction by drag
    val dragging by remember { derivedStateOf { drag.value != null } }
    val monthIndex by remember(grid, months, lastIndex) {
        derivedStateOf {
            val index = drag.value?.let { (it * lastIndex).roundToInt() } ?: grid.firstVisibleItemIndex
            val match = months.binarySearchBy(index) { it.firstIndex }
            if (match >= 0) match else (-match - 2).coerceAtLeast(0)
        }
    }
    var showMonth by remember { mutableStateOf(false) }
    var monthJump by remember { mutableIntStateOf(0) }
    val scrolling = grid.isScrollInProgress
    LaunchedEffect(scrolling, dragging, monthJump) {
        if (scrolling || dragging || monthJump != 0) showMonth = true
        if (showMonth && !scrolling && !dragging) {
            delay(1100)
            showMonth = false
        }
    }

    BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp)) {
        val travel = with(LocalDensity.current) { (maxHeight - 64.dp).toPx().coerceAtLeast(1f) }
        val month = months[monthIndex]
        val colors = MaterialTheme.colorScheme
        val dragState = rememberDraggableState { delta ->
            val previous = dragFraction ?: scrollFraction()
            val next = (previous + delta / travel).coerceIn(0f, 1f)
            dragFraction = next
            val index = (next * lastIndex).roundToInt()
            if (index != (previous * lastIndex).roundToInt()) grid.requestScrollToItem(index)
        }

        Row(
            Modifier.align(Alignment.TopEnd).offset {
                IntOffset(0, (travel * (dragFraction ?: scrollFraction())).roundToInt())
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showMonth || dragging) {
                Text(
                    month.label,
                    Modifier.background(colors.inverseSurface, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
                    color = colors.inverseOnSurface,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Column(
                Modifier.width(48.dp).clip(CircleShape).background(colors.inverseSurface)
                    .semantics { stateDescription = month.label }
                    .draggable(dragState, Orientation.Vertical,
                        onDragStarted = {
                            onJump()
                            dragFraction = scrollFraction()
                        },
                        onDragStopped = { dragFraction = null })
            ) {
                Box(
                    Modifier.fillMaxWidth().height(32.dp)
                        .clickable(enabled = grid.canScrollBackward, role = Role.Button, onClickLabel = "Scroll up") {
                            onJump()
                            val target = if (grid.firstVisibleItemIndex > month.firstIndex) month.firstIndex
                                else months.getOrNull(monthIndex - 1)?.firstIndex ?: 0
                            monthJump++
                            grid.requestScrollToItem(target)
                        },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.ArrowDropUp, "Scroll up", tint = colors.inverseOnSurface) }
                Box(
                    Modifier.fillMaxWidth().height(32.dp)
                        .clickable(enabled = grid.canScrollForward, role = Role.Button, onClickLabel = "Scroll down") {
                            onJump()
                            monthJump++
                            grid.requestScrollToItem(months.getOrNull(monthIndex + 1)?.firstIndex ?: lastIndex)
                        },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.ArrowDropDown, "Scroll down", tint = colors.inverseOnSurface) }
            }
        }
    }
}
