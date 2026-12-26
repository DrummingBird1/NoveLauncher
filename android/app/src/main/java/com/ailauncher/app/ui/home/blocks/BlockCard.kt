package com.ailauncher.app.ui.home.blocks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * v20: the room inside a card, in dp at the normal font size: twice the font leaves half the
 * room. Every block picks its layout from this, so a large font gives a simpler card and not
 * a cut one.
 */
internal data class BlockRoom(
    val width: Float,
    val height: Float,
) {
    /** One cell wide: a picture or a number. */
    val tiny: Boolean get() = width < 70

    /** One or two cells wide: no picture beside a sentence. */
    val narrow: Boolean get() = width < 110

    /** Room for a title with a line under it. */
    val twoLines: Boolean get() = height >= 42
}

/** v20: the look all information blocks share, the same as folders, widgets and the search bar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BlockCard(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(BlockRoom) -> Unit,
) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .padding(4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        val sides = if (maxWidth < 120.dp) 4.dp else 12.dp
        val ends = if (maxHeight < 60.dp) 2.dp else 6.dp
        val fontScale = LocalDensity.current.fontScale
        val room = BlockRoom((maxWidth - sides * 2).value / fontScale, (maxHeight - ends * 2).value / fontScale)
        Box(Modifier.fillMaxSize().padding(horizontal = sides, vertical = ends), contentAlignment = Alignment.CenterStart) {
            content(room)
        }
    }
}

/** Text under a title. The theme's own onSurfaceVariant is too faint for small print on a card over a wallpaper. */
internal val quietText: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)

/** What a block says when it has nothing to show: why, and what a tap does about it. */
@Composable
internal fun BoxScope.BlockMessage(
    icon: ImageVector,
    text: String,
    room: BlockRoom,
) {
    if (room.narrow) {
        Icon(icon, contentDescription = text, tint = quietText, modifier = Modifier.align(Alignment.Center).size(24.dp))
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = quietText, modifier = Modifier.size(24.dp))
        val small = room.width < 220
        Text(
            text,
            style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = quietText,
            maxLines = (room.height / if (small) 16 else 20).toInt().coerceAtLeast(1),
            overflow = TextOverflow.Ellipsis,
        )
    }
}
