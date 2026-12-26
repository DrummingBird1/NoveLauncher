package com.ailauncher.app.domain.models

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCopiesTest {
    private fun copy(
        profile: AppProfile,
        packageName: String = "com.example.mail",
    ) = AppInfo(packageName, "Mail", null, AppCategory.WORK, false, 0L, 0L, "Main", profile, profile.ordinal.toLong())

    private val personal = copy(AppProfile.PERSONAL)
    private val work = copy(AppProfile.WORK)

    @Test fun `a personal app can always be hidden`() {
        assertTrue(personal.canBeHidden(listOf(personal, work)))
    }

    @Test fun `a work app can be hidden only when that hides no other copy`() {
        assertFalse(work.canBeHidden(listOf(personal, work)))
        assertTrue(work.canBeHidden(listOf(work, copy(AppProfile.PERSONAL, "com.other"))))
        // Two activities of the same work app are still one copy.
        assertTrue(work.canBeHidden(listOf(work, work.copy(activityName = "Second"))))
    }

    @Test fun `a private app can't be hidden, its section shows it anyway`() {
        assertFalse(copy(AppProfile.PRIVATE).canBeHidden(emptyList()))
    }
}
