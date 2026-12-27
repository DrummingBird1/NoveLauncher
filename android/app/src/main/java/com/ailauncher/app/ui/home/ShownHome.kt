package com.ailauncher.app.ui.home

import androidx.annotation.MainThread
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.ownId
import com.ailauncher.app.domain.home.shown
import com.ailauncher.app.domain.home.shownId
import com.ailauncher.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v20: the layout on screen. Its parts come from one value, so they never disagree for a frame:
 * item ids are only unique inside one layout.
 */
data class ShownLayout(
    val layout: HomeLayout,
    val id: String = HomeLayouts.MAIN,
    /** Whether this screen has this layout of its own, and it may be wider than the others. */
    val own: Boolean = false,
    /** Changes when what is drawn must be made anew. Always empty while no screen has a layout of its own. */
    val viewKey: String = "",
    val shape: ScreenShape = ScreenShape.NORMAL,
)

private fun HomeLayouts.shownOn(shape: ScreenShape): ShownLayout {
    val id = shownId(shape)
    return ShownLayout(shown(shape), id, ownId(shape) != null, if (screens.isEmpty()) "" else id, shape)
}

/**
 * v20: which home layout is on screen. [HomeLayouts.activeId] is not the answer to that: a screen
 * can have a layout of its own. Turning the phone changes it, but not under the user's hands.
 */
@Singleton
class ShownHome
    @Inject
    constructor(
        settings: SettingsRepository,
    ) {
        private val inUse = MutableStateFlow<ScreenShape?>(null)
        private var measured: ScreenShape? = null
        private val holders = mutableSetOf<Any>()

        /** The kind of screen in use; null until the first measurement. */
        val shape: StateFlow<ScreenShape?> = inUse.asStateFlow()

        /** Before the first measurement this is the upright phone's. */
        val now: ScreenShape get() = inUse.value ?: ScreenShape.NORMAL

        /** Null before the first layout is stored. */
        val shown: Flow<ShownLayout?> =
            combine(settings.homeLayoutsFlow, inUse) { all, shape -> all?.shownOn(shape ?: ScreenShape.NORMAL) }.distinctUntilChanged()

        @MainThread fun measured(shape: ScreenShape) {
            measured = shape
            apply()
        }

        /** While anyone holds, [shape] keeps its value; the last measurement applies when the last one lets go. */
        @MainThread fun hold(
            who: Any,
            on: Boolean,
        ) {
            if (on) holders += who else holders -= who
            apply()
        }

        private fun apply() {
            if (holders.isEmpty() || inUse.value == null) inUse.value = measured
        }
    }
