package com.ailauncher.app.ui.home.templates

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.usedDockRows
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.home.label
import com.ailauncher.app.ui.screens.calendarTimeFormat
import java.util.Date

/**
 * v20: a small phone that shows [layout] with the user's own icons, in the proportions of
 * this screen. Screen readers get [description] instead of its parts.
 */
@Composable
internal fun TemplatePreview(
    layout: HomeLayout,
    source: TemplateSource,
    icons: IconCache,
    use24Hour: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    width: Dp = 200.dp,
) {
    val screen = LocalConfiguration.current
    val short = minOf(screen.screenWidthDp, screen.screenHeightDp).toFloat()
    val long = maxOf(screen.screenWidthDp, screen.screenHeightDp).toFloat()
    // Text and gaps shrink with the picture.
    val scale = width.value / short
    val shape = RoundedCornerShape(20.dp)
    // Stands in for the wallpaper, so that cards and folders show against it.
    val wallpaper =
        listOf(0.4f, 0.2f).map {
            MaterialTheme.colorScheme.primary
                .copy(alpha = it)
                .compositeOver(MaterialTheme.colorScheme.background)
        }
    BoxWithConstraints(
        modifier
            .width(width)
            .height(width * (long / short).coerceIn(1.5f, 2.2f))
            .clip(shape)
            .background(Brush.verticalGradient(wallpaper))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(horizontal = 6.dp, vertical = 12.dp)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        val dockRows = layout.usedDockRows()
        val cellWidth = maxWidth / layout.columns
        val cellHeight = maxHeight / (layout.rows + dockRows)

        @Composable
        fun Items(
            items: List<HomeItem>,
            top: Int,
        ) = items.forEach { item ->
            Box(
                Modifier
                    .offset(cellWidth * item.x, cellHeight * (top + item.y))
                    .size(cellWidth * item.spanX, cellHeight * item.spanY)
                    .padding(2.dp),
                contentAlignment = Alignment.Center,
            ) { PreviewItem(item, source, icons, use24Hour, minOf(cellWidth, cellHeight) * 0.72f, scale) }
        }
        Items(layout.items(LauncherPage.HOME.id), top = 0)
        Items(layout.dock, top = layout.rows)
    }
}

@Composable
private fun PreviewItem(
    item: HomeItem,
    source: TemplateSource,
    icons: IconCache,
    use24Hour: Boolean,
    iconSize: Dp,
    scale: Float,
) {
    when (val content = item.content) {
        is HomeContent.App -> {
            source.homeApps.app(content)?.let { PreviewIcon(it, icons, iconSize) }
        }

        is HomeContent.Folder -> {
            Column(
                Modifier.size(iconSize).clip(RoundedCornerShape(iconSize / 4)).background(cardColor),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                source.homeApps.folder(content).take(4).chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        pair.forEach { PreviewIcon(it, icons, iconSize * 0.38f) }
                    }
                }
            }
        }

        // Neither is part of a ready-made screen, but a screen that was put aside can have them.
        is HomeContent.Shortcut, is HomeContent.Widget -> {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(cardColor))
        }

        is HomeContent.Block -> {
            PreviewBlock(content.block, item, source, icons, use24Hour, iconSize, scale)
        }
    }
}

@Composable
private fun PreviewBlock(
    block: HomeBlock,
    item: HomeItem,
    source: TemplateSource,
    icons: IconCache,
    use24Hour: Boolean,
    iconSize: Dp,
    scale: Float,
) {
    when (block) {
        HomeBlock.CLOCK -> {
            val locale = LocalConfiguration.current.locales[0]
            val time = remember(use24Hour, locale) { calendarTimeFormat(use24Hour, locale).format(Date()) }
            val size = scaledText(if (item.spanY > 2) 76f else 56f, scale)
            Text(
                time,
                fontSize = size,
                lineHeight = size,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )
        }

        HomeBlock.SUGGESTIONS -> {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                source.shown.take(item.spanX * item.spanY).chunked(item.spanX).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        row.forEach { PreviewIcon(it, icons, iconSize) }
                    }
                }
            }
        }

        HomeBlock.SEARCH, HomeBlock.BATTERY, HomeBlock.MUSIC, HomeBlock.WEATHER, HomeBlock.AGENDA -> {
            val picture =
                when (block) {
                    HomeBlock.SEARCH -> Icons.Rounded.Search
                    HomeBlock.BATTERY -> Icons.Rounded.BatteryStd
                    HomeBlock.MUSIC -> Icons.Rounded.MusicNote
                    HomeBlock.WEATHER -> Icons.Rounded.WbSunny
                    else -> Icons.Rounded.CalendarMonth
                }
            if (block == HomeBlock.SEARCH) {
                PreviewCard(picture, block.label, scale, lines = 0, Modifier.height((48 * scale).dp), radius = 24)
            } else {
                // Lines stand for the content of a tall card, so it doesn't look empty.
                PreviewCard(picture, block.label, scale, lines = (item.spanY - 1) * 2, Modifier.fillMaxSize(), radius = 16)
            }
        }
    }
}

@Composable
private fun PreviewCard(
    picture: ImageVector,
    @StringRes label: Int,
    scale: Float,
    lines: Int,
    modifier: Modifier,
    radius: Int,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape((radius * scale).dp))
            .background(cardColor)
            .padding(horizontal = (12 * scale).dp),
        verticalArrangement = Arrangement.spacedBy((16 * scale).dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((8 * scale).dp)) {
            Icon(picture, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size((24 * scale).dp))
            Text(
                stringResource(label),
                fontSize = scaledText(14f, scale),
                lineHeight = scaledText(18f, scale),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        repeat(lines) { line ->
            Box(
                Modifier
                    .fillMaxWidth(if (line % 2 == 0) 0.8f else 0.6f)
                    .height((10 * scale).dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)),
            )
        }
    }
}

/** Drawn to scale: the user's font size must not make it larger than the picture allows. */
@Composable
private fun scaledText(
    size: Float,
    scale: Float,
) = with(LocalDensity.current) { (size * scale).dp.toSp() }

private val cardColor
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)

@Composable
private fun PreviewIcon(
    app: RankedApp,
    icons: IconCache,
    size: Dp,
) {
    val bitmap = app.app.icon?.let { icon -> icons.getOrLoad(app.app.iconKey) { icon } }
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Box(Modifier.size(size).clip(RoundedCornerShape(size / 3)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)))
    }
}
