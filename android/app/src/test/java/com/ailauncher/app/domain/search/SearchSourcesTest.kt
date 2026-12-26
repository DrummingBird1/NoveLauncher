package com.ailauncher.app.domain.search

import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSourcesTest {
    private fun app(
        packageName: String,
        profile: AppProfile = AppProfile.PERSONAL,
    ) = RankedApp(
        app =
            AppInfo(
                packageName,
                packageName,
                null,
                AppCategory.UTILITIES,
                isSystemApp = false,
                installTime = 0,
                lastUpdateTime = 0,
                profile = profile,
            ),
        weightScore = 0f,
        usageMinutesToday = 0,
        launchCountToday = 0,
        lastUsedTimestamp = 0,
        smartFolder = AppCategory.UTILITIES,
    )

    private val apps = listOf(app("chat"), app("bank"), app("diary"), app("secret"), app("space", AppProfile.PRIVATE))
    private val hidden = HiddenAppsSettings(hiddenPackages = setOf("diary"), privateFolderPackages = setOf("secret"))

    private fun searchable(security: SecuritySettings) = appsWithSearchableShortcuts(apps, hidden, security).map { it.packageName }

    @Test fun `hidden, private and locked apps offer no shortcuts`() {
        val security = SecuritySettings(appLockMethod = LockMethod.PIN, appLockPin = "x", lockedAppPackages = setOf("bank"))

        assertEquals(listOf("chat"), searchable(security))
    }

    @Test fun `an app marked for locking while no lock is set opens freely, and so do its shortcuts`() {
        assertEquals(listOf("chat", "bank"), searchable(SecuritySettings(lockedAppPackages = setOf("bank"))))
    }

    @Test fun `any of the names can match, in either alphabet`() {
        val flashlight = listOf("פנס", "flashlight", "torch")

        listOf("פנס", "flash", "Torch").forEach { assertTrue(it, nameScore(it, flashlight) >= 90) }
        assertEquals(0, nameScore("camera", flashlight))
        assertEquals(0, nameScore("  ", flashlight))
        assertEquals(0, nameScore("x", emptyList()))
    }

    @Test fun `one or two letters match only the start of a word`() {
        val names = listOf("New message")

        assertTrue(nameScore("me", names) > 0)
        assertEquals(0, nameScore("ss", names))
        assertTrue(nameScore("ssa", names) > 0)
    }

    @Test fun `a word of two consonants does not match everything that sounds like it`() {
        val alarm = listOf("התראה חדשה בשעון המעורר", "alarm", "שעון מעורר")
        val timer = listOf("טיימר חדש", "timer")
        val saver = listOf("חיסכון בסוללה", "battery saver")

        assertEquals("a message", 0, nameScore("הודעה", alarm + timer))
        listOf("ביט", "בית", "וואט").forEach { assertEquals(it, 0, nameScore(it, saver)) }
        assertEquals("on the way to photos", 0, nameScore("תמו", timer))
        // Three do go by the sound, and letters that are in the name always count.
        assertTrue(nameScore("טימר", timer) > 0)
        assertTrue(nameScore("עון", alarm) > 0)
    }

    @Test fun `a guess at a typo is not enough here`() {
        assertTrue(SearchMatcher.score("meszage", "New message") > 0)
        assertEquals(0, nameScore("meszage", listOf("New message")))
    }
}
