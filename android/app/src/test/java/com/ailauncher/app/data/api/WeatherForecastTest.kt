package com.ailauncher.app.data.api

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.location.CoarseLocation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class WeatherForecastTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var server: MockWebServer
    private lateinit var service: WeatherService

    // 2026-07-14 12:20 in Tel Aviv (UTC+3).
    private val day = LocalDate.of(2026, 7, 14)
    private val offset = 3 * 3600
    private val midnight = day.toEpochDay() * 86_400 - offset
    private val now = (midnight + 12 * 3600 + 1200) * 1000

    /** Open-Meteo's shape for FORECAST_QUERY: 48 hours from the present one and 7 days, as unix times. */
    private val answer: String
        get() {
            val hours = (12 until 60).map { midnight + it * 3600 }
            val days = (0 until 7).map { midnight + it * 86_400 }
            return """
                {"latitude":32.0871,"utc_offset_seconds":$offset,"timezone":"Asia/Jerusalem",
                 "current":{"time":${midnight + 12 * 3600 + 900},"interval":900,"temperature_2m":30.6,"weather_code":1,"is_day":1},
                 "hourly":{"time":$hours,"temperature_2m":${hours.indices.map { 20.0 + it }},
                   "weather_code":${hours.map { 3 }},"is_day":${hours.map { 0 }}},
                 "daily":{"time":$days,"weather_code":${days.map { 0 }},"temperature_2m_max":${days.indices.map { 31.0 + it }},
                   "temperature_2m_min":${days.indices.map { 21.0 + it }}}}
                """.trimIndent()
        }

    private fun forecast() = parseForecast(Json.parseToJsonElement(answer).jsonObject, now, forDevice = false)!!

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        service = WeatherService(context).apply { baseUrl = server.url("/").toString().trimEnd('/') }
        File(context.cacheDir, "forecast.json").delete()
    }

    @After fun tearDown() {
        server.shutdown()
    }

    @Test fun `reads the present, the hours and the days`() {
        val forecast = forecast()
        assertEquals(30.6, forecast.now.temperature, 0.001)
        assertTrue(forecast.now.isDay)
        assertEquals(48, forecast.hours.size)
        assertFalse(forecast.hours.first().isDay)
        assertEquals((0L until 7).map { day.toEpochDay() + it }, forecast.days.map { it.epochDay })
    }

    @Test fun `a gap in the numbers is skipped`() {
        val broken = answer.replace("\"temperature_2m\":[20.0, 21.0,", "\"temperature_2m\":[20.0, null,")
        assertEquals(47, parseForecast(Json.parseToJsonElement(broken).jsonObject, now, false)!!.hours.size)
    }

    @Test fun `fresh, it shows the measurement and what is ahead`() {
        val view = forecast().viewAt(now)!!
        assertFalse(view.outdated)
        assertEquals(30.6, view.now.temperature, 0.001)
        assertEquals(midnight + 13 * 3600, view.hours.first().time)
        assertEquals(day.toEpochDay(), view.today?.epochDay)
        assertEquals(day.toEpochDay() + 1, view.days.first().epochDay)
    }

    @Test fun `hours later it shows what was forecast for this hour, and says it is old`() {
        val view = forecast().viewAt(now + 14 * 3_600_000L)!!
        assertTrue(view.outdated)
        assertEquals(34.0, view.now.temperature, 0.001)
        assertEquals(day.toEpochDay() + 1, view.today?.epochDay)
        assertEquals(midnight + 27 * 3600, view.hours.first().time)
    }

    @Test fun `once the forecast has run out there is nothing to show`() {
        assertNull(forecast().viewAt(now + 60 * 3_600_000L))
    }

    @Test fun `a clock set back does not make it look new`() {
        val old = forecast()
        assertNull(old.viewAt(now - 5 * 3_600_000L))
    }

    @Test fun `it is fetched once, kept in a file, and used again without the network`() =
        runBlocking {
            server.enqueue(MockResponse().setBody(answer))
            val first = ForecastRepository(context, service).apply { clock = { now } }
            assertFalse(first.forecast().first().failed)
            assertNotNull(first.forecast().first().forecast)
            assertEquals(1, server.requestCount)

            // A new process, ten minutes later.
            val second = ForecastRepository(context, service).apply { clock = { now + 600_000 } }
            assertEquals(
                30.6,
                second
                    .forecast()
                    .first()
                    .forecast!!
                    .now.temperature,
                0.001,
            )
            assertEquals(1, server.requestCount)
        }

    @Test fun `offline, the old one stays and the failure is told`() =
        runBlocking {
            server.enqueue(MockResponse().setBody(answer))
            ForecastRepository(context, service).apply { clock = { now } }.forecast().first()
            server.enqueue(MockResponse().setResponseCode(503))
            val later = ForecastRepository(context, service).apply { clock = { now + 3_600_000 } }
            val states = later.forecast().take(2).toList()
            assertEquals(listOf(false, true), states.map { it.failed })
            assertEquals(now, states.last().forecast?.fetchedAt)
        }

    @Test fun `with nothing at all it says so`() =
        runBlocking {
            server.enqueue(MockResponse().setResponseCode(500))
            val state = ForecastRepository(context, service).apply { clock = { now } }.forecast().first()
            assertTrue(state.failed)
            assertNull(state.forecast)
        }

    @Test fun `the forecast file holds no coordinates`() =
        runBlocking {
            server.enqueue(MockResponse().setBody(answer))
            ForecastRepository(context, service).apply { clock = { now } }.forecast().first()
            val stored = File(context.cacheDir, "forecast.json").readText()
            assertFalse(stored, stored.contains("latitude") || stored.contains("32.08"))
        }

    @Test fun `location allowed but unknown is the default city, and is asked again once it is known`() =
        runBlocking {
            shadowOf(context).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
            repeat(2) { server.enqueue(MockResponse().setBody(answer)) }
            val repository = ForecastRepository(context, service).apply { clock = { now } }
            assertEquals(
                false,
                repository
                    .forecast()
                    .first()
                    .forecast
                    ?.forDevice,
            )
            assertTrue(server.takeRequest().path!!.contains("latitude=${CoarseLocation.DEFAULT_LAT}&"))

            // Still fresh, but it was for another place.
            val berlin =
                Location(LocationManager.NETWORK_PROVIDER).apply {
                    latitude = 52.5
                    longitude = 13.4
                }
            shadowOf(context.getSystemService(LocationManager::class.java)).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, berlin)
            assertEquals(
                listOf(false, true),
                repository
                    .forecast()
                    .take(2)
                    .toList()
                    .map { it.forecast?.forDevice },
            )
            assertTrue(server.takeRequest().path!!.contains("latitude=52.5&"))
        }

    @Test fun `the time of the update carries the date once it is not today's`() {
        val zone: ZoneId = ZoneOffset.ofTotalSeconds(offset)
        val text = { at: Long ->
            com.ailauncher.app.ui.home.blocks
                .updatedAt(now, at, true, Locale.ENGLISH, zone)
        }
        assertEquals("12:20", text(now + 3_600_000))
        assertEquals("14.7, 12:20", text(now + 24 * 3_600_000))
    }
}
