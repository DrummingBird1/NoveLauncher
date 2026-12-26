package com.ailauncher.app.domain.ranking

import android.icu.util.ULocale
import com.ailauncher.app.domain.models.WeekendDays
import java.time.DayOfWeek
import java.util.Calendar
import java.util.Locale

/** v20: whether a day is part of the weekend, by the user's choice or by the region of the phone. */
object Weekend {
    /** [phoneLocale] is the phone's own locale; the language picked inside the app says nothing about the region. */
    fun isWeekend(
        choice: WeekendDays,
        dayOfWeek: Int,
        phoneLocale: Locale,
    ): Boolean = dayOfWeek in (choice.days ?: daysIn(phoneLocale))

    /** The same days for java.time. [Calendar] counts from Sunday = 1. */
    fun days(
        choice: WeekendDays,
        phoneLocale: Locale,
    ): Set<DayOfWeek> = (choice.days ?: daysIn(phoneLocale)).mapTo(mutableSetOf()) { DayOfWeek.of((it + 5) % 7 + 1) }

    /** ICU's weekend for a locale. One without a region ("he") gets that of its language's main region. */
    fun daysIn(locale: Locale): Set<Int> {
        val week =
            android.icu.util.Calendar
                .getInstance(ULocale.forLocale(locale))
                .weekData
        return daysFrom(week.weekendOnset, week.weekendCease)
    }

    /** The days from [first] to [last], which may run over the end of the week (Saturday 7 → Sunday 1). */
    internal fun daysFrom(
        first: Int,
        last: Int,
    ): Set<Int> {
        val length = (last - first + 7) % 7 + 1
        return (0 until length).map { (first - 1 + it) % 7 + 1 }.toSet()
    }
}
