package com.ailauncher.app.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

/**
 * v20: hands [packages] to [onSeen] once each time they come into view: the user is on their
 * page ([onThisPage]) and the launcher is in front. It used to be every return to the
 * launcher, whatever page was open, with more apps than the block had room for.
 */
@Composable
internal fun SeenEffect(
    packages: List<String>,
    onThisPage: Boolean,
    onSeen: (List<String>) -> Unit,
) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val inView = onThisPage && packages.isNotEmpty() && state.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(inView) { if (inView) onSeen(packages) }
}
