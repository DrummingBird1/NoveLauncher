package com.ailauncher.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.ui.gestures.GridScroll
import com.ailauncher.app.ui.widgets.MAX_GRID_WIDTH_DP
import com.ailauncher.app.ui.widgets.WIDE_GRID_WIDTH_DP
import kotlin.math.roundToInt

internal val MAX_GRID_WIDTH = MAX_GRID_WIDTH_DP.dp

/** v20: for a screen's own layout. */
internal val WIDE_GRID_WIDTH = WIDE_GRID_WIDTH_DP.dp

// The shortest cell that still holds an icon over its label. A phone held upright fits ten or
// eleven rows at this, so the grid shrinks its cells rather than start to scroll.
val MIN_CELL_HEIGHT = 52.dp

// While editing, a drag on an item moves it, so a full grid has nowhere to scroll from:
// the cells shrink further instead.
val EDITING_MIN_CELL_HEIGHT = 40.dp
private val SCROLLING_CELL_HEIGHT = 80.dp

/**
 * v20: a fixed [columns] × [rows] grid that draws each item over its cells, mirrored in
 * right-to-left layouts. It fills the space it gets and doesn't scroll, except when cells
 * would get too short to use (landscape on a phone).
 */
@Composable
fun HomeGrid(
    items: List<HomeItem>,
    columns: Int,
    rows: Int,
    scrollState: GridScroll,
    modifier: Modifier = Modifier,
    minCellHeight: Dp = MIN_CELL_HEIGHT,
    onPlaced: (LayoutCoordinates) -> Unit = {},
    editing: Boolean = false,
    travels: (HomeItem) -> Boolean = { false },
    widest: Dp = MAX_GRID_WIDTH,
    content: @Composable (HomeItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val motions = remember { CellMotions(scope) }
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val width = minOf(maxWidth, widest)
        val tooShort = maxHeight / rows < minCellHeight
        SideEffect { scrollState.scrolls = tooShort }
        val height = if (tooShort) Modifier.height(SCROLLING_CELL_HEIGHT * rows) else Modifier.fillMaxHeight()
        // v20: the empty sides of a wide window scroll too. In a full page that is being edited they are
        // the only place to scroll from.
        val scroll = if (tooShort) Modifier.fillMaxWidth().verticalScroll(scrollState.state) else Modifier
        Box(scroll, contentAlignment = Alignment.TopCenter) {
            Layout(
                // The cells themselves, for working out where a dragged item is dropped.
                modifier = Modifier.width(width).then(height).onGloballyPositioned(onPlaced),
                content = {
                    items.forEach { item ->
                        key(item.id) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content(item) }
                        }
                    }
                },
            ) { measurables, constraints ->
                val cellWidth = constraints.maxWidth / columns.toFloat()
                val cellHeight = constraints.maxHeight / rows.toFloat()
                val placeables =
                    measurables.mapIndexed { i, measurable ->
                        measurable.measure(
                            Constraints.fixed(
                                (items[i].spanX * cellWidth).roundToInt(),
                                (items[i].spanY * cellHeight).roundToInt(),
                            ),
                        )
                    }
                val rtl = layoutDirection == LayoutDirection.Rtl
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val size = IntSize(constraints.maxWidth, constraints.maxHeight)
                    val ways = motions.place(items, size, Size(cellWidth, cellHeight), editing, travels)
                    placeables.forEachIndexed { i, placeable ->
                        val x = (items[i].x * cellWidth).roundToInt()
                        val y = (items[i].y * cellHeight).roundToInt()
                        val way = ways[i]
                        if (way == null) {
                            placeable.placeRelative(x, y)
                        } else if (items[i].content is HomeContent.Widget) {
                            // No layer: text in a widget can stay undrawn inside one.
                            val off = way()
                            placeable.placeRelative(x + off.x.roundToInt(), y + off.y.roundToInt())
                        } else {
                            placeable.placeRelativeWithLayer(x, y) {
                                val off = way()
                                // Unlike the position, a translation isn't mirrored.
                                translationX = if (rtl) -off.x else off.x
                                translationY = off.y
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Shrinks content that is taller than its cells (a large clock) instead of cutting it off. */
fun Modifier.scaleDownToFit(): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val scale =
            if (constraints.hasBoundedHeight && placeable.height > constraints.maxHeight) {
                constraints.maxHeight / placeable.height.toFloat()
            } else {
                1f
            }
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height
        layout(placeable.width, height) {
            placeable.placeWithLayer(0, ((height - placeable.height) / 2f).roundToInt()) {
                scaleX = scale
                scaleY = scale
            }
        }
    }

/**
 * v20: a long press on empty space opens the home menu, which a screen reader can't do. To it
 * the page itself, behind the icons, is a button for the menu.
 */
fun Modifier.menuForScreenReader(
    label: String,
    open: () -> Unit,
): Modifier =
    semantics {
        contentDescription = label
        role = Role.Button
        onClick {
            open()
            true
        }
    }
