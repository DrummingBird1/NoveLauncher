package com.ailauncher.app.ui.home.blocks

import org.junit.Assert.assertEquals
import org.junit.Test

class AppToUnlockTest {
    private val calendars = listOf("google", "samsung")

    @Test fun `the default app answers for itself`() {
        assertEquals("google", appToUnlock("google", calendars, locked = setOf("samsung")))
    }

    @Test fun `a locked app in the system's chooser is unlocked first`() {
        assertEquals("samsung", appToUnlock("android", calendars, locked = setOf("samsung")))
        assertEquals("android", appToUnlock("android", calendars, locked = setOf("other")))
    }
}
