package com.ailauncher.app.ui.screens

import android.appwidget.AppWidgetManager
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SystemUpdate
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ailauncher.app.R
import com.ailauncher.app.data.update.UpdateChecker
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.freeSpot
import com.ailauncher.app.domain.home.hasSearchBlock
import com.ailauncher.app.domain.home.missingBlocks
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.IconShape
import com.ailauncher.app.domain.models.LauncherFont
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.gestures.gestureDock
import com.ailauncher.app.ui.gestures.homeGestures
import com.ailauncher.app.ui.gestures.rememberGridScroll
import com.ailauncher.app.ui.home.EditBar
import com.ailauncher.app.ui.home.HOME_LABEL_LINE
import com.ailauncher.app.ui.home.HomeCell
import com.ailauncher.app.ui.home.HomeDrag
import com.ailauncher.app.ui.home.HomeGrids
import com.ailauncher.app.ui.home.HomeOverlays
import com.ailauncher.app.ui.home.LayoutChangeEffect
import com.ailauncher.app.ui.home.blocks.calendarApps
import com.ailauncher.app.ui.home.blocks.rememberCalendarPermission
import com.ailauncher.app.ui.home.label
import com.ailauncher.app.ui.home.menuForScreenReader
import com.ailauncher.app.ui.home.rememberHomeLook
import com.ailauncher.app.ui.home.rememberHomeUi
import com.ailauncher.app.ui.home.unlabelled
import com.ailauncher.app.ui.openLink
import com.ailauncher.app.ui.theme.launcherFontFamily
import com.ailauncher.app.ui.widgets.WidgetTarget

/** Status bar, dock and navigation bar, to work out how many rows fit. */
private const val RESERVED_HEIGHT_DP = 200
internal const val HOME_ROW_HEIGHT_DP = 80

/** How many grid rows suit this screen, held upright. */
internal fun homeRowsFor(configuration: Configuration): Int =
    (maxOf(configuration.screenHeightDp, configuration.screenWidthDp) - RESERVED_HEIGHT_DP) / HOME_ROW_HEIGHT_DP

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
    onGesture: (HomeGesture, AppInfo?) -> Boolean = { _, _ -> false },
    onOpenSearch: () -> Unit = {},
    onOpenPage: (pageId: String) -> Unit = {},
) {
    val ui = rememberHomeUi(viewModel, drag, onOpenSearch, onOpenPage)
    val look = rememberHomeLook(viewModel)
    val open = ui.open
    val layout = look.layout
    val editing = look.editing
    val update by viewModel.update.collectAsState()
    val canUndo by viewModel.canUndoHomeEdit.collectAsState()
    val context = LocalContext.current
    val gridScroll = rememberGridScroll()
    BackHandler(enabled = editing) { viewModel.setHomeEditing(false) }

    // v9: honour the SmartControl haptic setting when the long-press menu opens.
    val smartControl by viewModel.smartControl.collectAsState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(open.longPressed, open.menu) {
        if ((open.longPressed != null || open.menu) && smartControl.hapticFeedback) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Home pressed closes whatever is open over the grid.
    LaunchedEffect(look.homeRequest) { if (look.homeRequest != null) open.closeAll() }
    LaunchedEffect(editing) { if (!editing) open.stack = null }

    // v20: the calendar is asked for once its block is really on a page (it may not have fitted), and only if it will show events.
    val calendar = rememberCalendarPermission()
    var askForCalendar by remember { mutableStateOf(false) }
    LaunchedEffect(askForCalendar, layout) {
        if (askForCalendar && layout?.missingBlocks()?.contains(HomeBlock.AGENDA) == false) {
            askForCalendar = false
            if (!calendar.blocked && !look.guarded.hidesEvents(context.calendarApps())) calendar.request()
        }
    }

    LayoutChangeEffect(
        viewModel.homeLayouts
            .collectAsState()
            .value
            ?.activeId,
    ) {
        open.closeForOtherLayout()
        askForCalendar = false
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

    val menuLabel = stringResource(R.string.home_menu_title)
    val needsMenuButton = !editing && layout?.hasSearchBlock(pageId) == false
    val hasEmptyCell = layout?.freeSpot(pageId) != null
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .then(if (bottomInset) Modifier.navigationBarsPadding() else Modifier)
            .homeGestures(
                ui.touch,
                gridScroll,
                // An app that is gone by now has no menu, and must not leave the gestures off.
                blocked = { editing || open.menu || look.apps.rankedApps.any { it.app.key == open.longPressed } },
                onGesture = onGesture,
                onLongPress = { open.menu = true },
            ).then(if (needsMenuButton && hasEmptyCell) Modifier.menuForScreenReader(menuLabel) { open.menu = true } else Modifier),
    ) {
        // v10: opt-in update check found a newer release.
        update?.let { info ->
            UpdateBanner(info, onOpen = { context.openLink(info.url) }, onDismiss = { viewModel.dismissUpdate() })
        }

        val current = layout
        // With no search block and no empty cell to long-press, nothing else opens the menu.
        if (needsMenuButton && !hasEmptyCell) {
            IconButton(onClick = { open.menu = true }, modifier = Modifier.align(Alignment.End)) {
                Icon(Icons.Rounded.MoreVert, menuLabel)
            }
        }
        if (editing && current != null) {
            EditBar(
                missingBlocks = current.missingBlocks(),
                canUndo = canUndo,
                onUndo = viewModel::undoHomeEdit,
                onAddApps = { open.addingApps = true },
                onSuggestFolders = { open.suggestingFolders = true },
                onAddWidget = { open.pickWidget(WidgetTarget(pageId)) },
                onAddBlock = {
                    viewModel.addBlock(it, pageId)
                    askForCalendar = it == HomeBlock.AGENDA
                },
                onGridSize = { open.sizingGrid = true },
                onLayouts = { open.choosingLayout = true },
                onDone = { viewModel.setHomeEditing(false) },
            )
        }
        if (current == null) {
            Spacer(Modifier.weight(1f))
        } else {
            val newFolderName = stringResource(R.string.folder_default_name)
            HomeGrids(
                layout = current,
                pageId = pageId,
                appearance = look.appearance,
                editing = editing,
                drag = drag,
                scrollState = gridScroll,
                onDrop = { id, to, onStored -> viewModel.dropHomeItem(id, to, newFolderName, onStored) },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                dockModifier = Modifier.gestureDock(ui.touch),
            ) { item, hideLabel, joinTarget ->
                // The dock is on every page.
                val zone = if (current.dock.any { it.id == item.id }) HomeLayout.DOCK else pageId
                HomeCell(ui, look, item, zone, hideLabel, joinTarget) { gridScroll.canScrollForward || gridScroll.canScrollBackward }
            }
        }
    }

    HomeOverlays(ui, look, pageId)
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
    modifier: Modifier = Modifier,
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
            modifier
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
                    .getOrLoad(rankedApp.app.iconKey) { drw }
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
