package com.ailauncher.app.domain.moments

import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.NamedLayout
import com.ailauncher.app.domain.home.delete
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.RankedApp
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

    private val grid = HomeLayout()
    private val layouts = HomeLayouts(grid, listOf("mine", "office", "calm").map { NamedLayout(it, it, grid) })
    private val work = HomeMoment("work", layoutId = "office")
    private val evening = HomeMoment("evening", layoutId = "calm")
    private val plain = HomeMoment("morning")

    @Test fun `a moment with its own layout opens it, and afterwards the one that was open is back`() {
        val mine = layouts.switchTo("mine")!!
        val atWork = mine.during(work)!!
        assertEquals("office", atWork.activeId)
        assertNull("coming back during it changes nothing", atWork.during(work))

        val inTheEvening = atWork.during(evening)!!
        assertEquals("calm", inTheEvening.activeId)
        assertEquals(mine, inTheEvening.during(plain))
        assertEquals(mine, inTheEvening.during(null))
    }

    @Test fun `moments without a layout of their own never touch the open one`() {
        assertNull(layouts.during(plain))
        assertNull(layouts.during(null))
        assertNull(layouts.during(HomeMoment("x", layoutId = "deleted since")))
    }

    @Test fun `a layout opened by hand stays for the rest of the moment and after it`() {
        val atWork = layouts.during(work)!!
        val byHand = atWork.switchTo("mine")!!
        assertNull(byHand.during(work))
        assertEquals("mine", byHand.during(null)!!.activeId)

        // Back to the moment's own layout: that is no choice of what comes after it.
        assertEquals("mine", byHand.switchTo("office")!!.during(null)!!.activeId)
    }

    @Test fun `picking the moment that is on opens its layout again, and what comes after it stays`() {
        val byHand = layouts.during(work)!!.switchTo("mine")!!
        val picked = byHand.during(work, picked = true)!!
        assertEquals("office", picked.activeId)
        assertEquals("mine", picked.during(null)!!.activeId)
        assertNull(picked.during(work, picked = true))
    }

    @Test fun `a moment whose layout is open already still ends`() {
        val arranging = layouts.switchTo("office")!!
        assertEquals(HomeLayouts.MAIN, arranging.during(work)!!.during(null)!!.activeId)

        // The same when another moment was on, and the layout was opened by hand during it.
        val early = layouts.during(work)!!.switchTo("calm")!!
        assertEquals(HomeLayouts.MAIN, early.during(evening)!!.during(null)!!.activeId)
    }

    @Test fun `someone without the Jewish calendar isn't shown the Shabbat moment`() {
        assertEquals(listOf("morning", "work", "evening"), usual.shown(shabbatUsed = false).map { it.id })
        assertEquals(usual.moments, usual.shown(shabbatUsed = true))
    }

    @Test fun `values the settings page can't draw are put right`() {
        val odd = HomeMoment("work", start = 1500, end = -1, days = setOf(0, 1, 7, 8))
        val moment =
            MomentSettings(moments = listOf(odd, odd.copy(name = "again")))
                .sanitized()
                .moments
                .single()
        assertEquals(HomeMoment("work", start = 1439, end = 0, days = setOf(1, 7)), moment)
        assertEquals(usual, usual.sanitized())
    }

    @Test fun `a moment that is given another layout shows it on the next return`() =
        assertEquals("calm", layouts.during(work)!!.during(work.copy(layoutId = "calm"))!!.activeId)

    @Test fun `when the usual layout was deleted meanwhile, the main one is back`() {
        val atWork = layouts.switchTo("mine")!!.during(work)!!
        assertEquals(HomeLayouts.MAIN, atWork.delete("mine")!!.during(null)!!.activeId)
    }

    private fun app(
        name: String,
        category: AppCategory,
        lastUsed: Long = 1,
    ) = RankedApp(
        AppInfo(name, name, null, category, isSystemApp = false, installTime = 0, lastUpdateTime = 0),
        weightScore = 0f,
        usageMinutesToday = 0,
        launchCountToday = 0,
        lastUsedTimestamp = lastUsed,
        smartFolder = category,
    )

    @Test fun `a moment's categories take up to half of the suggestions`() {
        val ranked =
            listOf(app("chat", AppCategory.SOCIAL), app("phone", AppCategory.UTILITIES), app("game", AppCategory.GAMES)) +
                listOf("mail", "docs", "sheets").map { app(it, AppCategory.WORK) }

        fun first(
            count: Int,
            vararg categories: AppCategory,
        ) = ranked.suggestingFirst(categories.toSet(), count).map { it.app.label }

        assertEquals(listOf("chat", "phone", "game", "mail"), first(4))
        assertEquals(listOf("mail", "docs", "chat", "phone"), first(4, AppCategory.WORK))
        assertEquals("nothing is lost", 6, first(9, AppCategory.WORK).distinct().size)
    }

    @Test fun `an app that was never used isn't put first, unless nothing is known about any`() {
        val used = app("chat", AppCategory.SOCIAL)
        val never = app("docs", AppCategory.WORK, lastUsed = 0)
        val work = setOf(AppCategory.WORK)

        assertEquals(listOf("chat", "docs"), listOf(used, never).suggestingFirst(work, 2).map { it.app.label })
        val unknown = used.copy(lastUsedTimestamp = 0)
        assertEquals(listOf("docs", "chat"), listOf(unknown, never).suggestingFirst(work, 2).map { it.app.label })
    }
}
