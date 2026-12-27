package com.ailauncher.app.domain.models

import androidx.annotation.StringRes
import com.ailauncher.app.R
import kotlinx.serialization.Serializable
import java.util.Calendar

/** v20: the days the ranking treats as the weekend. [days] are [Calendar] day numbers, null for the phone's region. */
@Serializable enum class WeekendDays(
    @StringRes val nameRes: Int,
    val days: Set<Int>?,
) {
    AUTOMATIC(R.string.weekend_automatic, null),
    FRIDAY_SATURDAY(R.string.weekend_friday_saturday, setOf(Calendar.FRIDAY, Calendar.SATURDAY)),
    SATURDAY_SUNDAY(R.string.weekend_saturday_sunday, setOf(Calendar.SATURDAY, Calendar.SUNDAY)),
    FRIDAY(R.string.weekend_friday, setOf(Calendar.FRIDAY)),
    SUNDAY(R.string.weekend_sunday, setOf(Calendar.SUNDAY)),
}
