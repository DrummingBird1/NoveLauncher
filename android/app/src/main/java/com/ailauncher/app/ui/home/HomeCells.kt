package com.ailauncher.app.ui.home

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.LauncherFont
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.LocalAppLauncher
import com.ailauncher.app.ui.LocalAppWidgetHost
import com.ailauncher.app.ui.LocalIconCache
import com.ailauncher.app.ui.theme.launcherFontFamily
import com.ailauncher.app.ui.widgets.LongPressWidgetView
import com.ailauncher.app.ui.widgets.waitingWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A home label is one tight line, so that a short cell still has room for a real icon.
internal const val HOME_LABEL_LINE = 1.25f

// The padding above and below a home icon and its label, and the gap between them.
private val HOME_CELL_PADDING = 8.dp

/**
 * The size of an icon in a cell: as big as [chosen] if there is room. v20: without its [label]
 * it grows into the room that leaves.
 */
fun homeIconSize(
    cellWidth: Dp,
    cellHeight: Dp,
    chosen: Dp,
    label: Dp,
    hideLabel: Boolean,
): Dp {
    val room = minOf(cellWidth - 12.dp, cellHeight - HOME_CELL_PADDING - if (hideLabel) 0.dp else label)
    return minOf(if (hideLabel) chosen + label else chosen, room.coerceAtLeast(24.dp))
}

/**
 * v20: the suggested apps in rows of [columns], over a block [width] wide. [icon] gets the width
 * of its own cell, so that many columns make small icons and not ones over each other.
 */
@Composable
fun ColumnScope.SuggestionRows(
    apps: List<RankedApp>,
    columns: Int,
    width: Dp,
    icon: @Composable (app: RankedApp, cellWidth: Dp) -> Unit,
) = apps.chunked(columns).forEach { row ->
    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
        row.forEach { app -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { icon(app, width / columns) } }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** For an icon whose label is hidden: a screen reader still says it, and it is as wide to tap as with one. */
internal fun Modifier.unlabelled(label: String): Modifier = widthIn(min = LABEL_WIDTH).semantics { contentDescription = label }

internal val LABEL_WIDTH = 72.dp

/** v11: a folder on the grid or in the dock: up to four of its icons and its name. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FolderTile(
    name: String,
    apps: List<RankedApp>,
    iconSize: Dp,
    fontSizeSp: Int,
    font: LauncherFont,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    showLabel: Boolean = true,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .then(if (showLabel) Modifier else Modifier.unlabelled(name)),
    ) {
        val mini = (iconSize - 12.dp) / 2
        Box(
            Modifier
                .size(iconSize)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                apps.take(4).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { MiniIcon(it, mini) }
                        if (pair.size == 1) Spacer(Modifier.size(mini))
                    }
                }
            }
        }
        if (!showLabel) return@Column
        Spacer(Modifier.height(2.dp))
        Text(
            name,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * HOME_LABEL_LINE).sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontFamily = launcherFontFamily(font),
            modifier = Modifier.width(LABEL_WIDTH),
        )
    }
}

@Composable
private fun MiniIcon(
    app: RankedApp,
    size: Dp,
) {
    val bitmap = app.app.icon?.let { icon -> LocalIconCache.current.getOrLoad(app.app.iconKey) { icon } }
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)))
    }
}

/** v11: a shortcut another app pinned. Its icon comes from the system, with the app's badge. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ShortcutTile(
    pin: HomeContent.Shortcut,
    iconSize: Dp,
    fontSizeSp: Int,
    font: LauncherFont,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    showLabel: Boolean = true,
) {
    val launcher = LocalAppLauncher.current
    val icon by produceState<ImageBitmap?>(null, pin) {
        value =
            withContext(Dispatchers.IO) {
                launcher
                    .homeShortcut(pin.packageName, pin.shortcutId, pin.userSerial)
                    ?.let(launcher::badgedShortcutIcon)
                    ?.let { drawable -> runCatching { drawable.toBitmap(SHORTCUT_ICON_PX, SHORTCUT_ICON_PX).asImageBitmap() }.getOrNull() }
            }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .then(if (showLabel) Modifier else Modifier.unlabelled(pin.label)),
    ) {
        Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
            val bitmap = icon
            if (bitmap != null) {
                Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
            }
        }
        if (!showLabel) return@Column
        Spacer(Modifier.height(2.dp))
        Text(
            pin.label,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * HOME_LABEL_LINE).sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontFamily = launcherFontFamily(font),
            modifier = Modifier.width(LABEL_WIDTH),
        )
    }
}

private const val SHORTCUT_ICON_PX = 192

/** v11: the search bar block. Its trailing button is the way into the home menu. */
@Composable
fun SearchBlock(
    onSearch: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                .testTag("home_search")
                .clickable(onClick = onSearch)
                .padding(start = 16.dp),
    ) {
        Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.action_search),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onMenu) {
            Icon(Icons.Rounded.MoreVert, stringResource(R.string.home_menu_title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * A hosted third-party widget filling its cells. Reports its real on-screen size to the
 * provider so it picks the right layout. [onUnavailable] is offered when the widget id no
 * longer resolves (a restore on another device, or the providing app was removed).
 */
@Composable
fun HomeWidget(
    widgetId: Int,
    provider: String,
    onUnavailable: () -> Unit,
    onLongPress: (() -> Unit)?,
    onScrollClaimed: () -> Unit,
    shows: Boolean = true,
    onView: (LongPressWidgetView) -> Unit = {},
) {
    val host = LocalAppWidgetHost.current
    val context = LocalContext.current
    val density = LocalDensity.current
    // A restored layout may carry an id that another widget has since been given here.
    val info =
        remember(widgetId, provider) {
            AppWidgetManager
                .getInstance(context)
                .getAppWidgetInfo(widgetId)
                ?.takeIf { provider.isEmpty() || it.provider.flattenToString() == provider }
        }
    if (info == null) {
        val waiting = remember(widgetId, provider) { waitingWidget(context, widgetId, provider)?.loadLabel(context.packageManager) }
        Box(
            Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                .clickable(onClick = onUnavailable),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                waiting?.let { stringResource(R.string.nova_widget_waiting, it) } ?: stringResource(R.string.widget_unavailable),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(8.dp),
            )
        }
        return
    }
    var sizeDp by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    key(widgetId) {
        // v20: Android compares it too, but only after a call to the system, for each widget of a stack.
        val sentSize = remember { arrayOfNulls<Pair<Int, Int>>(1) }
        AndroidView(
            factory = { ctx ->
                host.createView(ctx, widgetId, info).apply {
                    layoutParams =
                        FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                }
            },
            update = { view ->
                // None while the layout is locked, so a slow tap still reaches the widget.
                (view as? LongPressWidgetView)?.let {
                    it.onLongPress = onLongPress
                    it.onScrollClaimed = onScrollClaimed
                    onView(it)
                }
                // Behind the front of a stack: its clocks stop, and a screen reader passes over it.
                view.visibility = if (shows) View.VISIBLE else View.INVISIBLE
                val size = sizeDp?.takeIf { it != sentSize[0] } ?: return@AndroidView
                val (w, h) = size
                val hostView = view as AppWidgetHostView
                try {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        hostView.updateAppWidgetSize(android.os.Bundle(), listOf(android.util.SizeF(w.toFloat(), h.toFloat())))
                    } else {
                        @Suppress("DEPRECATION")
                        hostView.updateAppWidgetSize(null, w, h, w, h)
                    }
                    sentSize[0] = size
                } catch (_: Exception) {
                }
            },
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .onSizeChanged { px ->
                        val dp =
                            with(density) {
                                px.width
                                    .toDp()
                                    .value
                                    .toInt() to
                                    px.height
                                        .toDp()
                                        .value
                                        .toInt()
                            }
                        if (dp != sizeDp) sizeDp = dp
                    },
        )
    }
}
