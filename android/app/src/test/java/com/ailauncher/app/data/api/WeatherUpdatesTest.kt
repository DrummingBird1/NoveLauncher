package com.ailauncher.app.data.api

import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherUpdatesTest {
    private val sunny = mockk<WeatherData>()
    private val rainy = mockk<WeatherData>()

    private var time = 1_000_000L
    private var located = false
    private var online: WeatherData? = sunny
    private var fetches = 0

    private val updates =
        WeatherUpdates(
            fetch = {
                fetches++
                online
            },
            hasLocation = { located },
            now = { time },
        )

    private fun minutes(n: Int) {
        time += n * 60_000L
    }

    @Test fun `a launcher that has been running for hours shows the weather of now`() =
        runTest {
            updates.refresh()
            online = rainy
            minutes(10)
            updates.refresh()
            assertSame(sunny, updates.weather.value)
            assertEquals(1, fetches)

            minutes(20)
            updates.refresh()
            assertSame(rainy, updates.weather.value)
        }

    @Test fun `allowing the location loads the weather of the place at once`() =
        runTest {
            updates.refresh()
            located = true
            online = rainy

            updates.refresh()

            assertSame(rainy, updates.weather.value)
        }

    @Test fun `without a network it isn't tried on every return to the launcher`() =
        runTest {
            online = null
            located = true
            repeat(5) { updates.refresh() }
            assertEquals(1, fetches)

            minutes(5)
            updates.refresh()
            assertEquals(2, fetches)
        }

    @Test fun `a failed load keeps the last weather for a while, not for a day`() =
        runTest {
            updates.refresh()
            online = null
            minutes(40)
            updates.refresh()
            assertSame(sunny, updates.weather.value)

            minutes(150)
            updates.refresh()
            assertNull(updates.weather.value)
        }

    @Test fun `a clock that was set back doesn't stop the updates`() =
        runTest {
            updates.refresh()
            online = rainy
            time -= 24 * 60 * 60_000L

            updates.refresh()

            assertSame(rainy, updates.weather.value)
        }

    @Test fun `when the load after allowing the location fails, the other place's weather goes and it is tried again`() =
        runTest {
            updates.refresh()
            located = true
            online = null
            updates.refresh()
            assertNull(updates.weather.value)

            online = rainy
            minutes(5)
            updates.refresh()
            assertSame(rainy, updates.weather.value)
        }

    @Test fun `a slow load for the place before doesn't replace the newer one`() =
        runTest {
            var answer = CompletableDeferred<WeatherData?>()
            val updates = WeatherUpdates({ answer.await() }, { located }, { time })
            val slow = answer
            launch(UnconfinedTestDispatcher(testScheduler)) { updates.refresh() }

            located = true
            answer = CompletableDeferred(rainy)
            updates.refresh()
            slow.complete(sunny)
            testScheduler.runCurrent()

            assertSame(rainy, updates.weather.value)
        }
}
