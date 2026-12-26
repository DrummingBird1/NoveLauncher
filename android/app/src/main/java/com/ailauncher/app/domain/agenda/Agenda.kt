package com.ailauncher.app.domain.agenda

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * v20: one occurrence of a calendar event. [begin] and [end] are epoch milliseconds; for an
 * [allDay] event they are midnights in UTC, whatever the phone's time zone.
 */
data class CalendarEvent(
    val eventId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean = false,
    val location: String = "",
    val color: Int = 0,
)

data class Agenda(
    val today: List<CalendarEvent> = emptyList(),
    val tomorrow: List<CalendarEvent> = emptyList(),
)

private fun Instant.startOfDay(
    zone: ZoneId,
    plusDays: Long = 0,
): Long =
    atZone(zone)
        .toLocalDate()
        .plusDays(plusDays)
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

/** The time a query must cover for [agendaOf]: from the start of today to the end of tomorrow. */
fun agendaRange(
    now: Instant,
    zone: ZoneId,
): LongRange = now.startOfDay(zone)..now.startOfDay(zone, plusDays = 2)

/** Splits [events] into today and tomorrow. What has already ended is left out; all-day events come first. */
fun agendaOf(
    events: List<CalendarEvent>,
    now: Instant,
    zone: ZoneId,
): Agenda {
    val today = now.atZone(zone).toLocalDate()
    val order = compareBy<CalendarEvent>({ !it.allDay }, { it.begin }, { it.end }, { it.title })
    return Agenda(
        today = events.filter { it.isOn(today, zone) && (it.allDay || maxOf(it.end, it.begin + 1) > now.toEpochMilli()) }.sortedWith(order),
        tomorrow = events.filter { it.isOn(today.plusDays(1), zone) }.sortedWith(order),
    )
}

private fun CalendarEvent.isOn(
    day: LocalDate,
    zone: ZoneId,
): Boolean {
    val dayZone = if (allDay) ZoneOffset.UTC else zone
    val start = day.atStartOfDay(dayZone).toInstant().toEpochMilli()
    val next =
        day
            .plusDays(1)
            .atStartOfDay(dayZone)
            .toInstant()
            .toEpochMilli()
    // An event of no length still belongs to the moment it is at.
    return begin < next && maxOf(end, begin + 1) > start
}

/** Milliseconds until the agenda looks different with no change in the calendar: an event ends, or the day does. */
fun Agenda.changesIn(
    now: Instant,
    zone: ZoneId,
): Long {
    val nextEnd = today.filter { !it.allDay }.minOfOrNull { it.end } ?: Long.MAX_VALUE
    return (minOf(nextEnd, now.startOfDay(zone, plusDays = 1)) - now.toEpochMilli()).coerceAtLeast(1_000)
}

/** One line of the agenda block. */
sealed interface AgendaLine {
    data class Day(
        val isToday: Boolean,
    ) : AgendaLine

    data class Event(
        val event: CalendarEvent,
        val isToday: Boolean,
    ) : AgendaLine

    /** Events there was no room for. */
    data class More(
        val count: Int,
    ) : AgendaLine
}

/**
 * What to show in [height], with events [eventHeight] tall and the lines that only tell something [textHeight].
 * A day's title never stands alone, and the last line says how many events were left out.
 */
fun agendaLines(
    agenda: Agenda,
    height: Float,
    textHeight: Float,
    eventHeight: Float,
): List<AgendaLine> {
    val total = agenda.today.size + agenda.tomorrow.size

    fun fill(room: Float): List<AgendaLine> =
        buildList {
            var left = room
            for ((events, isToday) in listOf(agenda.today to true, agenda.tomorrow to false)) {
                if (events.isEmpty()) continue
                val fits = ((left - textHeight) / eventHeight).toInt().coerceAtMost(events.size)
                if (fits < 1) break
                add(AgendaLine.Day(isToday))
                events.take(fits).forEach { add(AgendaLine.Event(it, isToday)) }
                left -= textHeight + fits * eventHeight
                if (fits < events.size) break
            }
        }

    val all = fill(height)
    if (all.count { it is AgendaLine.Event } == total) return all
    val some = fill(height - textHeight)
    val shown = some.count { it is AgendaLine.Event }
    // With room for a single event, the event itself says more than a count.
    return if (shown == 0) all else some + AgendaLine.More(total - shown)
}

/** What the time column says about an event on one of its days. */
sealed interface EventTime {
    data object AllDay : EventTime

    data class From(
        val millis: Long,
    ) : EventTime

    /** Began on an earlier day and ends on this one. */
    data class Until(
        val millis: Long,
    ) : EventTime
}

fun CalendarEvent.timeOn(
    day: LocalDate,
    zone: ZoneId,
): EventTime {
    val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val next =
        day
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    return when {
        allDay || (begin <= start && end >= next) -> EventTime.AllDay
        begin < start -> EventTime.Until(end)
        else -> EventTime.From(begin)
    }
}
