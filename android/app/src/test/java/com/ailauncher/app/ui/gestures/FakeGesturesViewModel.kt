package com.ailauncher.app.ui.gestures

import com.ailauncher.app.domain.gestures.GestureTargets
import com.ailauncher.app.domain.models.SmartControlSettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow

/** For showing an app's long-press sheet without Hilt, with its line for a swipe on the icon. */
fun fakeGesturesViewModel(
    settings: SmartControlSettings = SmartControlSettings(),
    targets: GestureTargets? = null,
): GesturesViewModel =
    mockk(relaxed = true) {
        every { this@mockk.settings } returns MutableStateFlow(settings)
        every { this@mockk.targets } returns MutableStateFlow(targets)
        every { lockedApps } returns MutableStateFlow(emptySet())
    }
