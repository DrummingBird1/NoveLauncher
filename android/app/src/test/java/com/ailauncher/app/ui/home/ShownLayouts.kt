package com.ailauncher.app.ui.home

import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** What a mocked view model answers for the layout on screen, following its [layout] and, for the id, [layouts]. */
fun shownFlow(
    layout: StateFlow<HomeLayout?>,
    layouts: StateFlow<HomeLayouts?> = MutableStateFlow(null),
): StateFlow<ShownLayout?> {
    fun shown(
        now: HomeLayout?,
        all: HomeLayouts?,
    ) = now?.let { ShownLayout(it, all?.activeId ?: HomeLayouts.MAIN) }
    return combine(layout, layouts, ::shown)
        .stateIn(CoroutineScope(Dispatchers.Unconfined), SharingStarted.Eagerly, shown(layout.value, layouts.value))
}
