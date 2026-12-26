package com.ailauncher.app.ui.home.blocks

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.data.media.NowPlaying

internal class MusicActions(
    val previous: () -> Unit = {},
    val playOrPause: () -> Unit = {},
    val next: () -> Unit = {},
)

/** v20: null [state] is a block that has only just appeared: an empty card for a moment, not a message that jumps away. */
@Composable
internal fun MusicCard(
    state: NowPlaying?,
    actions: MusicActions,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    BlockCard(onClick, onLongClick) { room ->
        when (state) {
            null -> Unit
            NowPlaying.NoAccess -> BlockMessage(Icons.Rounded.MusicOff, stringResource(R.string.music_needs_access), room)
            NowPlaying.Silence -> BlockMessage(Icons.Rounded.MusicNote, stringResource(R.string.music_silence), room)
            is NowPlaying.Track -> TrackView(state, actions, room)
        }
    }
}

@Composable
private fun TrackView(
    track: NowPlaying.Track,
    actions: MusicActions,
    room: BlockRoom,
) {
    // Buttons keep their size with a large font, so the room for them is counted without it.
    val fontScale = LocalDensity.current.fontScale
    val width = room.width * fontScale
    val tall = room.height >= TEXT_HEIGHT + BUTTON_SIZE / fontScale
    when {
        width < 70 || (room.narrow && !tall) -> {
            // The card around the button is a button too, and has to say what it opens.
            val description = listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString()
            Box(Modifier.fillMaxSize().semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
                PlayButton(track, actions)
            }
        }

        // Two rows of cells: the buttons get a line of their own.
        tall -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (room.width >= 240) Artwork(track, 88.dp)
                Column(Modifier.weight(1f)) {
                    TrackText(track, twoLines = true)
                    Buttons(track, actions, all = width >= 150)
                }
            }
        }

        else -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (room.width >= 200) Artwork(track, 40.dp)
                Column(Modifier.weight(1f)) { TrackText(track, room.twoLines) }
                Buttons(track, actions, all = room.width >= 290)
            }
        }
    }
}

@Composable
private fun TrackText(
    track: NowPlaying.Track,
    twoLines: Boolean,
) {
    Text(
        track.title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (twoLines && track.artist.isNotBlank()) {
        Text(
            track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = quietText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Artwork(
    track: NowPlaying.Track,
    size: Dp,
) {
    val shape = Modifier.size(size).clip(RoundedCornerShape(8.dp))
    val picture = remember(track.artwork) { track.artwork?.asImageBitmap() }
    if (picture != null) {
        Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = shape)
    } else {
        Box(shape.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun Buttons(
    track: NowPlaying.Track,
    actions: MusicActions,
    all: Boolean,
) {
    // Playback runs left to right in every language, like the keys on a player.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row {
            if (all) MusicButton(Icons.Rounded.SkipPrevious, R.string.music_previous, track.hasPrevious, actions.previous)
            PlayButton(track, actions)
            if (all) MusicButton(Icons.Rounded.SkipNext, R.string.music_next, track.hasNext, actions.next)
        }
    }
}

@Composable
private fun PlayButton(
    track: NowPlaying.Track,
    actions: MusicActions,
) {
    if (track.playing) {
        MusicButton(Icons.Rounded.Pause, R.string.music_pause, true, actions.playOrPause)
    } else {
        MusicButton(Icons.Rounded.PlayArrow, R.string.music_play, true, actions.playOrPause)
    }
}

@Composable
private fun MusicButton(
    icon: ImageVector,
    label: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        val color = MaterialTheme.colorScheme.onSurface
        Icon(
            icon,
            contentDescription = stringResource(label),
            tint = if (enabled) color else color.copy(alpha = 0.38f),
            modifier = Modifier.size(28.dp),
        )
    }
}

/** Two lines of text, in sp. */
private const val TEXT_HEIGHT = 40

/** What an IconButton takes, in dp. */
private const val BUTTON_SIZE = 48
