package com.ailauncher.app.ui.home

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.Landing
import com.ailauncher.app.domain.home.folderTarget
import com.ailauncher.app.domain.home.landing
import com.ailauncher.app.domain.home.stackTarget
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.ui.gestures.GridScroll

/** Below this height (a phone on its side) edit mode doesn't hold space open for an empty dock row. */
internal const val SHORT_SCREEN_DP = 500

/**
 * The grid of one page. While that page is on screen it takes the item that is dropped, also over
 * the dock: [onDrop] gets the place it was let go at, and [cell] whether the item would join
 * another there, in a folder or a stack.
 */
@Composable
fun HomeGrids(
    layout: HomeLayout,
    pageId: String,
    appearance: AppearanceSettings,
    editing: Boolean,
    drag: HomeDrag,
    scrollState: GridScroll,
    onDrop: (id: Long, to: Landing, onStored: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    cell: @Composable (item: HomeItem, hideLabel: Boolean, joinTarget: Boolean) -> Unit,
) {
    val dockRows = openDockRows(layout, editing)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    TakeDrops(drag, pageId) { id, onStored ->
        val to = drag.landing(layout, pageId, dockRows, rtl)
        if (to == null) onStored() else onDrop(id, to, onStored)
    }
    DisposableEffect(drag, pageId) { onDispose { drag.grids -= pageId } }
    val joinTargetId by rememberJoinTarget(drag, layout, dockRows)
    HomeGrid(
        items = layout.items(pageId),
        columns = layout.columns,
        rows = layout.rows,
        scrollState = scrollState,
        minCellHeight = if (editing) EDITING_MIN_CELL_HEIGHT else MIN_CELL_HEIGHT,
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp).testTag("home_grid"),
        onPlaced = { drag.grids[pageId] = it },
    ) { cell(it, appearance.hideHomeLabels, joinTargetId == it.id) }
}

/** Where the dragged item would land on [pageId] or in the dock. Null while it is over another page. */
private fun HomeDrag.landing(
    layout: HomeLayout,
    pageId: String,
    dockRows: Int,
    rtl: Boolean,
): Landing? {
    val item = id?.takeIf { isOver(pageId) }?.let(layout::find)?.second ?: return null
    val page = grids[pageId]?.takeIf { it.isAttached } ?: return null
    val dockGrid = dockGrid?.takeIf { dockRows > 0 }
    return layout.landing(
        item = item,
        left = topLeft.x,
        top = topLeft.y,
        itemHeight = size.height.toFloat(),
        pageId = pageId,
        page = page.drawn(layout.rows),
        dock = dockGrid?.drawn(dockRows),
        rtl = rtl,
        dockZone = dock?.onScreen ?: HomeLayout.DOCK,
    )
}

/**
 * The item that would turn into a folder or a stack if the finger lifted now. Asked in the order of drop().
 */
@Composable
internal fun rememberJoinTarget(
    drag: HomeDrag,
    layout: HomeLayout,
    dockRows: Int,
): State<Long?> {
    // As state, since derivedStateOf keeps what it was made with.
    val latestLayout by rememberUpdatedState(layout)
    val latestDockRows by rememberUpdatedState(dockRows)
    val latestRtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    return remember(drag) {
        derivedStateOf {
            val id = drag.id ?: return@derivedStateOf null
            val page = drag.pageOnScreen() ?: return@derivedStateOf null
            val to = drag.landing(latestLayout, page, latestDockRows, latestRtl) ?: return@derivedStateOf null
            val folder = if (to.squarely) latestLayout.folderTarget(id, to.zone, to.x, to.y) else null
            (folder ?: latestLayout.stackTarget(id, to.zone, to.x, to.y, to.squarely))?.id
        }
    }
}
