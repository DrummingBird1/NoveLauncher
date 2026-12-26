package com.ailauncher.app.ui.home.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ailauncher.app.R
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.domain.agenda.AgendaLine
import com.ailauncher.app.domain.agenda.CalendarEvent
import com.ailauncher.app.domain.agenda.EventTime
import com.ailauncher.app.domain.agenda.agendaLines
import com.ailauncher.app.domain.agenda.timeOn
import com.ailauncher.app.ui.screens.calendarTimeFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

internal sealed interface AgendaState {
    /** No permission. [blocked]: only the system settings can grant it now. */
    data class NoAccess(
        val blocked: Boolean,
    ) : AgendaState

    /** The calendar app is locked or private, so its events aren't shown outside it. */
    data object Private : AgendaState

    data class Events(
        val agenda: Agenda,
    ) : AgendaState
}

/** v20: null [state] is a block that has only just appeared. */
@Composable
internal fun AgendaCard(
    state: AgendaState?,
    use24Hour: Boolean,
    onClick: () -> Unit,
    onEvent: (CalendarEvent) -> Unit,
    onLongClick: (() -> Unit)?,
) {
    BlockCard(onClick, onLongClick) { room ->
        when (state) {
            null -> {
                Unit
            }

            is AgendaState.NoAccess -> {
                val text = if (state.blocked) R.string.agenda_needs_settings else R.string.agenda_needs_access
                BlockMessage(Icons.Rounded.CalendarMonth, stringResource(text), room)
            }

            AgendaState.Private -> {
                BlockMessage(Icons.Rounded.Lock, stringResource(R.string.agenda_private), room)
            }

            is AgendaState.Events -> {
                val agenda = state.agenda
                val lines = agendaLines(agenda, room.height, TEXT_LINE, EVENT_LINE)
                val next = agenda.today.firstOrNull() ?: agenda.tomorrow.firstOrNull()
                when {
                    next == null -> {
                        BlockMessage(Icons.Rounded.CalendarMonth, stringResource(R.string.agenda_empty), room)
                    }

                    room.tiny -> {
                        EventCount(agenda.today.size + agenda.tomorrow.size)
                    }

                    room.narrow -> {
                        NextEvent(next, agenda, room, use24Hour, onEvent, onLongClick)
                    }

                    // One row of cells: just the next event, with its day.
                    lines.isEmpty() -> {
                        val isToday = agenda.today.isNotEmpty()
                        val height = room.height - if (room.twoLines) TEXT_LINE else 0f
                        Column {
                            if (room.twoLines) DayTitle(isToday)
                            EventRow(next, isToday, use24Hour, onEvent, onLongClick, minOf(height, EVENT_LINE))
                        }
                    }

                    else -> {
                        Column { lines.forEach { Line(it, use24Hour, onEvent, onLongClick) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventCount(count: Int) {
    val description = pluralStringResource(R.plurals.agenda_events, count, count)
    Column(
        Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = quietText, modifier = Modifier.size(20.dp))
        Text(
            NumberFormat.getInstance(LocalConfiguration.current.locales[0]).format(count),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Two cells wide: the time stands over the title. */
@Composable
private fun NextEvent(
    event: CalendarEvent,
    agenda: Agenda,
    room: BlockRoom,
    use24Hour: Boolean,
    onEvent: (CalendarEvent) -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val isToday = agenda.today.isNotEmpty()
    val time = eventTime(event, isToday, use24Hour)
    val more = agenda.today.size + agenda.tomorrow.size - 1
    val showsMore = more > 0 && room.height >= 92
    Column(
        Modifier.fillMaxSize().combinedClickable(onLongClick = onLongClick) { onEvent(event) },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            if (isToday) time else "${stringResource(R.string.agenda_tomorrow)} $time",
            style = MaterialTheme.typography.bodySmall,
            color = quietText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            event.title.ifEmpty { stringResource(R.string.agenda_untitled) },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = ((room.height - if (showsMore) 32 else 16) / 20).toInt().coerceAtLeast(1),
            overflow = TextOverflow.Ellipsis,
        )
        if (showsMore) {
            Text(
                pluralStringResource(R.plurals.agenda_more, more, more),
                style = MaterialTheme.typography.bodySmall,
                color = quietText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun eventTime(
    event: CalendarEvent,
    isToday: Boolean,
    use24Hour: Boolean,
): String {
    val format = calendarTimeFormat(use24Hour, LocalConfiguration.current.locales[0])
    return when (val at = event.timeOn(LocalDate.now().plusDays(if (isToday) 0 else 1), ZoneId.systemDefault())) {
        EventTime.AllDay -> stringResource(R.string.agenda_all_day)
        is EventTime.From -> format.format(Date(at.millis))
        is EventTime.Until -> stringResource(R.string.agenda_until, format.format(Date(at.millis)))
    }
}

@Composable
private fun Line(
    line: AgendaLine,
    use24Hour: Boolean,
    onEvent: (CalendarEvent) -> Unit,
    onLongClick: (() -> Unit)?,
) {
    when (line) {
        is AgendaLine.Day -> {
            DayTitle(line.isToday)
        }

        is AgendaLine.Event -> {
            EventRow(line.event, line.isToday, use24Hour, onEvent, onLongClick)
        }

        is AgendaLine.More -> {
            Box(Modifier.height(lineHeight(TEXT_LINE)), contentAlignment = Alignment.CenterStart) {
                Text(
                    pluralStringResource(R.plurals.agenda_more, line.count, line.count),
                    style = MaterialTheme.typography.bodySmall,
                    color = quietText,
                )
            }
        }
    }
}

@Composable
private fun DayTitle(isToday: Boolean) {
    Box(Modifier.height(lineHeight(TEXT_LINE)), contentAlignment = Alignment.CenterStart) {
        Text(
            stringResource(if (isToday) R.string.agenda_today else R.string.agenda_tomorrow),
            style = MaterialTheme.typography.labelMedium,
            color = quietText,
            maxLines = 1,
        )
    }
}

@Composable
private fun EventRow(
    event: CalendarEvent,
    isToday: Boolean,
    use24Hour: Boolean,
    onEvent: (CalendarEvent) -> Unit,
    onLongClick: (() -> Unit)?,
    height: Float = EVENT_LINE,
) {
    val time = eventTime(event, isToday, use24Hour)
    Row(
        Modifier.fillMaxWidth().height(lineHeight(height)).combinedClickable(onLongClick = onLongClick) { onEvent(event) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val color = if (event.color == 0) MaterialTheme.colorScheme.primary else Color(event.color).copy(alpha = 1f)
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(time, style = MaterialTheme.typography.bodySmall, color = quietText, maxLines = 1)
        Text(
            event.title.ifEmpty { stringResource(R.string.agenda_untitled) },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** A line's height grows with the font, which is what [agendaLines] counts on. */
@Composable
private fun lineHeight(value: Float): Dp = with(LocalDensity.current) { value.sp.toDp() }

private const val TEXT_LINE = 20f

/** Each event opens with a tap, so its row is as tall as a finger needs and not as its text. */
private const val EVENT_LINE = 40f
