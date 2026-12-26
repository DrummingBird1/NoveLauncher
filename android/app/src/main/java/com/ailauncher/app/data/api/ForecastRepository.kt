package com.ailauncher.app.data.api

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** v20: the latest forecast there is, if any, and whether the attempt to renew it at [checkedAt] failed. */
data class ForecastState(
    val forecast: WeatherForecast?,
    val failed: Boolean,
    val checkedAt: Long,
)

/**
 * v20: the weather block's forecast. The last one is kept in a cache file, so the block has
 * something to show offline and doesn't go online more than once in [FRESH_MS]. Nothing is
 * fetched unless someone collects [forecast].
 */
@Singleton
class ForecastRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val service: WeatherService,
    ) {
        internal var clock: () -> Long = System::currentTimeMillis

        private val json = Json { ignoreUnknownKeys = true }
        private val file get() = File(context.cacheDir, "forecast.json")
        private var latest: WeatherForecast? = null

        fun forecast(): Flow<ForecastState> =
            flow {
                if (latest == null) latest = read()
                while (true) {
                    val age = latest?.let { clock() - it.fetchedAt }
                    if (age != null && age in 0 until FRESH_MS && latest?.forDevice == hasLocation()) {
                        emit(ForecastState(latest, failed = false, checkedAt = clock()))
                        delay(FRESH_MS - age)
                        continue
                    }
                    // What there is goes on screen first: the network may take seconds.
                    if (latest != null) emit(ForecastState(latest, failed = false, checkedAt = clock()))
                    val fetched = service.fetchForecast()?.copy(fetchedAt = clock())
                    if (fetched != null) {
                        latest = fetched
                        write(fetched)
                    }
                    emit(ForecastState(latest, failed = fetched == null, checkedAt = clock()))
                    delay(if (fetched == null) RETRY_MS else FRESH_MS)
                }
            }

        private suspend fun hasLocation() = withContext(Dispatchers.IO) { service.hasLocation() }

        private suspend fun read(): WeatherForecast? =
            withContext(Dispatchers.IO) {
                try {
                    json.decodeFromString(WeatherForecast.serializer(), file.readText())
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }

        private suspend fun write(forecast: WeatherForecast) =
            withContext(Dispatchers.IO) {
                try {
                    file.writeText(json.encodeToString(WeatherForecast.serializer(), forecast))
                } catch (_: IOException) {
                    // Only a cache: the block still has the forecast in memory.
                }
            }

        internal companion object {
            const val FRESH_MS = 30 * 60_000L
            const val RETRY_MS = 10 * 60_000L
        }
    }
