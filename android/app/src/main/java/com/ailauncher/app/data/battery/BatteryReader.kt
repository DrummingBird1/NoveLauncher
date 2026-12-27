package com.ailauncher.app.data.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/** v20: [minutesToFull] is null when the system has no estimate, which is common. */
data class BatteryState(
    val percent: Int,
    val charging: Boolean = false,
    val full: Boolean = false,
    val minutesToFull: Int? = null,
) {
    val low: Boolean get() = !charging && !full && percent <= LOW_PERCENT

    private companion object {
        const val LOW_PERCENT = 15
    }
}

/** From the raw values of ACTION_BATTERY_CHANGED; null on a device that reports no battery. */
internal fun batteryState(
    level: Int,
    scale: Int,
    status: Int,
    millisToFull: Long,
): BatteryState? {
    if (level < 0 || scale <= 0) return null
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
    return BatteryState(
        percent = (level * 100 / scale).coerceIn(0, 100),
        charging = charging,
        full = status == BatteryManager.BATTERY_STATUS_FULL,
        minutesToFull = if (charging && millisToFull > 0) ceil(millisToFull / 60_000.0).toInt() else null,
    )
}

/** v20: listens to the battery only while someone collects [state]. No permission is involved. */
@Singleton
class BatteryReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun state(): Flow<BatteryState?> =
            callbackFlow {
                val receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(
                            receiverContext: Context,
                            intent: Intent,
                        ) {
                            trySend(read(intent))
                        }
                    }
                // Sticky: registering returns the present state.
                val now =
                    ContextCompat.registerReceiver(
                        context,
                        receiver,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        ContextCompat.RECEIVER_NOT_EXPORTED,
                    )
                if (now != null) trySend(read(now))
                awaitClose { context.unregisterReceiver(receiver) }
            }.conflate().distinctUntilChanged()

        private fun read(intent: Intent): BatteryState? =
            batteryState(
                level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN),
                millisToFull =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining() ?: -1
                    } else {
                        -1
                    },
            )
    }
