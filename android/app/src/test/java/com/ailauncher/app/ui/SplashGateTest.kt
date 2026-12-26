package com.ailauncher.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashGateTest {
    private var time = 1_000L
    private val gate = SplashGate { time }

    @Test fun `it stays until there is a screen to show`() {
        time += 60_000
        assertTrue(gate.stays())

        gate.onFirstScreen()
        assertFalse(gate.stays())
    }

    @Test fun `it waits for the wallpaper picture`() {
        gate.wallpaperLoading = true
        gate.onFirstScreen()
        assertTrue(gate.stays())

        gate.wallpaperLoading = false
        assertFalse(gate.stays())
    }

    @Test fun `a slow picture doesn't hold up the home screen`() {
        gate.wallpaperLoading = true
        gate.onFirstScreen()
        time += 200
        gate.onFirstScreen() // composed again: the wait doesn't start over
        time += 200

        assertFalse(gate.stays())
    }
}
