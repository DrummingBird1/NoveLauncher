package com.ailauncher.app.data.api

import android.content.Context
import androidx.annotation.StringRes
import com.ailauncher.app.R
import com.ailauncher.app.data.location.CoarseLocation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v7 FIX #2-3: Direct HTTP + kotlinx.serialization JsonObject parsing.
 * No Retrofit needed for a single endpoint. No need for Scalars converter.
 *
 * Open-Meteo API integration (free, no key required).
 *
 * v9: [descriptionRes] is a String resource id (not a localised String) so the same
 * cached/serialized WeatherData renders correctly after a locale change.
 */
@Serializable
data class WeatherData(
    val temperature: Double,
    val weatherCode: Int,
    val windSpeed: Double,
    val isDay: Int,
    @StringRes val descriptionRes: Int,
) {
    val icon: String get() = weatherIconFromCode(weatherCode, isDay == 1)

    companion object {
        @StringRes
        fun descriptionResFromCode(code: Int): Int =
            when (code) {
                0 -> R.string.weather_clear
                1, 2, 3 -> R.string.weather_partly_cloudy
                45, 48 -> R.string.weather_fog
                in 51..57 -> R.string.weather_drizzle
                in 61..67 -> R.string.weather_rain
                in 71..77, 85, 86 -> R.string.weather_snow
                in 80..82 -> R.string.weather_showers
                in 95..99 -> R.string.weather_storm
                else -> R.string.weather_unknown
            }

        fun weatherIconFromCode(
            code: Int,
            isDay: Boolean,
        ): String =
            when (code) {
                0 -> if (isDay) "☀️" else "🌙"
                1, 2 -> if (isDay) "⛅" else "☁️"
                3 -> "☁️"
                45, 48 -> "🌫️"
                in 51..57 -> "🌦️"
                in 61..67 -> "🌧️"
                in 71..77, 85, 86 -> "❄️"
                in 80..82 -> "⛈️"
                in 95..99 -> "⛈️"
                else -> "🌡️"
            }
    }
}

@Singleton
class WeatherService
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        // v9.3: test-only override point (production/Hilt never sets this, so it
        // always stays the real API) — lets WeatherServiceTest redirect requests to
        // a MockWebServer instead of the network. Written at most once, before any
        // fetchWeather() call, so there's no concurrent-mutation concern despite
        // being a var on a @Singleton.
        internal var baseUrl: String = "https://api.open-meteo.com"

        private val json =
            Json {
                ignoreUnknownKeys = true
                isLenient = true
            }

        /**
         * Whether [fetchWeather] will use the device's approximate location rather than the default city.
         * v20: the permission alone is not enough, since the phone may have no location to give.
         */
        fun hasLocation(): Boolean = CoarseLocation.lastKnown(context) != null

        suspend fun fetchWeather(
            lat: Double? = null,
            lon: Double? = null,
        ): WeatherData? =
            withContext(Dispatchers.IO) {
                try {
                    val root = request(lat, lon, "&current=temperature_2m,weather_code,wind_speed_10m,is_day") ?: return@withContext null
                    val current = root["current"]?.jsonObject ?: return@withContext null

                    val temp = current["temperature_2m"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@withContext null
                    val code = current["weather_code"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                    val wind = current["wind_speed_10m"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0
                    val isDay = current["is_day"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1

                    WeatherData(
                        temperature = temp,
                        weatherCode = code,
                        windSpeed = wind,
                        isDay = isDay,
                        descriptionRes = WeatherData.descriptionResFromCode(code),
                    )
                } catch (_: Exception) {
                    null
                }
            }

        /** v20: now, the next hours and the next days, for the same place as [fetchWeather]. Null on any failure. */
        suspend fun fetchForecast(): WeatherForecast? =
            withContext(Dispatchers.IO) {
                try {
                    // Read once, so that what the forecast says about its place is what was asked for.
                    val device = CoarseLocation.lastKnown(context)
                    request(device?.first, device?.second, FORECAST_QUERY)
                        ?.let { parseForecast(it, System.currentTimeMillis(), forDevice = device != null) }
                } catch (_: Exception) {
                    null
                }
            }

        /** One call to the API, or null when it doesn't answer with success. */
        private fun request(
            lat: Double?,
            lon: Double?,
            query: String,
        ): JsonObject? {
            val coords = if (lat != null && lon != null) lat to lon else CoarseLocation.lastKnownOrDefault(context)
            val urlStr = "$baseUrl/v1/forecast?latitude=${coords.first}&longitude=${coords.second}$query&timezone=auto"
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            return try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                if (conn.responseCode !in 200..299) return null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                json.parseToJsonElement(body).jsonObject
            } finally {
                conn.disconnect()
            }
        }
    }
