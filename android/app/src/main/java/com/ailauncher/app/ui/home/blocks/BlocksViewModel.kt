package com.ailauncher.app.ui.home.blocks

import androidx.lifecycle.ViewModel
import com.ailauncher.app.data.api.ForecastRepository
import com.ailauncher.app.data.battery.BatteryReader
import com.ailauncher.app.data.calendar.CalendarRepository
import com.ailauncher.app.data.media.NowPlayingReader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * v20: the sources behind the information blocks. Each is a cold flow, collected only by its
 * block while that block is on a visible page, so an unused one costs nothing.
 */
@HiltViewModel
class BlocksViewModel
    @Inject
    constructor(
        val battery: BatteryReader,
        val music: NowPlayingReader,
        val forecasts: ForecastRepository,
        val calendar: CalendarRepository,
    ) : ViewModel()
