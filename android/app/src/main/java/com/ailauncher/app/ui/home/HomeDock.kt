package com.ailauncher.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import com.ailauncher.app.R
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.MAX_DOCK_PAGES
import com.ailauncher.app.domain.home.dockShift
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.dockZones
import com.ailauncher.app.domain.home.shownDockZones
import com.ailauncher.app.domain.home.usedDockRows
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.ui.LocalReduceMotion
import com.ailauncher.app.ui.PageOnScreen
import com.ailauncher.app.ui.gestures.gestureDock
import com.ailauncher.app.ui.gestures.homeEmptySpace
import com.ailauncher.app.ui.gestures.homeGestures
import com.ailauncher.app.ui.gestures.rememberGridScroll
import com.ailauncher.app.ui.screens.HOME_ROW_HEIGHT_DP
import com.ailauncher.app.ui.sideInsets
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** v20: the pages of the dock, and which of them shows. */
@Stable
class DockPages internal constructor(
    internal val pager: PagerState,
    zones: State<List<String>>,
) {
    val zones by zones

    val onScreen: String get() = zones.getOrNull(pager.currentPage) ?: HomeLayout.DOCK
}

@Composable
internal fun rememberDockPages(zones: List<String>): DockPages {
    val latest = rememberUpdatedState(zones)
    val pager = rememberPagerState { latest.value.size }
    return remember(pager) { DockPages(pager, latest) }
}

private val DOTS_HEIGHT = 12.dp

/**
 * v20: up to two dock rows. While editing both are open, so there is somewhere to drop.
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
    val shown by ui.viewModel.shownLayout.collectAsState()
    val layout = shown?.layout
    val editRequested by ui.viewModel.homeEditing.collectAsState()
    val security by ui.viewModel.security.collectAsState()
    val hidden by ui.viewModel.hiddenApps.collectAsState()
    val editing = editRequested && !security.isLayoutLocked
    val context = LocalContext.current
    val zones = remember(layout, editing, hidden) { layout?.shownDockZones(editing) { context.isHidden(it, hidden) }.orEmpty() }
    val dockRows = layout?.let { openDockRows(it, editing) } ?: 0
    val dots = if (dockRows > 0 && zones.size > 1) DOTS_HEIGHT else 0.dp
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
            ((maxHeight - statusBar - navigationBar - dots) / ((layout?.rows ?: 1) + dockRows)).coerceIn(
                MIN_CELL_HEIGHT,
                HOME_ROW_HEIGHT_DP.dp,
            )
        pages(rowHeight * dockRows + dots)
        if (dockRows > 0) {
            LauncherDock(
                ui,
                pager,
                grids,
                zones,
                dockRows,
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(sideInsets())
                    .then(if (bottomInset) Modifier.navigationBarsPadding() else Modifier)
                    .height(rowHeight * dockRows + dots),
            )
        }
    }
}

@Composable
private fun LauncherDock(
    ui: HomeUi,
    pager: PagerState,
    grids: List<Boolean>,
    zones: List<String>,
    rows: Int,
    modifier: Modifier,
) {
    val look = rememberHomeLook(ui.viewModel)
    val layout = look.layout ?: return
    val dock = rememberDockPages(zones)
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    // Home pressed: back to the first page. Not part of the effect, since the request is soon cleared.
    LaunchedEffect(look.homeRequest) {
        val request = look.homeRequest ?: return@LaunchedEffect
        scope.launch { if (request.animate && !reduceMotion) dock.pager.animateScrollToPage(0) else dock.pager.scrollToPage(0) }
    }
    // Another layout: too. Saved, since the page is, and must stay when only the activity is new.
    var shownLayout by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(look.shown?.id) {
        val active = look.shown?.id ?: return@LaunchedEffect
        if (shownLayout != null && shownLayout != active) dock.pager.scrollToPage(0)
        shownLayout = active
    }
    // The page something was moved to can be another than the one that shows. The layout may come a moment later.
    LaunchedEffect(ui.movedToDock, layout) {
        val id = ui.movedToDock ?: return@LaunchedEffect
        val zone = layout.dockZones.firstOrNull { zone -> layout.items(zone).any { it.id == id } } ?: return@LaunchedEffect
        val page = dock.zones.indexOf(zone)
        if (page >= 0) {
            if (reduceMotion) {
                dock.pager.scrollToPage(page)
            } else {
                dock.pager.animateScrollToPage(page)
            }
        }
        ui.movedToDock = null
    }
    // v20: made anew for another layout of a screen, where one item id can mean another thing.
    key(look.shown?.viewKey) {
        HomeDock(
            widest = if (look.shown?.own == true) WIDE_GRID_WIDTH else MAX_GRID_WIDTH,
            layout = layout,
            dock = dock,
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
}

/**
 * The dock, which stays where it is while the pages turn under it and leaves with the last grid
 * page before a list. Behind a list it is kept, or its widgets would be built again at every visit
 * to the apps, but it isn't placed and rests. A swipe sideways on it turns the pages, or with
 * more pages than one in the [dock], those.
 */
@Composable
fun HomeDock(
    layout: HomeLayout,
    dock: DockPages,
    rows: Int,
    appearance: AppearanceSettings,
    editing: Boolean,
    drag: HomeDrag,
    pager: PagerState,
    grids: List<Boolean>,
    modifier: Modifier = Modifier,
    touchModifier: Modifier = Modifier,
    widest: Dp = MAX_GRID_WIDTH,
    cell: @Composable (item: HomeItem, hideLabel: Boolean, joinTarget: Boolean) -> Unit,
) {
    val latestGrids by rememberUpdatedState(grids)
    val shift = remember(pager) { derivedStateOf { dockShift(pager.currentPage + pager.currentPageOffsetFraction, latestGrids) } }
    val shows by remember(shift) { derivedStateOf { shift.value != null } }
    val joinTargetId by rememberJoinTarget(drag, layout, rows)
    val outline = MaterialTheme.colorScheme.outlineVariant
    // Outside PageOnScreen, so the same is done here.
    val owner = rememberLifecycleOwner(maxLifecycle = if (shows) Lifecycle.State.RESUMED else Lifecycle.State.CREATED)
    SideEffect { drag.dock = dock }
    val several = dock.zones.size > 1
    CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        ShiftedBy(shift::value, modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .testTag("home_dock")
                    .then(touchModifier)
                    .scrollable(
                        state = pager,
                        orientation = Orientation.Horizontal,
                        enabled = !several,
                        reverseDirection = ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, Orientation.Horizontal, false),
                        flingBehavior = PagerDefaults.flingBehavior(pager),
                    ),
            ) {
                // A pager for one page too: with another composable around them, widgets would be built again when a second page is added.
                HorizontalPager(
                    state = dock.pager,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    beyondViewportPageCount = MAX_DOCK_PAGES - 1,
                    userScrollEnabled = several,
                    key = { dock.zones.getOrElse(it, ::dockZone) },
                ) { index ->
                    val zone = dock.zones.getOrNull(index) ?: return@HorizontalPager
                    DisposableEffect(drag, zone) { onDispose { drag.grids -= zone } }
                    PageOnScreen(dock.pager, index) {
                        HomeGrid(
                            items = layout.items(zone),
                            columns = layout.columns,
                            rows = rows,
                            scrollState = rememberGridScroll(),
                            // The rows are tall enough, but rounding to pixels can leave a little less, and the dock must not scroll.
                            minCellHeight = 0.dp,
                            widest = widest,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp)
                                    .then(if (editing) Modifier.border(1.dp, outline, RoundedCornerShape(16.dp)) else Modifier),
                            onPlaced = { drag.grids[zone] = it },
                        ) { cell(it, appearance.hideDockLabels, joinTargetId == it.id) }
                    }
                }
                if (several) DockDots(dock.pager.currentPage, dock.zones.size)
            }
        }
    }
}

@Composable
private fun DockDots(
    page: Int,
    count: Int,
) {
    val description = stringResource(R.string.dock_position, page + 1, count)
    Box(
        Modifier.fillMaxWidth().height(DOTS_HEIGHT).clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        // Dark behind the white dots, as in a stack: the wallpaper can be as light as they are.
        Row(
            Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(count) { i ->
                Box(Modifier.size(5.dp).background(Color.White.copy(alpha = if (i == page) 1f else 0.45f), CircleShape))
            }
        }
    }
}

/** [content], moved sideways by [shift] of its width, or not placed at all where that is null. */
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
