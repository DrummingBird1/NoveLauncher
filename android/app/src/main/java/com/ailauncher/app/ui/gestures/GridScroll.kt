package com.ailauncher.app.ui.gestures

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * v20: how far a grid page is scrolled. A page that fits the screen has nothing that scrolls, and then
 * [state] can't be asked: before its first use it says it can always go on, and after the phone was on
 * its side it still has the limits from there. So the grid itself sets [scrolls].
 */
@Stable
class GridScroll(
    val state: ScrollState,
) {
    var scrolls by mutableStateOf(false)

    val canScrollForward: Boolean get() = scrolls && state.canScrollForward

    val canScrollBackward: Boolean get() = scrolls && state.canScrollBackward
}

@Composable
fun rememberGridScroll(): GridScroll {
    val state = rememberScrollState()
    return remember(state) { GridScroll(state) }
}
