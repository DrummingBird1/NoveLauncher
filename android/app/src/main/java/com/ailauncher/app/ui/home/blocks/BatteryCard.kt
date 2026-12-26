package com.ailauncher.app.ui.home.blocks

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.data.battery.BatteryState
import java.text.NumberFormat

/** v20: null [state] is a device that reports no battery, or a block that has only just appeared. */
@Composable
internal fun BatteryCard(
    state: BatteryState?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    BlockCard(onClick, onLongClick) { room ->
        if (state == null) {
            BlockMessage(Icons.Rounded.BatteryStd, stringResource(R.string.block_battery), room)
            return@BlockCard
        }
        val percent = NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).format(state.percent / 100.0)
        if (room.narrow) {
            // The ring is as large as the cell allows. The number inside follows the ring, not the font size.
            val density = LocalDensity.current
            val ring = (minOf(room.width, room.height) * density.fontScale).coerceIn(40f, 88f).dp
            // Nothing here says in words that this is the battery, or that it is low.
            val status = if (state.charging || state.full || state.low) statusText(state, withTime = false) else null
            val description = listOfNotNull(stringResource(R.string.block_battery), percent, status).joinToString()
            Box(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = description }, contentAlignment = Alignment.Center) {
                BatteryRing(state, ring) {
                    val size = with(density) { (ring / 4).toSp() }
                    Text(percent, fontSize = size, lineHeight = size, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    if (state.charging || state.full) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ring / 12).size(ring / 4),
                        )
                    }
                }
            }
            return@BlockCard
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BatteryRing(state, 40.dp) {
                Icon(
                    when {
                        state.charging || state.full -> Icons.Rounded.Bolt
                        state.low -> Icons.Rounded.BatteryAlert
                        else -> Icons.Rounded.BatteryStd
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (room.twoLines) {
                Column {
                    BatteryPercent(percent)
                    BatteryStatus(statusText(state, withTime = true))
                }
            } else {
                BatteryPercent(percent)
                // Beside the number there is no room for the time: a large font cut off just that part.
                BatteryStatus(statusText(state, withTime = false))
            }
        }
    }
}

@Composable
private fun BatteryPercent(percent: String) =
    Text(percent, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)

@Composable
private fun BatteryStatus(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = quietText, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun statusText(
    state: BatteryState,
    withTime: Boolean,
): String {
    val minutes = state.minutesToFull.takeIf { withTime }
    return when {
        state.full -> stringResource(R.string.battery_full)
        minutes != null && minutes >= 60 -> stringResource(R.string.battery_full_in_hours, minutes / 60, minutes % 60)
        minutes != null -> stringResource(R.string.battery_full_in_minutes, minutes)
        state.charging -> stringResource(R.string.battery_charging)
        state.low -> stringResource(R.string.battery_low)
        else -> stringResource(R.string.battery_on_battery)
    }
}

@Composable
private fun BatteryRing(
    state: BatteryState,
    size: Dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val color = if (state.low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 4.dp.toPx()
            val topLeft = Offset(stroke / 2, stroke / 2)
            val arc = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arc, style = Stroke(stroke))
            drawArc(
                color,
                startAngle = -90f,
                sweepAngle = 3.6f * state.percent,
                useCenter = false,
                topLeft = topLeft,
                size = arc,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        content()
    }
}
