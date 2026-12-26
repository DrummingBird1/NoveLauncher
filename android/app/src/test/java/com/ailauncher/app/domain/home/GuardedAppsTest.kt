package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SecuritySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardedAppsTest {
    private val calendars = listOf("google", "samsung")

    @Test fun `hidden, private and locked apps are silent, others are not`() {
        val guarded =
            GuardedApps(HiddenAppsSettings(setOf("hidden"), setOf("private")), SecuritySettings(lockedAppPackages = setOf("locked")))
        assertEquals(listOf("other"), listOf("hidden", "private", "locked", "other").filterNot(guarded::silences))
    }

    @Test fun `while the list of locked apps can't be read every app counts as locked`() {
        val unreadable = GuardedApps(HiddenAppsSettings(), SecuritySettings().withLostCode(LockScope.APPS))
        assertTrue(unreadable.silences("other"))
        assertTrue(unreadable.hidesEvents(calendars.toSet()))

        val onlyTheCodeIsLost = SecuritySettings(lockedAppPackages = setOf("locked")).withLostCode(LockScope.APPS)
        assertFalse(GuardedApps(HiddenAppsSettings(), onlyTheCodeIsLost).silences("other"))
    }

    @Test fun `a locked calendar app keeps events off the home screen, a hidden spare one does not`() {
        val apps = calendars.toSet()
        assertFalse(GuardedApps(hidden = setOf("samsung")).hidesEvents(apps))
        assertTrue(GuardedApps(hidden = apps).hidesEvents(apps))
        assertTrue(GuardedApps(locked = setOf("google")).hidesEvents(apps))
        assertTrue(GuardedApps(privateFolder = setOf("google")).hidesEvents(apps))
        assertFalse(GuardedApps(hidden = setOf("x"), locked = setOf("y")).hidesEvents(emptySet()))
    }

    @Test fun `the default app answers for itself`() {
        assertEquals("google", GuardedApps(locked = setOf("samsung")).appToUnlock("google", calendars))
        assertEquals("google", GuardedApps(privateFolder = setOf("samsung")).appToUnlock("google", calendars))
    }

    @Test fun `a locked app in the system's chooser is unlocked first`() {
        assertEquals("samsung", GuardedApps(locked = setOf("samsung")).appToUnlock("android", calendars))
        assertEquals("android", GuardedApps(locked = setOf("other")).appToUnlock("android", calendars))
    }

    @Test fun `an app in the private folder does not open, not from the chooser either`() {
        assertNull(GuardedApps(privateFolder = setOf("google")).appToUnlock("google", calendars))
        assertNull(GuardedApps(privateFolder = setOf("samsung")).appToUnlock("android", calendars))
        assertNull(GuardedApps(privateFolder = setOf("google"), locked = setOf("google")).appToUnlock("google", calendars))
    }

    @Test fun `hidden apps do not open when there are no others, a hidden default one still does`() {
        assertNull(GuardedApps(hidden = calendars.toSet()).appToUnlock("google", calendars))
        assertEquals("google", GuardedApps(hidden = setOf("google")).appToUnlock("google", calendars))
    }
}
