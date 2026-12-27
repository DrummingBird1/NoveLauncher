package com.ailauncher.app.data.news

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** A feed's date (RSS or Atom) as the reader writes dates, in their time zone. One that can't be read stays as it came. */
fun newsDate(
    raw: String,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val at =
        listOf(DateTimeFormatter.RFC_1123_DATE_TIME, DateTimeFormatter.ISO_DATE_TIME)
            .firstNotNullOfOrNull { format -> runCatching { ZonedDateTime.parse(raw.trim(), format) }.getOrNull() }
            ?: return raw
    return DateTimeFormatter
        .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale)
        .format(at.withZoneSameInstant(zone))
}
