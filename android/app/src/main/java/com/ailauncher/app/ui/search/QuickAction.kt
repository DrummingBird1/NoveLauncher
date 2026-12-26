package com.ailauncher.app.ui.search

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import com.ailauncher.app.R
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.openOutside
import com.ailauncher.app.ui.sayNothingOpens
import timber.log.Timber

/**
 * v20: things to do that search offers. An app can't switch Wi-Fi, Bluetooth or battery saver by
 * itself, so those open the system's own panel or page. [words] are other names to find it by.
 */
enum class QuickAction(
    @StringRes val label: Int,
    @StringRes val words: Int,
    val icon: ImageVector,
) {
    WIFI(R.string.search_action_wifi, R.string.search_action_wifi_words, Icons.Rounded.Wifi),
    BLUETOOTH(R.string.search_action_bluetooth, R.string.search_action_bluetooth_words, Icons.Rounded.Bluetooth),
    FLASHLIGHT(R.string.search_action_flashlight, R.string.search_action_flashlight_words, Icons.Rounded.FlashlightOn),
    ALARM(R.string.search_action_alarm, R.string.search_action_alarm_words, Icons.Rounded.Alarm),
    TIMER(R.string.search_action_timer, R.string.search_action_timer_words, Icons.Rounded.Timer),
    BATTERY_SAVER(R.string.search_action_battery_saver, R.string.search_action_battery_saver_words, Icons.Rounded.BatterySaver),
    ;

    fun names(resources: Resources): List<String> = listOf(resources.getString(label)) + resources.getString(words).split(',')

    fun isAvailable(context: Context): Boolean =
        if (this == FLASHLIGHT) {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
        } else {
            intent(context) != null
        }

    fun run(context: Context) {
        if (this != FLASHLIGHT) return open(context)
        try {
            toggleFlashlight(context)
        } catch (e: Exception) {
            Timber.w(e, "The flashlight could not be reached")
            sayUnavailable(context)
        }
    }

    /** Behind the lock of the app that opens: a locked Settings or clock asks for its code here too. */
    private fun open(context: Context) {
        val page = intent(context)
        val app = page?.resolveActivity(context.packageManager)?.packageName ?: return context.sayNothingOpens()
        context.findLauncherActivity()?.prompter?.beforeOpening(app) { context.openOutside(page) }
    }

    /** The first of the ways to do it that this phone has. */
    private fun intent(context: Context): Intent? =
        when (this) {
            WIFI -> {
                listOfNotNull(
                    Settings.Panel.ACTION_WIFI.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q },
                    Settings.ACTION_WIFI_SETTINGS,
                )
            }

            BLUETOOTH -> {
                listOf(Settings.ACTION_BLUETOOTH_SETTINGS)
            }

            FLASHLIGHT -> {
                emptyList()
            }

            // Without a time, both open the clock app where one is chosen.
            ALARM -> {
                listOf(AlarmClock.ACTION_SET_ALARM, AlarmClock.ACTION_SHOW_ALARMS)
            }

            TIMER -> {
                listOf(AlarmClock.ACTION_SET_TIMER)
            }

            BATTERY_SAVER -> {
                listOf(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            }
        }.map(::Intent).firstOrNull { it.resolveActivity(context.packageManager) != null }
}

/**
 * Turns the light on if it is off, and off if it is on, whoever turned it on. The camera service
 * tells which it is as soon as it is asked; none of this needs the camera permission.
 */
private fun toggleFlashlight(context: Context) {
    val cameras = context.getSystemService(CameraManager::class.java)
    val light =
        cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return sayUnavailable(context)
    val callback =
        object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(
                cameraId: String,
                enabled: Boolean,
            ) {
                if (cameraId != light) return
                cameras.unregisterTorchCallback(this)
                try {
                    cameras.setTorchMode(light, !enabled)
                } catch (e: Exception) {
                    Timber.w(e, "The flashlight could not be switched")
                    sayUnavailable(context)
                }
            }

            // The camera is in use.
            override fun onTorchModeUnavailable(cameraId: String) {
                if (cameraId != light) return
                cameras.unregisterTorchCallback(this)
                sayUnavailable(context)
            }
        }
    cameras.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
}

private fun sayUnavailable(context: Context) = Toast.makeText(context, R.string.search_action_unavailable, Toast.LENGTH_SHORT).show()
