package com.ailauncher.app.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.rememberLifecycleOwner
import kotlin.math.abs

/**
 * v20: a page of the launcher's pager, with a lifecycle of its own. The pager composes the next page
 * ahead of time and keeps it, so being composed says nothing about being seen. While no part of page
 * [index] shows, [LocalLifecycleOwner] stays below STARTED in it, and everything that collects or
 * repeats with the lifecycle waits. [isPageOnScreen] asks the same.
 */
@Composable
internal fun PageOnScreen(
    pager: PagerState,
    index: Int,
    content: @Composable () -> Unit,
) {
    val shows by remember(pager, index) {
        derivedStateOf { abs(index - pager.currentPage - pager.currentPageOffsetFraction) < 1f }
    }
    val owner = rememberLifecycleOwner(maxLifecycle = if (shows) Lifecycle.State.RESUMED else Lifecycle.State.CREATED)
    CompositionLocalProvider(LocalLifecycleOwner provides owner, content = content)
}

/** Whether the page this is on can be seen: some of it shows, and the launcher isn't behind another app. */
@Composable
internal fun isPageOnScreen(): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return state.isAtLeast(Lifecycle.State.STARTED)
}
