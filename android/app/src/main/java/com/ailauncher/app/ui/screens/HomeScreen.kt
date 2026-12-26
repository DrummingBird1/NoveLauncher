package com.ailauncher.app.ui.screens

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ailauncher.app.R
import com.ailauncher.app.data.update.UpdateChecker
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.Landing
import com.ailauncher.app.domain.home.appsOnHome
import com.ailauncher.app.domain.home.folderTarget
import com.ailauncher.app.domain.home.freeSpot
import com.ailauncher.app.domain.home.hasSearchBlock
import com.ailauncher.app.domain.home.landing
import com.ailauncher.app.domain.home.missingBlocks
import com.ailauncher.app.domain.models.IconShape
import com.ailauncher.app.domain.models.LauncherFont
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.home.AddAppsDialog
import com.ailauncher.app.ui.home.EDITING_MIN_CELL_HEIGHT
import com.ailauncher.app.ui.home.EditBar
import com.ailauncher.app.ui.home.EditableCell
import com.ailauncher.app.ui.home.FolderDialog
import com.ailauncher.app.ui.home.FolderSuggestionsDialog
import com.ailauncher.app.ui.home.FolderTile
import com.ailauncher.app.ui.home.GridSizeDialog
import com.ailauncher.app.ui.home.HOME_LABEL_LINE
import com.ailauncher.app.ui.home.HomeApps
import com.ailauncher.app.ui.home.HomeDrag
import com.ailauncher.app.ui.home.HomeGrid
import com.ailauncher.app.ui.home.HomeWidget
import com.ailauncher.app.ui.home.LayoutsDialog
import com.ailauncher.app.ui.home.MIN_CELL_HEIGHT
import com.ailauncher.app.ui.home.MissingItem
import com.ailauncher.app.ui.home.SearchBlock
import com.ailauncher.app.ui.home.SeenEffect
import com.ailauncher.app.ui.home.ShortcutTile
import com.ailauncher.app.ui.home.TakeDrops
import com.ailauncher.app.ui.home.blocks.LiveBlock
import com.ailauncher.app.ui.home.blocks.calendarApps
import com.ailauncher.app.ui.home.blocks.rememberCalendarPermission
import com.ailauncher.app.ui.home.drawn
import com.ailauncher.app.ui.home.homeIconSize
import com.ailauncher.app.ui.home.label
import com.ailauncher.app.ui.home.menuForScreenReader
import com.ailauncher.app.ui.home.scaleDownToFit
import com.ailauncher.app.ui.home.unlabelled
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.location.DefaultCityNote
import com.ailauncher.app.ui.location.rememberLocationPermission
import com.ailauncher.app.ui.openLink
import com.ailauncher.app.ui.theme.launcherFontFamily
import com.ailauncher.app.ui.widgets.WidgetPickerDialog
import com.ailauncher.app.ui.widgets.WidgetTarget

/** Status bar, dock and navigation bar, to work out how many rows fit. */
private const val RESERVED_HEIGHT_DP = 200
internal const val HOME_ROW_HEIGHT_DP = 80

/** How many grid rows suit this screen, held upright. */
internal fun homeRowsFor(configuration: Configuration): Int =
    (maxOf(configuration.screenHeightDp, configuration.screenWidthDp) - RESERVED_HEIGHT_DP) / HOME_ROW_HEIGHT_DP

/** Below this height edit mode doesn't hold space open for an empty dock row. */
private const val SHORT_SCREEN_DP = 500

private val SUGGESTIONS_TITLE_HEIGHT = 24.dp

/** A suggestion row shorter than this shrinks icons too far, so the block shows fewer rows instead. */
private val MIN_SUGGESTION_ROW = 72.dp

/**
 * v11: one grid page of the launcher (Home, or a page the user added): the stored items
 * over their cells and, below them, the dock that all grid pages share.
 */
@Composable
fun HomeScreen(
    viewModel: LauncherViewModel,
    pageId: String,
    drag: HomeDrag,
    bottomInset: Boolean = true,
    onSwipeUp: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onDoubleTap: (() -> Unit)? = null,
    onOpenSearch: () -> Unit = {},
) {
    val appState by viewModel.appState.collectAsState()
    val hidden by viewModel.hiddenApps.collectAsState()
    val appearance by viewModel.appearance.collectAsState()
    val layout by viewModel.homeLayout.collectAsState()
    val security by viewModel.security.collectAsState()
    val shabbatActive by viewModel.shabbatModeActive.collectAsStateWithLifecycle()
    val jewishDay by viewModel.jewishDay.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsState()
    val currentPage by viewModel.currentPage.collectAsState()
    val context = LocalContext.current
    val homeApps = remember(appState.rankedApps, appState.profiles) { HomeApps(appState.rankedApps, viewModel.profileSerials()) }

    var showClockSettings by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var openFolder by remember { mutableStateOf<Long?>(null) }
    var addingApps by remember { mutableStateOf(false) }
    var addingToFolder by remember { mutableStateOf<Long?>(null) }
    var suggestingFolders by remember { mutableStateOf(false) }
    var sizingGrid by remember { mutableStateOf(false) }
    var choosingLayout by remember { mutableStateOf(false) }
    var pickingWidget by rememberSaveable { mutableStateOf(false) }
    // The unavailable widget the picked one takes the place of.
    var widgetToReplace by rememberSaveable { mutableStateOf<Long?>(null) }
    val editRequested by viewModel.homeEditing.collectAsState()
    val canUndo by viewModel.canUndoHomeEdit.collectAsState()
    val editing = editRequested && !security.isLayoutLocked
    // v11: up to two dock rows, shared by every grid page. While editing both rows
    // are open, so there is somewhere to drop.
    // A short screen (a phone on its side) has no room to spare for an empty one.
    val usedDockRows = layout?.dock?.maxOfOrNull { it.y + 1 } ?: 0
    val dockRows =
        when {
            !editing -> usedDockRows
            LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP -> usedDockRows.coerceAtLeast(1)
            else -> HomeLayout.DOCK_ROWS
        }
    // Set by a widget that took the current gesture to scroll its own list.
    val widgetScrolled = remember { BooleanArray(1) }
    var gridCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dockCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BackHandler(enabled = editing) { viewModel.setHomeEditing(false) }
    var longPressTarget by remember { mutableStateOf<RankedApp?>(null) }

    // v9: honour the SmartControl haptic setting when the long-press menu opens.
    val smartControl by viewModel.smartControl.collectAsState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(longPressTarget, showMenu) {
        if ((longPressTarget != null || showMenu) && smartControl.hapticFeedback) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Home pressed closes whatever is open over the grid.
    val homeRequest = context.findLauncherActivity()?.homeRequest?.value
    LaunchedEffect(homeRequest) {
        if (homeRequest == null) return@LaunchedEffect
        showClockSettings = false
        showMenu = false
        openFolder = null
        addingApps = false
        addingToFolder = null
        suggestingFolders = false
        sizingGrid = false
        choosingLayout = false
        pickingWidget = false
        longPressTarget = null
    }

    val guarded = remember(hidden, security) { GuardedApps(hidden, security) }

    // v20: the calendar is asked for once its block is really on a page (it may not have fitted), and only if it will show events.
    val calendar = rememberCalendarPermission()
    var askForCalendar by remember { mutableStateOf(false) }
    LaunchedEffect(askForCalendar, layout) {
        if (askForCalendar && layout?.missingBlocks()?.contains(HomeBlock.AGENDA) == false) {
            askForCalendar = false
            if (!calendar.blocked && !guarded.hidesEvents(context.calendarApps())) calendar.request()
        }
    }

    // The first launch of 11 builds the grid for this screen's size.
    val configuration = LocalConfiguration.current
    LaunchedEffect(layout == null) {
        if (layout == null) {
            val manager = AppWidgetManager.getInstance(context)
            viewModel.ensureHomeLayout(HomeLayout.DEFAULT_COLUMNS, homeRowsFor(configuration)) { id ->
                manager
                    .getAppWidgetInfo(id)
                    ?.provider
                    ?.flattenToString()
                    .orEmpty()
            }
        }
    }

    @Composable
    fun AppIcon(
        app: RankedApp,
        size: Dp,
        hideLabel: Boolean,
        fromSuggestions: Boolean = false,
        onLaunch: () -> Unit = {},
    ) {
        HomeAppItem(
            rankedApp = app,
            iconSizeDp = size.value.toInt(),
            fontSizeSp = appearance.fontSizeSp,
            iconShape = appearance.iconShape,
            font = appearance.appFont,
            showScore = false,
            compact = true,
            onClick = {
                // v10: a tap here is the "this suggestion was right" signal.
                if (fromSuggestions) viewModel.recordSuggestionTap(app.app.packageName)
                onLaunch()
                launchApp(context, app.app)
            },
            onLongClick = { longPressTarget = app },
            showLabel = !hideLabel,
        )
    }

    val labelHeight =
        with(LocalDensity.current) { (maxOf(appearance.fontSizeSp, appearance.folderFontSizeSp) * HOME_LABEL_LINE).sp.toDp() }

    @Composable
    fun Item(
        item: HomeItem,
        hideLabel: Boolean,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val iconSize = homeIconSize(maxWidth, maxHeight, appearance.iconSizeDp.dp, labelHeight, hideLabel)
            when (val content = item.content) {
                is HomeContent.App -> {
                    val app = homeApps.app(content)
                    if (app != null) {
                        AppIcon(app, iconSize, hideLabel)
                    } else if (editing) {
                        MissingItem()
                    }
                }

                is HomeContent.Folder -> {
                    FolderTile(
                        name = content.name,
                        apps = homeApps.folder(content),
                        iconSize = iconSize,
                        fontSizeSp = appearance.folderFontSizeSp,
                        font = appearance.folderFont,
                        onClick = { openFolder = item.id },
                        onLongClick = { if (!security.isLayoutLocked) viewModel.setHomeEditing(true) },
                        showLabel = !hideLabel,
                    )
                }

                is HomeContent.Widget -> {
                    // The system's word on whose widget this is, not what was stored.
                    val owner =
                        remember(content.widgetId) {
                            AppWidgetManager
                                .getInstance(context)
                                .getAppWidgetInfo(content.widgetId)
                                ?.provider
                                ?.packageName
                        }
                    if (owner != null && (owner in hidden.hiddenPackages || owner in hidden.privateFolderPackages)) {
                        if (editing) MissingItem()
                        return@BoxWithConstraints
                    }
                    HomeWidget(
                        content.widgetId,
                        content.provider,
                        onUnavailable = {
                            if (!security.isLayoutLocked) {
                                widgetToReplace = item.id
                                pickingWidget = true
                            }
                        },
                        onScrollClaimed = { widgetScrolled[0] = true },
                        onLongPress =
                            if (security.isLayoutLocked) {
                                null
                            } else {
                                {
                                    if (smartControl.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.setHomeEditing(true)
                                }
                            },
                    )
                }

                is HomeContent.Shortcut -> {
                    val pkg = content.packageName
                    if (pkg !in hidden.hiddenPackages && pkg !in hidden.privateFolderPackages) {
                        ShortcutTile(
                            pin = content,
                            iconSize = iconSize,
                            fontSizeSp = appearance.fontSizeSp,
                            font = appearance.appFont,
                            onClick = { context.findLauncherActivity()?.launchPinnedShortcut(content) },
                            onLongClick = { if (!security.isLayoutLocked) viewModel.setHomeEditing(true) },
                            showLabel = !hideLabel,
                        )
                    } else if (editing) {
                        MissingItem()
                    }
                }

                is HomeContent.Block -> {
                    when (content.block) {
                        HomeBlock.CLOCK -> {
                            val weather by viewModel.weather.collectAsState()
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth().scaleDownToFit(),
                            ) {
                                ClockHeader(
                                    appearance.clock,
                                    weather,
                                    topPadding = 8.dp,
                                    bottomPadding = 4.dp,
                                    onClick = { showClockSettings = true },
                                )
                                JewishCalendarLines(jewishDay, appearance.jewishCalendar, shabbatActive, appearance.clock)
                            }
                        }

                        HomeBlock.SEARCH -> {
                            SearchBlock(onSearch = onOpenSearch, onMenu = { showMenu = true })
                        }

                        HomeBlock.SUGGESTIONS -> {
                            // v10: Shabbat mode steps social/entertainment/games/shopping aside.
                            val available = maxHeight - SUGGESTIONS_TITLE_HEIGHT
                            val rows = (available / MIN_SUGGESTION_ROW).toInt().coerceIn(1, item.spanY)
                            val suggested =
                                remember(appState.rankedApps, shabbatActive, item.spanX, rows) {
                                    viewModel.homeSuggestions(appState.rankedApps, shabbatActive, item.spanX * rows)
                                }
                            SeenEffect(
                                packages = remember(suggested) { suggested.map { it.app.packageName } },
                                onThisPage = currentPage.id == pageId && !editing,
                                onSeen = viewModel::recordImpressions,
                            )
                            val rowHeight = available / rows
                            val rowIcon = homeIconSize(maxWidth, rowHeight, appearance.iconSizeDp.dp, labelHeight, hideLabel)
                            Column(Modifier.fillMaxSize()) {
                                Text(
                                    stringResource(R.string.recommended_now),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.height(SUGGESTIONS_TITLE_HEIGHT).padding(horizontal = 12.dp),
                                )
                                suggested.chunked(item.spanX).forEach { row ->
                                    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                        row.forEach { app ->
                                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                                AppIcon(app, rowIcon, hideLabel, fromSuggestions = true)
                                            }
                                        }
                                        repeat(item.spanX - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }

                        HomeBlock.BATTERY, HomeBlock.MUSIC, HomeBlock.WEATHER, HomeBlock.AGENDA -> {
                            LiveBlock(
                                block = content.block,
                                use24Hour = appearance.clock.use24Hour,
                                guarded = guarded,
                                homeRequest = homeRequest,
                                onLongClick = if (security.isLayoutLocked) null else ({ viewModel.setHomeEditing(true) }),
                            )
                        }
                    }
                }
            }
        }
    }

    /** Where the dragged item would land. Null while it is over another page. */
    fun landing(): Landing? {
        val id = drag.id?.takeIf { drag.isOver(pageId) } ?: return null
        val current = layout ?: return null
        val item = current.find(id)?.second ?: return null
        val grid = gridCoordinates?.takeIf { it.isAttached } ?: return null
        val dock = dockCoordinates?.takeIf { it.isAttached && dockRows > 0 }
        return current.landing(
            item = item,
            left = drag.topLeft.x,
            top = drag.topLeft.y,
            itemHeight = drag.size.height.toFloat(),
            pageId = pageId,
            page = grid.drawn(current.rows),
            dock = dock?.drawn(dockRows),
            rtl = rtl,
        )
    }

    val newFolderName = stringResource(R.string.folder_default_name)
    TakeDrops(drag, pageId) { id, onStored ->
        val to = landing()
        if (to == null) onStored() else viewModel.dropHomeItem(id, to, newFolderName, onStored)
    }

    // The icon that would turn into a folder if the finger lifted now.
    val currentLayout by rememberUpdatedState(layout)
    val latestLanding by rememberUpdatedState(::landing)
    val folderTargetId by remember {
        derivedStateOf {
            val id = drag.id ?: return@derivedStateOf null
            val to = latestLanding()?.takeIf { it.squarely } ?: return@derivedStateOf null
            currentLayout?.folderTarget(id, to.zone, to.x, to.y)?.id
        }
    }

    /** The name a screen reader gives an item while arranging. */
    @Composable
    fun labelOf(item: HomeItem): String =
        when (val content = item.content) {
            is HomeContent.App -> {
                homeApps
                    .app(content)
                    ?.app
                    ?.label
                    .orEmpty()
            }

            is HomeContent.Folder -> {
                content.name
            }

            is HomeContent.Shortcut -> {
                content.label
            }

            is HomeContent.Widget -> {
                remember(content.widgetId) {
                    AppWidgetManager
                        .getInstance(context)
                        .getAppWidgetInfo(content.widgetId)
                        ?.loadLabel(context.packageManager)
                        .orEmpty()
                }
            }

            is HomeContent.Block -> {
                stringResource(content.block.label)
            }
        }

    @Composable
    fun Cell(
        item: HomeItem,
        hideLabel: Boolean,
    ) {
        val current = layout ?: return
        EditableCell(
            editing = editing,
            item = item,
            drag = drag,
            columns = current.columns,
            rows = current.rows,
            onRemove = { viewModel.removeHomeItem(item.id) },
            onResize = { spanX, spanY, gesture -> viewModel.resizeHomeItem(item.id, spanX, spanY, gesture) },
            label = if (editing) labelOf(item) else "",
            onNudge = { dx, dy -> viewModel.nudgeHomeItem(item.id, dx, dy) },
            folderTarget = folderTargetId == item.id,
        ) { Item(item, hideLabel) }
    }

    // v9.4 FIX: pointerInput must be keyed by something stable; read the latest callbacks
    // through rememberUpdatedState instead of keying on the lambdas.
    val latestOnSwipeUp = rememberUpdatedState(onSwipeUp)
    val latestOnSwipeDown = rememberUpdatedState(onSwipeDown)
    val latestOnDoubleTap = rememberUpdatedState(onDoubleTap)
    val gridScroll = rememberScrollState()
    val latestEditing = rememberUpdatedState(editing)
    val menuLabel = stringResource(R.string.home_menu_title)
    val needsMenuButton = !editing && layout?.hasSearchBlock(pageId) == false
    val hasEmptyCell = layout?.freeSpot(pageId) != null
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .then(if (bottomInset) Modifier.navigationBarsPadding() else Modifier)
            .pointerInput(Unit) {
                // v10: home swipes are read from the raw pointer stream in the Initial
                // pass, without consuming anything, so icons and widgets still work.
                val threshold = 48.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // A grid too tall for the screen scrolls; a swipe only counts from its edge.
                    val atTop = !gridScroll.canScrollBackward
                    val atBottom = !gridScroll.canScrollForward
                    var dx = 0f
                    var dy = 0f
                    var fired = false
                    widgetScrolled[0] = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        dx += change.position.x - change.previousPosition.x
                        dy += change.position.y - change.previousPosition.y
                        if (!latestEditing.value && !fired && !widgetScrolled[0] && kotlin.math.abs(dy) > threshold &&
                            kotlin.math.abs(dy) > 1.5f * kotlin.math.abs(dx)
                        ) {
                            fired = true
                            if (dy > 0 && atTop) {
                                latestOnSwipeDown.value?.invoke()
                            } else if (dy < 0 && atBottom) {
                                latestOnSwipeUp.value?.invoke()
                            }
                        }
                    }
                }
            }.pointerInput(Unit) {
                // Empty space only: icons and blocks consume their own taps first.
                detectTapGestures(
                    onDoubleTap = { if (!latestEditing.value) latestOnDoubleTap.value?.invoke() },
                    onLongPress = { if (!latestEditing.value) showMenu = true },
                )
            }.then(if (needsMenuButton && hasEmptyCell) Modifier.menuForScreenReader(menuLabel) { showMenu = true } else Modifier),
    ) {
        // v10: opt-in update check found a newer release.
        update?.let { info ->
            UpdateBanner(info, onOpen = { context.openLink(info.url) }, onDismiss = { viewModel.dismissUpdate() })
        }

        val current = layout
        // With no search block and no empty cell to long-press, nothing else opens the menu.
        if (needsMenuButton && !hasEmptyCell) {
            IconButton(onClick = { showMenu = true }, modifier = Modifier.align(Alignment.End)) {
                Icon(Icons.Rounded.MoreVert, menuLabel)
            }
        }
        if (editing && current != null) {
            EditBar(
                missingBlocks = current.missingBlocks(),
                canUndo = canUndo,
                onUndo = viewModel::undoHomeEdit,
                onAddApps = { addingApps = true },
                onSuggestFolders = { suggestingFolders = true },
                onAddWidget = {
                    widgetToReplace = null
                    pickingWidget = true
                },
                onAddBlock = {
                    viewModel.addBlock(it, pageId)
                    askForCalendar = it == HomeBlock.AGENDA
                },
                onGridSize = { sizingGrid = true },
                onLayouts = { choosingLayout = true },
                onDone = { viewModel.setHomeEditing(false) },
            )
        }
        if (current == null) {
            Spacer(Modifier.weight(1f))
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Dock rows are as tall as the grid's, so their icons match, up to the usual row.
                val rowHeight = (maxHeight / (current.rows + dockRows)).coerceIn(MIN_CELL_HEIGHT, HOME_ROW_HEIGHT_DP.dp)
                Column(Modifier.fillMaxSize()) {
                    HomeGrid(
                        items = current.items(pageId),
                        columns = current.columns,
                        rows = current.rows,
                        scrollState = gridScroll,
                        minCellHeight = if (editing) EDITING_MIN_CELL_HEIGHT else MIN_CELL_HEIGHT,
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .testTag("home_grid"),
                        onPlaced = { gridCoordinates = it },
                    ) { Cell(it, appearance.hideHomeLabels) }
                    if (dockRows > 0) {
                        val dockOutline = MaterialTheme.colorScheme.outlineVariant
                        HomeGrid(
                            items = current.dock,
                            columns = current.columns,
                            rows = dockRows,
                            scrollState = rememberScrollState(),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(rowHeight * dockRows)
                                    .padding(horizontal = 8.dp)
                                    .then(if (editing) Modifier.border(1.dp, dockOutline, RoundedCornerShape(16.dp)) else Modifier),
                            onPlaced = { dockCoordinates = it },
                        ) { Cell(it, appearance.hideDockLabels) }
                    }
                }
            }
        }
    }

    addingToFolder?.let { folderId ->
        AddAppsDialog(appState.rankedApps, onDismiss = { addingToFolder = null }) { viewModel.addToHomeFolder(folderId, it) }
    }
    if (suggestingFolders) {
        layout?.let { current ->
            FolderSuggestionsDialog(
                apps = appState.rankedApps,
                taken = current.appsOnHome(),
                onDismiss = { suggestingFolders = false },
                onCreate = { viewModel.createHomeFolders(it, pageId) },
            )
        }
    }
    if (addingApps) {
        AddAppsDialog(appState.rankedApps, onDismiss = { addingApps = false }) { viewModel.addAppsToHome(it, pageId) }
    }
    if (pickingWidget) {
        layout?.let { current ->
            WidgetPickerDialog(
                profiles = appState.profiles,
                columns = current.columns,
                rows = current.rows,
                cellHeightDp = HOME_ROW_HEIGHT_DP.toFloat(),
                excluded = hidden.hiddenPackages + hidden.privateFolderPackages,
                onDismiss = { pickingWidget = false },
                onPick = {
                    pickingWidget = false
                    context.findLauncherActivity()?.addWidget(it, WidgetTarget(pageId, widgetToReplace))
                },
            )
        }
    }
    if (sizingGrid) {
        layout?.let { current ->
            GridSizeDialog(current.columns, current.rows, onDismiss = { sizingGrid = false }, onApply = viewModel::setGridSize)
        }
    }

    if (choosingLayout) {
        val layouts by viewModel.homeLayouts.collectAsState()
        layouts?.let { all ->
            LayoutsDialog(
                layouts = all,
                onDismiss = { choosingLayout = false },
                onSwitch = viewModel::openHomeLayout,
                onSaveCopy = viewModel::saveHomeLayoutCopy,
                onRename = viewModel::renameHomeLayout,
                onDelete = viewModel::deleteHomeLayout,
            )
        }
    }

    val folderItem = openFolder?.let { layout?.find(it)?.second }
    // A folder down to one app is an icon again; it must not reopen when it grows back.
    LaunchedEffect(layout != null && folderItem?.content !is HomeContent.Folder) {
        if (layout != null && folderItem?.content !is HomeContent.Folder) openFolder = null
    }
    (folderItem?.content as? HomeContent.Folder)?.let { folder ->
        FolderDialog(
            name = folder.name,
            entries = homeApps.folderEntries(folder),
            editable = !security.isLayoutLocked,
            onRename = { viewModel.renameHomeFolder(folderItem.id, it) },
            onMove = { app, beside -> viewModel.moveInHomeFolder(folderItem.id, app, beside) },
            onTakeOut = { viewModel.removeFromHomeFolder(folderItem.id, it) },
            onAddApps = { addingToFolder = folderItem.id },
            onDismiss = { openFolder = null },
        ) { app ->
            // A cell of the folder's grid is 72dp wide and as tall as it needs.
            val size = homeIconSize(72.dp, Dp.Infinity, minOf(appearance.iconSizeDp, 56).dp, labelHeight, appearance.hideFolderLabels)
            AppIcon(app, size, appearance.hideFolderLabels, onLaunch = { openFolder = null })
        }
    }

    longPressTarget?.let { target ->
        AppActionsSheet(target = target, viewModel = viewModel, onDismiss = { longPressTarget = null })
    }

    if (showMenu) {
        HomeMenu(
            layoutLocked = security.isLayoutLocked,
            onDismiss = { showMenu = false },
            onSearch = onOpenSearch,
            onEdit = { viewModel.setHomeEditing(true) },
            onAddApps = { addingApps = true },
            onAddWidget = {
                widgetToReplace = null
                pickingWidget = true
            },
            onLayouts = { choosingLayout = true },
            onSettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
        )
    }

    // Quick clock settings dialog
    if (showClockSettings) {
        val clock = appearance.clock
        // The weather line sits under the clock; this is where it can stop using the default city.
        val location = rememberLocationPermission()
        AlertDialog(
            onDismissRequest = { showClockSettings = false },
            title = { Text(stringResource(R.string.clock_settings_title)) },
            text = {
                Column {
                    SliderSetting(
                        stringResource(R.string.label_size),
                        clock.fontSize.toFloat(),
                        24f..120f,
                        "${clock.fontSize}",
                    ) { newSize ->
                        viewModel.updateAppearance { a -> a.copy(clock = a.clock.copy(fontSize = newSize.toInt())) }
                    }
                    SwitchSetting(stringResource(R.string.clock_24_hour), clock.use24Hour) { v ->
                        viewModel.updateAppearance { a -> a.copy(clock = a.clock.copy(use24Hour = v)) }
                    }
                    SwitchSetting(stringResource(R.string.clock_show_date), clock.showDate) { v ->
                        viewModel.updateAppearance { a -> a.copy(clock = a.clock.copy(showDate = v)) }
                    }
                    SwitchSetting(stringResource(R.string.jc_show_hebrew_date), appearance.jewishCalendar.showHebrewDate) { v ->
                        viewModel.updateAppearance { a -> a.copy(jewishCalendar = a.jewishCalendar.copy(showHebrewDate = v)) }
                    }
                    DefaultCityNote(location, Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { showClockSettings = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

/** v11: what a long press on empty space offers. */
@Composable
private fun HomeMenu(
    layoutLocked: Boolean,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
    onEdit: () -> Unit,
    onAddApps: () -> Unit,
    onAddWidget: () -> Unit,
    onLayouts: () -> Unit,
    onSettings: () -> Unit,
) {
    @Composable
    fun Entry(
        icon: ImageVector,
        label: Int,
        action: () -> Unit,
    ) {
        TextButton(
            onClick = {
                onDismiss()
                action()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(icon, null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(label), Modifier.weight(1f))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_menu_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Entry(Icons.Rounded.Search, R.string.action_search, onSearch)
                if (!layoutLocked) {
                    Entry(Icons.Rounded.Edit, R.string.edit_home, onEdit)
                    Entry(Icons.AutoMirrored.Rounded.AddToHomeScreen, R.string.add_apps, onAddApps)
                    Entry(Icons.Rounded.Widgets, R.string.action_widgets, onAddWidget)
                    Entry(Icons.Rounded.Dashboard, R.string.layouts_title, onLayouts)
                }
                Entry(Icons.Rounded.Settings, R.string.action_settings, onSettings)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun UpdateBanner(
    info: UpdateChecker.UpdateInfo,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.update_available, info.version),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                fontSize = 14.sp,
            )
            TextButton(onClick = onOpen) { Text(stringResource(R.string.update_download)) }
            IconButton(
                onClick = onDismiss,
            ) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close), modifier = Modifier.size(18.dp)) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeAppItem(
    rankedApp: RankedApp,
    iconSizeDp: Int,
    fontSizeSp: Int,
    iconShape: IconShape,
    font: LauncherFont,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    showScore: Boolean = true,
    compact: Boolean = false,
    showLabel: Boolean = true,
) {
    val shape =
        when (iconShape) {
            IconShape.CIRCLE -> CircleShape
            IconShape.SQUARE -> RoundedCornerShape(0.dp)
            IconShape.ROUNDED_SQUARE -> RoundedCornerShape(14.dp)
            IconShape.SQUIRCLE -> RoundedCornerShape(18.dp)
            IconShape.TEARDROP -> RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
            IconShape.HEXAGON -> RoundedCornerShape(8.dp)
            IconShape.DIAMOND -> RoundedCornerShape(8.dp)
            IconShape.SHIELD -> RoundedCornerShape(12.dp)
            IconShape.LEAF -> RoundedCornerShape(16.dp, 4.dp, 16.dp, 4.dp)
            IconShape.BLOB -> RoundedCornerShape(20.dp)
            IconShape.CLOVER -> RoundedCornerShape(12.dp)
            IconShape.OCTAGON -> RoundedCornerShape(10.dp)
        }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 4.dp, vertical = if (compact) 2.dp else 4.dp)
                .then(if (showLabel) Modifier else Modifier.unlabelled(rankedApp.app.label)),
    ) {
        val icon = rankedApp.app.icon
        // v9: hand off to the process-lifetime IconCache so page swipes and
        // re-Composition don't re-rasterise the bitmap each time.
        val bitmap =
            icon?.let { drw ->
                com.ailauncher.app.ui.LocalIconCache.current
                    .getOrLoad(rankedApp.app.key) { drw }
            }
        Box(Modifier.size(iconSizeDp.dp)) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = rankedApp.app.label.takeIf { showLabel },
                    modifier = Modifier.size(iconSizeDp.dp).clip(shape),
                )
            } else {
                Box(
                    Modifier.size(iconSizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(rankedApp.app.label.take(1), fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            // v9.1: notification badge — GetRankedAppsUseCase already zeroes this
            // out when badges are off or snoozed, so a plain count>0 check is enough.
            if (rankedApp.notificationCount > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (rankedApp.notificationCount > 9) "9+" else rankedApp.notificationCount.toString(),
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onError,
                    )
                }
            }
        }
        if (!showLabel) return@Column
        Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
        Text(
            rankedApp.app.label,
            fontSize = fontSizeSp.sp,
            lineHeight = if (compact) (fontSizeSp * HOME_LABEL_LINE).sp else TextUnit.Unspecified,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontFamily = launcherFontFamily(font),
            modifier = Modifier.width(72.dp),
        )
        if (showScore && rankedApp.weightScore > 0.5f) {
            Spacer(Modifier.height(2.dp))
            Box(
                Modifier
                    .width(
                        (rankedApp.weightScore * 32).dp,
                    ).height(2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = rankedApp.weightScore)),
            )
        }
    }
}
