package com.ailauncher.app.domain.agenda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class AgendaTest {
    private val zone = ZoneId.of("Asia/Jerusalem")
    private val day = LocalDate.of(2026, 7, 14)

    private fun at(
        date: LocalDate,
        hour: Int,
        minute: Int = 0,
    ) = LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(zone).toInstant()

    private fun event(
        title: String,
        from: java.time.Instant,
        to: java.time.Instant,
    ) = CalendarEvent(title.hashCode().toLong(), title, from.toEpochMilli(), to.toEpochMilli())

    private fun allDay(
        title: String,
        from: LocalDate,
        days: Long = 1,
    ) = CalendarEvent(
        1,
        title,
        from.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        from
            .plusDays(days)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli(),
        allDay = true,
    )

    private val now = at(day, 12)

    private fun titles(events: List<CalendarEvent>) = events.map { it.title }

    @Test fun `today without what has ended, tomorrow whole, all-day first`() {
        val agenda =
            agendaOf(
                listOf(
                    event("late", at(day, 18), at(day, 19)),
                    event("over", at(day, 9), at(day, 10)),
                    event("running", at(day, 11), at(day, 13)),
                    allDay("holiday", day),
                    event("tomorrow", at(day.plusDays(1), 8), at(day.plusDays(1), 9)),
                    event("later", at(day.plusDays(2), 8), at(day.plusDays(2), 9)),
                ),
                now,
                zone,
            )
        assertEquals(listOf("holiday", "running", "late"), titles(agenda.today))
        assertEquals(listOf("tomorrow"), titles(agenda.tomorrow))
    }

    @Test fun `an all-day event belongs to its date in every time zone`() {
        for (name in listOf("Asia/Jerusalem", "America/Los_Angeles", "Pacific/Auckland")) {
            val there = ZoneId.of(name)
            val noon = day.atTime(12, 0).atZone(there).toInstant()
            val agenda =
                agendaOf(listOf(allDay("today", day), allDay("tomorrow", day.plusDays(1)), allDay("past", day.minusDays(1))), noon, there)
            assertEquals(name, listOf("today"), titles(agenda.today))
            assertEquals(name, listOf("tomorrow"), titles(agenda.tomorrow))
        }
    }

    @Test fun `an event over midnight is on both days, one that ends at midnight is not`() {
        val night = event("night", at(day, 22), at(day.plusDays(1), 2))
        val evening = event("evening", at(day, 22), at(day.plusDays(1), 0))
        val agenda = agendaOf(listOf(night, evening), now, zone)
        assertEquals(setOf("night", "evening"), titles(agenda.today).toSet())
        assertEquals(listOf("night"), titles(agenda.tomorrow))
        assertEquals(EventTime.From(night.begin), night.timeOn(day, zone))
        assertEquals(EventTime.Until(night.end), night.timeOn(day.plusDays(1), zone))
    }

    @Test fun `an event that covers a whole day in between reads as all day`() {
        val trip = event("trip", at(day.minusDays(1), 9), at(day.plusDays(1), 18))
        assertEquals(EventTime.AllDay, trip.timeOn(day, zone))
    }

    @Test fun `an event of no length counts until its moment has passed`() {
        val reminder = event("reminder", at(day, 13), at(day, 13))
        assertEquals(1, agendaOf(listOf(reminder), now, zone).today.size)
        assertEquals(0, agendaOf(listOf(reminder), at(day, 13, 1), zone).today.size)
    }

    @Test fun `it changes when the next event ends, or at midnight`() {
        val agenda = agendaOf(listOf(event("a", at(day, 11), at(day, 13)), event("b", at(day, 12), at(day, 15))), now, zone)
        assertEquals(3_600_000L, agenda.changesIn(now, zone))
        assertEquals(12 * 3_600_000L, Agenda().changesIn(now, zone))
    }

    @Test fun `the query covers both days, also when the clock changes`() {
        // Israel went back an hour on 2026-10-25, so that day has 25 hours.
        val range = agendaRange(at(LocalDate.of(2026, 10, 24), 12), zone)
        assertEquals(49 * 3_600_000L, range.last - range.first)
    }

    private fun agenda(
        today: Int,
        tomorrow: Int,
    ) = Agenda(
        List(today) { event("t$it", at(day, 13 + it), at(day, 14 + it)) },
        List(tomorrow) { event("m$it", at(day.plusDays(1), 8 + it), at(day.plusDays(1), 9 + it)) },
    )

    private fun lines(
        agenda: Agenda,
        height: Int,
    ) = agendaLines(agenda, height.toFloat(), textHeight = 20f, eventHeight = 30f)

    @Test fun `everything is shown when it fits`() {
        val lines = lines(agenda(2, 1), 130)
        assertEquals(5, lines.size)
        assertEquals(AgendaLine.Day(true), lines[0])
        assertEquals(AgendaLine.Day(false), lines[3])
    }

    @Test fun `a day without events has no title`() {
        assertEquals(AgendaLine.Day(false), lines(agenda(0, 2), 200).first())
        assertTrue(lines(agenda(2, 0), 200).none { it == AgendaLine.Day(false) })
    }

    @Test fun `what is left out is counted`() {
        val lines = lines(agenda(4, 3), 110)
        assertEquals(listOf(AgendaLine.Day(true), AgendaLine.More(5)), listOf(lines.first(), lines.last()))
        assertEquals(2, lines.count { it is AgendaLine.Event })
    }

    @Test fun `the lines never need more than the height`() {
        for (today in 0..5) {
            for (tomorrow in 0..5) {
                for (height in 0..300 step 7) {
                    val lines = lines(agenda(today, tomorrow), height)
                    assertTrue("$today $tomorrow $height", lines.sumOf { (if (it is AgendaLine.Event) 30 else 20).toInt() } <= height)
                    val shown = lines.count { it is AgendaLine.Event }
                    val more = lines.filterIsInstance<AgendaLine.More>().sumOf { it.count }
                    if (more > 0) assertEquals(today + tomorrow, shown + more)
                }
            }
        }
    }
}
