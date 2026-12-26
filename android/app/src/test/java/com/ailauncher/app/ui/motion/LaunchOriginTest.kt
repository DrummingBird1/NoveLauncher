package com.ailauncher.app.ui.motion

import android.app.Activity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LaunchOriginTest {
    private val decor =
        Robolectric
            .buildActivity(Activity::class.java)
            .setup()
            .get()
            .window.decorView

    @Test fun `only a recent touch opens an app from its place`() {
        val origin = LaunchOrigin()
        assertNull(origin.reveal(decor, 0, 100))

        origin.touched(200f, 300f, 1_000)

        assertNotNull(origin.reveal(decor, 1_100, 100))
        assertNull(origin.reveal(decor, 1_000 + LaunchOrigin.FRESH_MS + 1, 100))
    }
}
