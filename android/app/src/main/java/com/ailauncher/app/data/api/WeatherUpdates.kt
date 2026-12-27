package com.ailauncher.app.data.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * v20: the weather on the home screen, and when to load it again. The home app's process can
 * live for days and used to show the weather of its start. [refresh] is cheap to call on
 * every return to the launcher.
 *
 * Not thread-safe: call [refresh] from one thread. [fetch] does its own switching.
 */
class WeatherUpdates(
    private val fetch: suspend () -> WeatherData?,
    private val hasLocation: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _weather = MutableStateFlow<WeatherData?>(null)
    val weather: StateFlow<WeatherData?> = _weather.asStateFlow()

    private var loadedAt: Long? = null
    private var triedAt: Long? = null
    private var triedWithLocation = false

    suspend fun refresh() {
        val start = now()
        val located = hasLocation()
        // The permission was given or taken away since (onboarding, the clock dialog, system
        // settings): at once, because this is the weather of another place.
        val moved = located != triedWithLocation
        val due = loadedAt.isOlderThan(TTL_MS, start) && triedAt.isOlderThan(RETRY_MS, start)
        if (!moved && !due) return
        triedAt = start
        triedWithLocation = located
        if (moved) loadedAt = null // so that a failure is tried again soon, and doesn't leave the other place's weather

        val data = fetch()
        if (located != triedWithLocation) return // moved again meanwhile: that load is the one that counts
        if (data != null) {
            _weather.value = data
            loadedAt = now()
        } else if (loadedAt.isOlderThan(KEEP_MS, start)) {
            _weather.value = null // no weather is better than yesterday's
        }
    }

    // Also when the clock was set back: a time in the future would block every load until then.
    private fun Long?.isOlderThan(
        age: Long,
        now: Long,
    ) = this == null || now - this !in 0 until age

    private companion object {
        const val TTL_MS = 30 * 60 * 1000L
        const val RETRY_MS = 5 * 60 * 1000L
        const val KEEP_MS = 3 * 60 * 60 * 1000L
    }
}
