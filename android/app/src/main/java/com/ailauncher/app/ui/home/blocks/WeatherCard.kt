package com.ailauncher.app.ui.home.blocks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ailauncher.app.R
import com.ailauncher.app.data.api.DayForecast
import com.ailauncher.app.data.api.ForecastState
import com.ailauncher.app.data.api.ForecastView
import com.ailauncher.app.data.api.HourForecast
import com.ailauncher.app.data.api.WeatherData
import com.ailauncher.app.data.api.viewAt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Everything the card and its dialog need, already worked out for this moment. */
internal class WeatherText(
    val view: ForecastView,
    /** "Updated 14:05", only when the forecast isn't fresh. */
    val updated: String?,
    val hourOf: (HourForecast) -> String,
    val dayOf: (DayForecast) -> String,
)

@Composable
internal fun weatherText(
    state: ForecastState,
    use24Hour: Boolean,
): WeatherText? {
    val locale = LocalConfiguration.current.locales[0]
    val forecast = state.forecast ?: return null
    val view = remember(state) { forecast.viewAt(state.checkedAt) } ?: return null
    // The hours of the place the forecast is for; the time of the update is this phone's.
    val place = ZoneOffset.ofTotalSeconds(forecast.utcOffsetSeconds)
    val hours = DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h a", locale)
    val updated = if (state.failed || view.outdated) updatedAt(forecast.fetchedAt, state.checkedAt, use24Hour, locale) else null
    return WeatherText(
        view = view,
        updated = updated?.let { stringResource(R.string.weather_updated, it) },
        hourOf = { Instant.ofEpochSecond(it.time).atOffset(place).format(hours) },
        dayOf = { LocalDate.ofEpochDay(it.epochDay).dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale) },
    )
}

/** The time alone for today, with the date for an older day. */
internal fun updatedAt(
    fetchedAt: Long,
    now: Long,
    use24Hour: Boolean,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val then = Instant.ofEpochMilli(fetchedAt).atZone(zone)
    val sameDay = then.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val time = if (use24Hour) "HH:mm" else "h:mm a"
    return then.format(DateTimeFormatter.ofPattern(if (sameDay) time else "d.M, $time", locale))
}

/** v20: null [state] is a block still waiting for its first forecast. */
@Composable
internal fun WeatherCard(
    state: ForecastState?,
    use24Hour: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    BlockCard(onClick, onLongClick) { room ->
        val text = state?.let { weatherText(it, use24Hour) }
        if (text == null) {
            if (state != null) BlockMessage(Icons.Rounded.CloudOff, stringResource(R.string.weather_unavailable), room)
            return@BlockCard
        }
        val view = text.view
        if (room.narrow) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                // The picture keeps its size with a large font, so that the number still fits.
                WeatherIcon(view.now, with(LocalDensity.current) { 18.dp.toSp() }, described = true)
                Text(
                    degrees(view.now.temperature),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            return@BlockCard
        }
        val stacked = room.height >= HEADER + HOURS + GAP
        val beside = !stacked && room.height >= HOURS && room.width >= 280
        Column(verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WeatherHeader(text, room.twoLines, Modifier.weight(1f))
                if (beside) Hours(text, count = ((room.width - 150) / HOUR_WIDTH).toInt())
            }
            if (stacked) {
                Hours(text, count = (room.width / HOUR_WIDTH).toInt(), Modifier.fillMaxWidth())
                val days = ((room.height - HEADER - HOURS - GAP * 2) / DAY_HEIGHT).toInt()
                if (days > 0) Column { view.days.take(days).forEach { DayRow(it, text) } }
            }
        }
    }
}

@Composable
private fun WeatherHeader(
    text: WeatherText,
    twoLines: Boolean,
    modifier: Modifier = Modifier,
) {
    val view = text.view
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WeatherIcon(view.now, 26.sp, described = false)
        Text(degrees(view.now.temperature), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        val description = stringResource(WeatherData.descriptionResFromCode(view.now.weatherCode))
        val range = view.today?.let { stringResource(R.string.weather_high_low, degrees(it.high), degrees(it.low)) }
        // An old forecast says so before anything else.
        val second = text.updated ?: range
        Column {
            if (twoLines || text.updated == null) WeatherLine(description, MaterialTheme.colorScheme.onSurface)
            if (second != null && (twoLines || text.updated != null)) WeatherLine(second, quietText)
        }
    }
}

@Composable
private fun WeatherLine(
    text: String,
    color: androidx.compose.ui.graphics.Color,
) = Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun Hours(
    text: WeatherText,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.SpaceBetween) {
        text.view.hours
            .take(count)
            .forEach { HourColumn(it, text) }
    }
}

@Composable
private fun HourColumn(
    hour: HourForecast,
    text: WeatherText,
    modifier: Modifier = Modifier,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.widthIn(min = 44.dp)) {
        Text(text.hourOf(hour), style = MaterialTheme.typography.labelSmall, color = quietText, maxLines = 1)
        WeatherIcon(hour, 16.sp, described = true)
        Text(degrees(hour.temperature), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun DayRow(
    day: DayForecast,
    text: WeatherText,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text.dayOf(day),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        WeatherIcon(HourForecast(0, day.high, day.weatherCode), 14.sp, described = true)
        Text(
            stringResource(R.string.weather_high_low, degrees(day.high), degrees(day.low)),
            style = MaterialTheme.typography.bodySmall,
            color = quietText,
            maxLines = 1,
        )
    }
}

/** An emoji, read out as the weather it stands for, or not at all where the words are next to it. */
@Composable
private fun WeatherIcon(
    hour: HourForecast,
    size: TextUnit,
    described: Boolean,
) {
    val description = stringResource(WeatherData.descriptionResFromCode(hour.weatherCode))
    Text(
        WeatherData.weatherIconFromCode(hour.weatherCode, hour.isDay),
        fontSize = size,
        lineHeight = size * 1.2f,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics { if (described) contentDescription = description },
    )
}

/** Isolated, or a right-to-left text moves the minus sign to the other side of the number. */
internal fun degrees(temperature: Double): String = "\u2066${temperature.roundToInt()}°\u2069"

/** v20: the whole forecast. [note] is where the default city can be swapped for the phone's own location. */
@Composable
internal fun WeatherDialog(
    state: ForecastState?,
    use24Hour: Boolean,
    onDismiss: () -> Unit,
    note: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.block_weather)) },
        text = { WholeForecast(state, use24Hour, note) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
internal fun WholeForecast(
    state: ForecastState?,
    use24Hour: Boolean,
    note: @Composable () -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val text = state?.let { weatherText(it, use24Hour) }
        if (text == null) {
            Text(stringResource(R.string.weather_unavailable))
        } else {
            WeatherHeader(text, twoLines = true)
            // An hour or a day is one stop for a screen reader. On the card the card itself is.
            val oneStop = Modifier.semantics(mergeDescendants = true) {}
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                text.view.hours
                    .take(24)
                    .forEach { HourColumn(it, text, oneStop) }
            }
            Column { text.view.days.forEach { DayRow(it, text, oneStop) } }
        }
        note()
    }
}

// Heights and widths at the normal font size, to work out what fits.
private const val HEADER = 36f
private const val HOURS = 54f
private const val GAP = 6f
private const val HOUR_WIDTH = 50f
private const val DAY_HEIGHT = 24f
