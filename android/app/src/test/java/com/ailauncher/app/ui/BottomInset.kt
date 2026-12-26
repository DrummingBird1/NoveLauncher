package com.ailauncher.app.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Tells the page that the system covers its bottom [px]: with the navigation bar, or with the keyboard. */
fun AndroidComposeTestRule<*, out ComponentActivity>.coverBottom(
    px: Int,
    type: Int = WindowInsetsCompat.Type.navigationBars(),
) = cover(Insets.of(0, 0, 0, px), type)

/** The same at any side: the navigation buttons of a phone held sideways are at its left or right. */
fun AndroidComposeTestRule<*, out ComponentActivity>.cover(
    sides: Insets,
    type: Int = WindowInsetsCompat.Type.navigationBars(),
) {
    val insets =
        WindowInsetsCompat
            .Builder()
            .setInsets(type, sides)
            .setVisible(type, true)
            .build()
    runOnUiThread {
        val page = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        ViewCompat.dispatchApplyWindowInsets(page, insets)
    }
    waitForIdle()
}
