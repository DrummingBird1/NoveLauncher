package com.ailauncher.app.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalConfiguration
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
import com.ailauncher.app.ui.gestures.rememberGridScroll
import com.ailauncher.app.ui.screens.HOME_ROW_HEIGHT_DP

/** Below this height edit mode doesn't hold space open for an empty dock row. */
private const val SHORT_SCREEN_DP = 500

/**
 * One grid page and, below it, the dock that all grid pages share. It works out where a dragged
 * item is over them: [onDrop] gets the place it was let go at, and [cell] whether the item would
 * join another there, in a folder or a stack.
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
    dockModifier: Modifier = Modifier,
    cell: @Composable (item: HomeItem, hideLabel: Boolean, joinTarget: Boolean) -> Unit,
) {
    // v11: up to two dock rows. While editing both are open, so there is somewhere to drop.
    // A short screen (a phone on its side) has no room to spare for an empty one.
    val usedDockRows = layout.dock.maxOfOrNull { it.y + 1 } ?: 0
    val dockRows =
        when {
            !editing -> usedDockRows
            LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP -> usedDockRows.coerceAtLeast(1)
            else -> HomeLayout.DOCK_ROWS
        }
    var gridCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dockCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // As state, since joinTargetId keeps the landing() of the composition it was made in.
    val latestLayout by rememberUpdatedState(layout)
    val latestDockRows by rememberUpdatedState(dockRows)
    val latestRtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)

    /** Where the dragged item would land. Null while it is over another page. */
    fun landing(): Landing? {
        val id = drag.id?.takeIf { drag.isOver(pageId) } ?: return null
        val item = latestLayout.find(id)?.second ?: return null
        val grid = gridCoordinates?.takeIf { it.isAttached } ?: return null
        val dock = dockCoordinates?.takeIf { it.isAttached && latestDockRows > 0 }
        return latestLayout.landing(
            item = item,
            left = drag.topLeft.x,
            top = drag.topLeft.y,
            itemHeight = drag.size.height.toFloat(),
            pageId = pageId,
            page = grid.drawn(latestLayout.rows),
            dock = dock?.drawn(latestDockRows),
            rtl = latestRtl,
        )
    }

    TakeDrops(drag, pageId) { id, onStored ->
        val to = landing()
        if (to == null) onStored() else onDrop(id, to, onStored)
    }

    // The item that would turn into a folder or a stack if the finger lifted now. Asked in the order of drop().
    val joinTargetId by remember(drag, pageId) {
        derivedStateOf {
            val id = drag.id ?: return@derivedStateOf null
            val to = landing() ?: return@derivedStateOf null
            val folder = if (to.squarely) latestLayout.folderTarget(id, to.zone, to.x, to.y) else null
            (folder ?: latestLayout.stackTarget(id, to.zone, to.x, to.y, to.squarely))?.id
        }
    }

    BoxWithConstraints(modifier) {
        // Dock rows are as tall as the grid's, so their icons match, up to the usual row.
        val rowHeight = (maxHeight / (layout.rows + dockRows)).coerceIn(MIN_CELL_HEIGHT, HOME_ROW_HEIGHT_DP.dp)
        Column(Modifier.fillMaxSize()) {
            HomeGrid(
                items = layout.items(pageId),
                columns = layout.columns,
                rows = layout.rows,
                scrollState = scrollState,
                minCellHeight = if (editing) EDITING_MIN_CELL_HEIGHT else MIN_CELL_HEIGHT,
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .testTag("home_grid"),
                onPlaced = { gridCoordinates = it },
            ) { cell(it, appearance.hideHomeLabels, joinTargetId == it.id) }
            if (dockRows > 0) {
                val dockOutline = MaterialTheme.colorScheme.outlineVariant
                HomeGrid(
                    items = layout.dock,
                    columns = layout.columns,
                    rows = dockRows,
                    scrollState = rememberGridScroll(),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(rowHeight * dockRows)
                            .then(dockModifier)
                            .padding(horizontal = 8.dp)
                            .then(if (editing) Modifier.border(1.dp, dockOutline, RoundedCornerShape(16.dp)) else Modifier),
                    onPlaced = { dockCoordinates = it },
                ) { cell(it, appearance.hideDockLabels, joinTargetId == it.id) }
            }
        }
    }
}
