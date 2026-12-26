package com.ailauncher.app.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** v20: the weather at [time] (epoch seconds). */
@Serializable
data class HourForecast(
    val time: Long,
    val temperature: Double,
    val weatherCode: Int,
    val isDay: Boolean = true,
)

/** v20: one day, as days since 1970-01-01 in the place's own time zone. */
@Serializable
data class DayForecast(
    val epochDay: Long,
    val weatherCode: Int,
    val high: Double,
    val low: Double,
)

/**
 * v20: a forecast as fetched at [fetchedAt] (epoch milliseconds). It holds weather codes, not
 * string resource ids, since it is kept in a file that outlives an app update. [forDevice] says
 * whether it is for the phone's approximate location or for the default city.
 */
@Serializable
data class WeatherForecast(
    val now: HourForecast,
    val hours: List<HourForecast>,
    val days: List<DayForecast>,
    val fetchedAt: Long,
    val utcOffsetSeconds: Int = 0,
    val forDevice: Boolean = false,
)

/** What a forecast says at a given moment. [outdated] means the time it was fetched should be shown. */
data class ForecastView(
    val now: HourForecast,
    val today: DayForecast?,
    val hours: List<HourForecast>,
    val days: List<DayForecast>,
    val outdated: Boolean,
)

private const val OUTDATED_AFTER_MS = 90 * 60_000L
private const val SECONDS_IN_DAY = 86_400L

/**
 * The part of the forecast that is still ahead at [atMillis]. Once it is [ForecastView.outdated],
 * "now" is what was forecast for this hour rather than an old measurement. Null when even the
 * forecast has run out.
 */
fun WeatherForecast.viewAt(atMillis: Long): ForecastView? {
    val seconds = atMillis / 1000
    // A clock that was set back must not make an old forecast look new.
    val outdated = atMillis - fetchedAt !in 0..OUTDATED_AFTER_MS
    val current = if (outdated) hours.lastOrNull { it.time <= seconds && seconds - it.time < 3_600 } else now
    val today = Math.floorDiv(seconds + utcOffsetSeconds, SECONDS_IN_DAY)
    return ForecastView(
        now = current ?: return null,
        today = days.firstOrNull { it.epochDay == today },
        hours = hours.filter { it.time > seconds },
        days = days.filter { it.epochDay > today },
        outdated = outdated,
    )
}

internal const val FORECAST_QUERY =
    "&current=temperature_2m,weather_code,is_day" +
        "&hourly=temperature_2m,weather_code,is_day&forecast_hours=48" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=7" +
        "&timeformat=unixtime"

/** Reads Open-Meteo's answer to [FORECAST_QUERY]. A gap in the hours or days is skipped; without "current" there is no forecast. */
internal fun parseForecast(
    root: JsonObject,
    fetchedAt: Long,
    forDevice: Boolean,
): WeatherForecast? {
    val current = root["current"]?.jsonObject ?: return null
    val offset = root["utc_offset_seconds"]?.jsonPrimitive?.intOrNull ?: 0
    val hourly = root["hourly"]?.jsonObject
    val daily = root["daily"]?.jsonObject
    return WeatherForecast(
        now =
            HourForecast(
                time = current["time"]?.jsonPrimitive?.longOrNull ?: (fetchedAt / 1000),
                temperature = current["temperature_2m"]?.jsonPrimitive?.doubleOrNull ?: return null,
                weatherCode = current["weather_code"]?.jsonPrimitive?.intOrNull ?: 0,
                isDay = current["is_day"]?.jsonPrimitive?.intOrNull != 0,
            ),
        hours =
            hourly.column("time").indices.mapNotNull { i ->
                HourForecast(
                    time = hourly.column("time")[i].jsonPrimitive.longOrNull ?: return@mapNotNull null,
                    temperature = hourly.number("temperature_2m", i) ?: return@mapNotNull null,
                    weatherCode = hourly.number("weather_code", i)?.toInt() ?: 0,
                    isDay = hourly.number("is_day", i) != 0.0,
                )
            },
        days =
            daily.column("time").indices.mapNotNull { i ->
                val midnight = daily.column("time")[i].jsonPrimitive.longOrNull ?: return@mapNotNull null
                DayForecast(
                    epochDay = Math.floorDiv(midnight + offset, SECONDS_IN_DAY),
                    weatherCode = daily.number("weather_code", i)?.toInt() ?: 0,
                    high = daily.number("temperature_2m_max", i) ?: return@mapNotNull null,
                    low = daily.number("temperature_2m_min", i) ?: return@mapNotNull null,
                )
            },
        fetchedAt = fetchedAt,
        utcOffsetSeconds = offset,
        forDevice = forDevice,
    )
}

private fun JsonObject?.column(name: String): JsonArray = this?.get(name)?.jsonArray ?: JsonArray(emptyList())

private fun JsonObject?.number(
    name: String,
    index: Int,
): Double? = column(name).getOrNull(index)?.jsonPrimitive?.doubleOrNull
