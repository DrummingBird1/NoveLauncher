package com.ailauncher.app.ui

import android.os.SystemClock

/**
 * v20: how long the splash stays. Until the first screen is composed (the settings being read is not
 * enough: composing takes another frame, which was empty), and then a moment longer for the wallpaper
 * picture, which showed up late over the theme's colour. A slow picture doesn't hold up the home screen.
 */
internal class SplashGate(
    private val now: () -> Long = SystemClock::uptimeMillis,
) {
    private var firstScreenAt: Long? = null

    /** A wallpaper picture is being read and isn't on the screen yet. */
    var wallpaperLoading = false

    fun onFirstScreen() {
        if (firstScreenAt == null) firstScreenAt = now()
    }

    fun stays(): Boolean = firstScreenAt.let { it == null || (wallpaperLoading && now() - it < MAX_PICTURE_WAIT_MS) }

    private companion object {
        const val MAX_PICTURE_WAIT_MS = 250L
    }
}
