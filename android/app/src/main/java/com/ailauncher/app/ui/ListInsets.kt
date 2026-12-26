package com.ailauncher.app.ui

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.unit.dp
import java.util.WeakHashMap

/** v20: what covers the bottom of a list: the keyboard and, if [bars], the system's navigation bar. */
@Composable
fun listInsets(bars: Boolean = true): WindowInsets {
    val keyboard = WindowInsets.ime
    return (if (bars) keyboard.union(WindowInsets.navigationBars) else keyboard).only(WindowInsetsSides.Bottom)
}

/** Lets the last row scroll clear of [listInsets], with a little room under it. */
@Composable
fun listPadding(bars: Boolean = true): PaddingValues = listInsets(bars).add(WindowInsets(bottom = 16.dp)).asPaddingValues()

/** v20: what covers the sides of a page on a phone held sideways: the three buttons, or the camera's cutout. */
@Composable
fun sideInsets(): WindowInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)

/** How many fields in each window need its keyboard as an inset. One may leave while another stays. */
private val keyboardAsInset = WeakHashMap<Window, Int>()

/**
 * While [active], asks for the keyboard to be reported as an inset; Android 10 and older do that in
 * this mode only. Otherwise a covered text field slides up, as it does by default. That has to be
 * asked for by name: a window told "unspecified" keeps the mode it has.
 */
@Composable
fun KeyboardAsInset(active: Boolean = true) {
    val window = LocalActivity.current?.window ?: return
    if (!active) return
    DisposableEffect(window) {
        keyboardAsInset.merge(window, 1, Int::plus)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose {
            // Null once the last one leaves.
            val left = keyboardAsInset.computeIfPresent(window) { _, users -> (users - 1).takeIf { it > 0 } }
            if (left == null) window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
        }
    }
}
