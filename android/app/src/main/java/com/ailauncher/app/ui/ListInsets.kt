package com.ailauncher.app.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.unit.dp

/** v20: what covers the bottom of a list: the keyboard and, if [bars], the system's navigation bar. */
@Composable
fun listInsets(bars: Boolean = true): WindowInsets {
    val keyboard = WindowInsets.ime
    return (if (bars) keyboard.union(WindowInsets.navigationBars) else keyboard).only(WindowInsetsSides.Bottom)
}

/** Lets the last row scroll clear of [listInsets], with a little room under it. */
@Composable
fun listPadding(bars: Boolean = true): PaddingValues = listInsets(bars).add(WindowInsets(bottom = 16.dp)).asPaddingValues()

/**
 * While [active], asks for the keyboard to be reported as an inset; Android 10 and older do that in
 * this mode only. The activity as a whole keeps its default, which slides a covered text field up.
 */
@Composable
fun KeyboardAsInset(active: Boolean = true) {
    val window = LocalActivity.current?.window ?: return
    if (!active) return
    DisposableEffect(window) {
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED) }
    }
}
