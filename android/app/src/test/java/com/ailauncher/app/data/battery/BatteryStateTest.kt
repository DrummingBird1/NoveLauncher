package com.ailauncher.app.data.battery

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryStateTest {
    private val charging = BatteryManager.BATTERY_STATUS_CHARGING
    private val discharging = BatteryManager.BATTERY_STATUS_DISCHARGING

    @Test fun `the level is a share of the scale`() {
        assertEquals(50, batteryState(100, 200, discharging, -1)?.percent)
        assertEquals(100, batteryState(101, 100, discharging, -1)?.percent)
    }

    @Test fun `no battery is no state`() {
        assertNull(batteryState(-1, 100, charging, -1))
        assertNull(batteryState(50, 0, charging, -1))
    }

    @Test fun `time to full only while charging and only if known, rounded up`() {
        assertEquals(46, batteryState(50, 100, charging, 45 * 60_000L + 1)?.minutesToFull)
        assertNull(batteryState(50, 100, charging, -1)?.minutesToFull)
        assertNull(batteryState(50, 100, charging, 0)?.minutesToFull)
        assertNull(batteryState(50, 100, discharging, 60_000)?.minutesToFull)
    }

    @Test fun `low is not low while it charges`() {
        assertTrue(batteryState(10, 100, discharging, -1)!!.low)
        assertFalse(batteryState(10, 100, charging, -1)!!.low)
        assertFalse(batteryState(16, 100, discharging, -1)!!.low)
    }
}
