package com.ailauncher.app.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/** A screen whose state a test sets by hand. */
class FakeLifecycleOwner(
    state: Lifecycle.State,
) : LifecycleOwner {
    override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = state }

    fun moveTo(state: Lifecycle.State) {
        lifecycle.currentState = state
    }
}
