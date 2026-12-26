package com.ailauncher.app.domain.ranking

import android.app.Application
import com.ailauncher.app.domain.models.WeekendDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.util.Calendar.FRIDAY
import java.util.Calendar.MONDAY
import java.util.Calendar.SATURDAY
import java.util.Calendar.SUNDAY
import java.util.Calendar.THURSDAY
import java.util.Locale

/** Robolectric for the real ICU data behind android.icu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class WeekendTest {
    private fun days(tag: String) = Weekend.daysIn(Locale.forLanguageTag(tag))

    @Test fun `the weekend follows the region`() {
        assertEquals(setOf(FRIDAY, SATURDAY), days("he-IL"))
        assertEquals(setOf(FRIDAY, SATURDAY), days("ar-EG"))
        assertEquals(setOf(SATURDAY, SUNDAY), days("en-US"))
        assertEquals(setOf(SATURDAY, SUNDAY), days("de-DE"))
        assertEquals(setOf(SUNDAY), days("en-IN"))
        assertEquals(setOf(FRIDAY), days("fa-IR"))
    }

    @Test fun `the region decides, not the language`() {
        assertEquals(setOf(FRIDAY, SATURDAY), days("en-IL"))
        assertEquals(setOf(SATURDAY, SUNDAY), days("he-US"))
    }

    @Test fun `a locale without a region gets its language's main one`() {
        assertEquals(setOf(FRIDAY, SATURDAY), days("he"))
        // What java.util.Locale still calls Hebrew.
        assertEquals(setOf(FRIDAY, SATURDAY), Weekend.daysIn(Locale("iw", "IL")))
    }

    @Test fun `days may run over the end of the week`() {
        assertEquals(setOf(SATURDAY, SUNDAY), Weekend.daysFrom(SATURDAY, SUNDAY))
        assertEquals(setOf(THURSDAY, FRIDAY), Weekend.daysFrom(THURSDAY, FRIDAY))
        assertEquals(setOf(SUNDAY), Weekend.daysFrom(SUNDAY, SUNDAY))
        assertEquals(setOf(FRIDAY, SATURDAY, SUNDAY), Weekend.daysFrom(FRIDAY, SUNDAY))
    }

    @Test fun `a choice by hand overrules the region`() {
        assertTrue(Weekend.isWeekend(WeekendDays.SATURDAY_SUNDAY, SUNDAY, Locale.forLanguageTag("he-IL")))
        assertFalse(Weekend.isWeekend(WeekendDays.SATURDAY_SUNDAY, FRIDAY, Locale.forLanguageTag("he-IL")))
        assertTrue(Weekend.isWeekend(WeekendDays.AUTOMATIC, FRIDAY, Locale.forLanguageTag("he-IL")))
        assertFalse(Weekend.isWeekend(WeekendDays.AUTOMATIC, MONDAY, Locale.forLanguageTag("he-IL")))
    }

    @Test fun `the same days for java time`() {
        assertEquals(setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY), Weekend.days(WeekendDays.FRIDAY_SATURDAY, Locale.ROOT))
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), Weekend.days(WeekendDays.AUTOMATIC, Locale.FRANCE))
    }
}
