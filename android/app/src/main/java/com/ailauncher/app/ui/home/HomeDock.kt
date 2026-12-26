package com.ailauncher.app.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.dockShift
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.ui.gestures.gestureDock
import com.ailauncher.app.ui.gestures.homeEmptySpace
import com.ailauncher.app.ui.gestures.homeGestures
import com.ailauncher.app.ui.gestures.rememberGridScroll
import com.ailauncher.app.ui.screens.HOME_ROW_HEIGHT_DP
import kotlin.math.roundToInt

/** Below this height edit mode doesn't hold space open for an empty dock row. */
private const val SHORT_SCREEN_DP = 500

/**
 * v11: up to two dock rows. While editing both are open, so there is somewhere to drop.
 * A short screen (a phone on its side) has no room to spare for an empty one.
 */
@Composable
internal fun openDockRows(
    layout: HomeLayout,
    editing: Boolean,
): Int {
    val used = layout.usedDockRows()
    return when {
        !editing -> used
        LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP -> used.coerceAtLeast(1)
        else -> HomeLayout.DOCK_ROWS
    }
}

/**
 * v20: the launcher's [pages] and, over them, the dock that all grid pages share. There is one
 * dock and not one on each page, since a widget can only be in one place at a time. [pages] gets
 * the height a grid page leaves free for it; [grids] says which of the pager's pages are grids.
 *
 * The gestures are read here, so that two fingers, one of them on the dock, are one gesture.
 */
@Composable
fun PagesWithDock(
    ui: HomeUi,
    pager: PagerState,
    grids: List<Boolean>,
    bottomInset: Boolean,
    onGesture: (HomeGesture, AppInfo?) -> Boolean,
    modifier: Modifier = Modifier,
    pages: @Composable (dockHeight: Dp) -> Unit,
) {
    val layout by ui.viewModel.homeLayout.collectAsState()
    val editRequested by ui.viewModel.homeEditing.collectAsState()
    val security by ui.viewModel.security.collectAsState()
    val dockRows = layout?.let { openDockRows(it, editRequested && !security.isLayoutLocked) } ?: 0
    BoxWithConstraints(
        modifier.homeGestures(
            ui.touch,
            gridScroll = ui::scrollOnScreen,
            blocked = { ui.isBusy() || grids.getOrNull(pager.currentPage) != true },
            onGesture = onGesture,
        ),
    ) {
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navigationBar = if (bottomInset) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
        // Dock rows are as tall as the grid's, so their icons match, up to the usual row.
        val rowHeight =
            ((maxHeight - statusBar - navigationBar) / ((layout?.rows ?: 1) + dockRows)).coerceIn(MIN_CELL_HEIGHT, HOME_ROW_HEIGHT_DP.dp)
        pages(rowHeight * dockRows)
        if (dockRows > 0) {
            LauncherDock(
                ui,
                pager,
                grids,
                dockRows,
                Modifier
                    .align(Alignment.BottomCenter)
                    .then(if (bottomInset) Modifier.navigationBarsPadding() else Modifier)
                    .height(rowHeight * dockRows),
            )
        }
    }
}

@Composable
private fun LauncherDock(
    ui: HomeUi,
    pager: PagerState,
    grids: List<Boolean>,
    rows: Int,
    modifier: Modifier,
) {
    val look = rememberHomeLook(ui.viewModel)
    HomeDock(
        layout = look.layout ?: return,
        rows = rows,
        appearance = look.appearance,
        editing = look.editing,
        drag = ui.drag,
        pager = pager,
        grids = grids,
        modifier = modifier,
        touchModifier = Modifier.homeEmptySpace(ui.touch, blocked = ui::isBusy) { ui.open.menu = true }.gestureDock(ui.touch),
    ) { item, hideLabel, joinTarget -> HomeCell(ui, look, item, HomeLayout.DOCK, hideLabel, joinTarget) { false } }
}

/**
 * The dock, which stays where it is while the pages turn under it and leaves with the last grid
 * page before a list. Behind a list it is kept, or its widgets would be built again at every visit
 * to the apps, but it isn't placed and rests. A swipe sideways on it turns the pages.
 */
@Composable
fun HomeDock(
    layout: HomeLayout,
    rows: Int,
    appearance: AppearanceSettings,
    editing: Boolean,
    drag: HomeDrag,
    pager: PagerState,
    grids: List<Boolean>,
    modifier: Modifier = Modifier,
    touchModifier: Modifier = Modifier,
    cell: @Composable (item: HomeItem, hideLabel: Boolean, joinTarget: Boolean) -> Unit,
) {
    val latestGrids by rememberUpdatedState(grids)
    val shift = remember(pager) { derivedStateOf { dockShift(pager.currentPage + pager.currentPageOffsetFraction, latestGrids) } }
    val shows by remember(shift) { derivedStateOf { shift.value != null } }
    val joinTargetId by rememberJoinTarget(drag, layout, rows)
    val outline = MaterialTheme.colorScheme.outlineVariant
    // Outside PageOnScreen, so the same is done here.
    val owner = rememberLifecycleOwner(maxLifecycle = if (shows) Lifecycle.State.RESUMED else Lifecycle.State.CREATED)
    CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        ShiftedBy(shift::value, modifier.fillMaxWidth()) {
            HomeGrid(
                items = layout.dock,
                columns = layout.columns,
                rows = rows,
                scrollState = rememberGridScroll(),
                modifier =
                    Modifier
                        .testTag("home_dock")
                        .then(touchModifier)
                        .scrollable(
                            state = pager,
                            orientation = Orientation.Horizontal,
                            reverseDirection =
                                ScrollableDefaults.reverseDirection(
                                    LocalLayoutDirection.current,
                                    Orientation.Horizontal,
                                    false,
                                ),
                            flingBehavior = PagerDefaults.flingBehavior(pager),
                        ).padding(horizontal = 8.dp)
                        .then(if (editing) Modifier.border(1.dp, outline, RoundedCornerShape(16.dp)) else Modifier),
                onPlaced = { drag.dock = it },
            ) { cell(it, appearance.hideDockLabels, joinTargetId == it.id) }
        }
    }
}

/**
 * [content], moved sideways by [shift] of its width, or not placed at all where that is null. A layout of
 * its own: with a layout modifier, what isn't placed is still drawn and touched where it last was.
 */
@Composable
private fun ShiftedBy(
    shift: () -> Float?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Layout(content, modifier) { measurables, constraints ->
    val placeable = measurables.single().measure(constraints)
    layout(placeable.width, placeable.height) {
        shift()?.let { placeable.placeRelative((it * placeable.width).roundToInt(), 0) }
    }
}
