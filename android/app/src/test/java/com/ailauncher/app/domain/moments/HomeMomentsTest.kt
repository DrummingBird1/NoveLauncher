package com.ailauncher.app.domain.moments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class HomeMomentsTest {
    private val israel = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
    private val usual = MomentSettings().switchedOn(israel)

    /** 2026-12-20 is a Sunday. */
    private fun on(
        day: DayOfWeek,
        time: String,
    ): LocalDateTime = LocalDateTime.parse("2026-12-${20 + day.value % 7}T$time")

    private fun MomentSettings.idAt(
        now: LocalDateTime,
        resting: Boolean = false,
    ) = at(now, resting)?.id

    @Test fun `off by default, and switching on fills in the usual moments once`() {
        assertNull(MomentSettings().at(on(DayOfWeek.MONDAY, "10:00"), resting = false))

        val mine = usual.without("morning")
        assertEquals(mine.moments, mine.copy(enabled = false).switchedOn(israel).moments)
    }

    @Test fun `a day goes from morning through work to evening`() {
        val sunday = DayOfWeek.SUNDAY
        assertNull(usual.idAt(on(sunday, "05:59")))
        assertEquals("morning", usual.idAt(on(sunday, "06:00")))
        assertEquals("morning", usual.idAt(on(sunday, "08:59")))
        assertEquals("work", usual.idAt(on(sunday, "09:00")))
        assertEquals("evening", usual.idAt(on(sunday, "17:00")))
        assertNull(usual.idAt(on(sunday, "23:00")))
    }

    @Test fun `working days follow the weekend of the place`() {
        val america = MomentSettings().switchedOn(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))

        assertNull(usual.idAt(on(DayOfWeek.FRIDAY, "10:00")))
        assertEquals("work", america.idAt(on(DayOfWeek.FRIDAY, "10:00")))
        assertEquals("work", usual.idAt(on(DayOfWeek.SUNDAY, "10:00")))
        assertNull(america.idAt(on(DayOfWeek.SUNDAY, "10:00")))
    }

    @Test fun `a moment past midnight belongs to the day it started on`() {
        val night = HomeMoment("night", days = setOf(DayOfWeek.THURSDAY.value), start = 22 * 60, end = 2 * 60)
        val settings = MomentSettings(enabled = true, moments = listOf(night))

        assertEquals("night", settings.idAt(on(DayOfWeek.THURSDAY, "23:59")))
        assertEquals("night", settings.idAt(on(DayOfWeek.FRIDAY, "00:00")))
        assertEquals("night", settings.idAt(on(DayOfWeek.FRIDAY, "01:59")))
        assertNull(settings.idAt(on(DayOfWeek.FRIDAY, "02:00")))
        assertNull(settings.idAt(on(DayOfWeek.THURSDAY, "01:00")))
        assertNull(settings.idAt(on(DayOfWeek.FRIDAY, "23:00")))
    }

    @Test fun `the same start and end mean the whole day`() {
        val holiday = HomeMoment("day", days = setOf(DayOfWeek.TUESDAY.value), start = 8 * 60, end = 8 * 60)
        val settings = MomentSettings(enabled = true, moments = listOf(holiday))

        assertNull(settings.idAt(on(DayOfWeek.TUESDAY, "07:59")))
        assertEquals("day", settings.idAt(on(DayOfWeek.TUESDAY, "08:00")))
        assertEquals("day", settings.idAt(on(DayOfWeek.WEDNESDAY, "07:59")))
        assertNull(settings.idAt(on(DayOfWeek.WEDNESDAY, "08:00")))
    }

    @Test fun `a short moment inside a long one shows, and then the long one is back`() {
        val settings = usual.with(HomeMoment("gym", start = 12 * 60, end = 13 * 60))

        assertEquals("work", settings.idAt(on(DayOfWeek.MONDAY, "11:59")))
        assertEquals("gym", settings.idAt(on(DayOfWeek.MONDAY, "12:30")))
        assertEquals("work", settings.idAt(on(DayOfWeek.MONDAY, "13:00")))
    }

    @Test fun `Shabbat comes before the hours of the day, and only while it lasts`() {
        assertEquals("shabbat", usual.idAt(on(DayOfWeek.FRIDAY, "17:30"), resting = true))
        assertEquals("evening", usual.idAt(on(DayOfWeek.FRIDAY, "17:30"), resting = false))

        val off = usual.with(usual.moments.last().copy(enabled = false))
        assertEquals("evening", off.idAt(on(DayOfWeek.FRIDAY, "17:30"), resting = true))
    }

    @Test fun `a pinned moment stays, whatever the time, also on Shabbat`() {
        val pinned = usual.copy(pinnedId = "work")

        assertEquals("work", pinned.idAt(on(DayOfWeek.SATURDAY, "03:00"), resting = true))
        assertEquals("evening", pinned.without("work").idAt(on(DayOfWeek.MONDAY, "18:00")))
        assertNull(pinned.without("work").pinnedId)
    }

    @Test fun `the hour that a clock change repeats or skips is an ordinary hour`() {
        val settings = MomentSettings(enabled = true, moments = listOf(HomeMoment("early", start = 60, end = 3 * 60)))
        val zone = ZoneId.of("Asia/Jerusalem")
        val skipped = ZonedDateTime.of(2027, 3, 26, 1, 59, 0, 0, zone)

        assertEquals("early", settings.idAt(skipped.toLocalDateTime()))
        assertNull(settings.idAt(skipped.plusMinutes(1).toLocalDateTime()))
    }

    @Test fun `a deleted layout sends its moments back to the main one`() {
        val settings = usual.with(usual.moments[1].copy(layoutId = "gone")).with(usual.moments[2].copy(layoutId = "kept"))

        assertEquals(listOf(null, null, "kept", null), settings.keepingLayouts(setOf("kept")).moments.map { it.layoutId })
    }
}
