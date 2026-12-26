package com.ailauncher.app.ui.nova

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.dockZones
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.home.usedDockRows
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.ui.gestures.rememberGridScroll
import com.ailauncher.app.ui.home.HomeGrid

private val CELL_WIDTH = 28.dp
private val CELL_HEIGHT = 32.dp
private const val ICON_PX = 64

/** A small picture of every page, and of the dock under them, in the direction of the home screen. */
@Composable
fun NovaPreview(
    layout: HomeLayout,
    apps: List<AppInfo>,
) {
    val byRef = remember(apps) { apps.associateBy { it.ref } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(layout.pages.keys.toList()) { index, page ->
                val title = stringResource(R.string.nova_page, index + 1)
                Picture(title, layout.items(page), layout.columns, layout.rows, byRef, "nova_page_$index")
            }
        }
        val docks = layout.dockZones.map(layout::items).filter { it.isNotEmpty() }
        if (docks.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(docks) { index, items ->
                    val title =
                        if (docks.size == 1) {
                            stringResource(R.string.nova_dock)
                        } else {
                            stringResource(R.string.dock_position, index + 1, docks.size)
                        }
                    Picture(title, items, layout.columns, layout.usedDockRows(), byRef, "nova_dock_$index")
                }
            }
        }
    }
}

@Composable
private fun Picture(
    title: String,
    items: List<HomeItem>,
    columns: Int,
    rows: Int,
    apps: Map<AppRef, AppInfo>,
    tag: String,
) {
    val description = stringResource(R.string.nova_picture, title, items.size)
    Column(
        Modifier.testTag(tag).clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium)
        HomeGrid(
            items = items,
            columns = columns,
            rows = rows,
            scrollState = rememberGridScroll(),
            modifier =
                Modifier
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(4.dp)
                    .size(CELL_WIDTH * columns, CELL_HEIGHT * rows),
            minCellHeight = 0.dp,
        ) { SmallItem(it.content, apps) }
    }
}

@Composable
private fun SmallItem(
    content: HomeContent,
    apps: Map<AppRef, AppInfo>,
) {
    when (content) {
        is HomeContent.App -> {
            SmallIcon(apps[content.app], Modifier.size(22.dp))
        }

        is HomeContent.Shortcut -> {
            // The app's icon: the shortcut's own is only there once it is pinned.
            val app = apps.values.firstOrNull { it.packageName == content.packageName && it.userSerial == content.userSerial }
            SmallIcon(app, Modifier.size(18.dp))
        }

        is HomeContent.Folder -> {
            Column(
                Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
                    .padding(2.dp),
            ) {
                content.apps
                    .take(4)
                    .chunked(2)
                    .forEach { row -> Row { row.forEach { SmallIcon(apps[it], Modifier.size(10.dp)) } } }
            }
        }

        is HomeContent.Widget -> {
            SmallBox(Icons.Rounded.Widgets)
        }

        is HomeContent.Block -> {
            SmallBox(Icons.Rounded.Search)
        }
    }
}

@Composable
private fun SmallIcon(
    app: AppInfo?,
    modifier: Modifier,
) {
    val icon = remember(app?.iconKey) { app?.icon?.let { runCatching { it.toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull() } }
    if (icon != null) {
        Image(icon, null, modifier)
    } else {
        Box(modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun SmallBox(icon: ImageVector) =
    Box(
        Modifier.fillMaxSize().padding(2.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.sizeIn(maxWidth = 18.dp, maxHeight = 18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
