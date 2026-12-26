package com.ailauncher.app.data

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.ClockStyle
import com.ailauncher.app.domain.models.LauncherFont
import com.ailauncher.app.domain.models.WeekendDays
import com.ailauncher.app.domain.repository.ImportResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * v9: exercises SettingsRepository's import/export + atomicity logic against a real
 * (temp-file) DataStore via Robolectric. SettingsRepository was made DataStore-
 * injectable for exactly this — each test gets its own store so there's no cross-test
 * bleed or "multiple DataStores for one file" error.
 *
 * Scope note: AndroidKeyStore is unavailable in the Robolectric JVM, so SecureCrypto's
 * encrypt() falls back to plain JSON here. These tests therefore cover the
 * import/export/blanking *logic* — they do NOT verify the AES-GCM encryption itself,
 * which requires an on-device (instrumented) test. The fallback is deliberate and is
 * what makes the round-trip assertions valid regardless of keystore availability.
 *
 * `application = Application::class` stops Robolectric from booting the real
 * @HiltAndroidApp AILauncherApp (whose onCreate would NPE without the Hilt graph).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var dsScope: CoroutineScope
    private lateinit var ds: DataStore<Preferences>
    private lateinit var repo: SettingsRepository

    @Before fun setUp() {
        dsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        ds =
            PreferenceDataStoreFactory.create(scope = dsScope) {
                File(tmp.root, "settings_${System.nanoTime()}.preferences_pb")
            }
        repo = SettingsRepository(ApplicationProvider.getApplicationContext(), ds)
    }

    @After fun tearDown() {
        dsScope.cancel()
    }

    @Test fun `export then import round-trips non-secret settings`() =
        runBlocking {
            repo.saveAppearance(AppearanceSettings(iconSizeDp = 72, gridColumns = 5))
            repo.saveBackup(BackupSettings(nasAddress = "https://nas.local", nasUsername = "u"))
            val json = repo.exportAllSettings()

            repo.resetAll()
            assertEquals("reset should restore the default icon size", 56, repo.appearanceFlow.first().iconSizeDp)

            assertEquals(ImportResult.OK, repo.importAllSettings(json))
            assertEquals(72, repo.appearanceFlow.first().iconSizeDp)
            assertEquals(5, repo.appearanceFlow.first().gridColumns)
            assertEquals("https://nas.local", repo.backupFlow.first().nasAddress)
        }

    @Test fun `export never contains the NAS password`() =
        runBlocking {
            repo.saveBackup(
                BackupSettings(nasAddress = "https://nas.local", nasUsername = "u", nasPassword = "hunter2"),
            )
            val json = repo.exportAllSettings()
            assertFalse("exportAllSettings must blank nasPassword", json.contains("hunter2"))
        }

    @Test fun `malformed import returns false and leaves state intact`() =
        runBlocking {
            repo.saveAppearance(AppearanceSettings(iconSizeDp = 64))
            assertEquals(ImportResult.INVALID, repo.importAllSettings("{ not valid json"))
            assertEquals(64, repo.appearanceFlow.first().iconSizeDp)
        }

    @Test fun `saved backup round-trips its password in the live store`() =
        runBlocking {
            // Within the live DataStore (not the portable export) the password must
            // survive a save/load cycle so the NAS backup can actually authenticate.
            repo.saveBackup(BackupSettings(nasAddress = "https://nas.local", nasPassword = "hunter2"))
            assertEquals("hunter2", repo.backupFlow.first().nasPassword)
        }

    // Settings fields deleted after 10.0.0 (they had no UI and no effect) are still in
    // every stored group and every backup written by 10.0.0 and earlier. The Json has
    // ignoreUnknownKeys, so those groups must still decode — a decode failure would
    // silently reset the whole group to its defaults. Each group below also carries a
    // non-default value that survived, so a fallback to defaults fails the test.
    private val oldAppearance =
        """
        {"iconSizeDp":64,"appFont":"HEEBO","folderFont":"RUBIK","uiFont":"ASSISTANT",
         "clock":{"fontSize":72,"showSearch":false,"showReminders":true,"clockStyle":"ANALOG","analogSize":200},
         "wallpaper":{"mode":"SINGLE","entries":[],"dimOnScroll":true,"lockScreenSameAsHome":false,
                      "lockScreenWallpaper":{"id":"w1","uri":"content://w1","brightness":1.0}},
         "lockScreen":{"customEnabled":true,"showClock":true,"alwaysOnDisplay":false,"aodBrightness":0.3,
                       "clockFont":"RUBIK","clockColor":"#FFFFFF"},
         "searchBar":{"visible":true,"heightDp":48,"cornerRadius":24,"showMicButton":true,
                      "showCameraButton":false,"backgroundColor":"","textColor":""},
         "sortAppsByCategory":false,
         "categoryTabs":{"enabled":true,"showBottomTabs":true,"categoryIconSize":24,"categoryFontSize":11,
                         "customCategories":[{"id":"c1","name":"Mine","iconName":"star","packages":["a.b"]}]}}
        """.trimIndent()
    private val oldPages =
        """
        {"pageLayouts":{"home":{"pageId":"home","showTopBar":false,"showBottomDock":true,
                                "dockApps":["com.a","com.b"],"gridColumns":5}}}
        """.trimIndent()
    private val oldSmartControl =
        """
        {"voiceControlEnabled":true,"gesturesEnabled":true,"doubleTapToSleep":false,"pinchToOverview":true,
         "shakeToSearch":true,"smartScreenOff":true,"hapticFeedback":false,"longPressAction":"hide",
         "homeButtonDoubleTap":"search","reduceMotion":true}
        """.trimIndent()
    private val oldAdaptive = """{"autoDetect":true,"tabletColumns":7,"scaleUi":1.2}"""
    private val oldHidden = """{"hiddenPackages":["h.x"],"privateFolderPackages":["p.x"],"privateFolderLocked":false}"""
    private val oldOnboarding = """{"completed":true,"currentStep":3,"lastSeenVersionCode":13}"""
    private val oldSecurity = """{"lockedAppPackages":["l.x"],"personalZoneLockMethod":"PIN","personalZonePin":"abc"}"""

    private suspend fun assertOldValuesSurvived(zonePin: String) {
        val a = repo.appearanceFlow.first()
        assertEquals(64, a.iconSizeDp)
        assertEquals(LauncherFont.HEEBO, a.appFont)
        assertEquals(LauncherFont.RUBIK, a.folderFont)
        assertEquals(LauncherFont.ASSISTANT, a.uiFont)
        assertEquals(72, a.clock.fontSize)
        assertEquals(ClockStyle.ANALOG, a.clock.clockStyle)
        assertEquals(200, a.clock.analogSize)
        assertTrue(a.wallpaper.dimOnScroll)
        assertEquals(
            listOf("com.a", "com.b"),
            repo.pagesFlow
                .first()
                .pageLayouts["home"]
                ?.dockApps,
        )
        val smart = repo.smartControlFlow.first()
        assertFalse(smart.hapticFeedback)
        assertTrue(smart.reduceMotion)
        assertEquals("upgrading follows the phone's region", WeekendDays.AUTOMATIC, smart.weekend)
        assertEquals(7, repo.adaptiveDisplayFlow.first().tabletColumns)
        assertEquals(setOf("p.x"), repo.hiddenAppsFlow.first().privateFolderPackages)
        assertEquals(13, repo.onboardingFlow.first().lastSeenVersionCode)
        val sec = repo.securityFlow.first()
        assertEquals(setOf("l.x"), sec.lockedAppPackages)
        assertEquals(zonePin, sec.personalZonePin)
    }

    @Test fun `stored settings that still carry removed fields decode`() =
        runBlocking {
            // Raw JSON written straight into the store, the way 10.0.0 left it. Security
            // goes in as plain JSON, which the legacy path still reads (no AndroidKeyStore here).
            ds.edit {
                it[stringPreferencesKey("appearance")] = oldAppearance
                it[stringPreferencesKey("pages")] = oldPages
                it[stringPreferencesKey("smart_control")] = oldSmartControl
                it[stringPreferencesKey("adaptive_display")] = oldAdaptive
                it[stringPreferencesKey("hidden_apps")] = oldHidden
                it[stringPreferencesKey("onboarding")] = oldOnboarding
                it[stringPreferencesKey("security")] = oldSecurity
            }
            assertOldValuesSurvived(zonePin = "abc")
        }

    @Test fun `old backups that still carry removed fields import`() =
        runBlocking {
            val backup =
                """
                {"appearance":$oldAppearance,"pages":$oldPages,"security":$oldSecurity,
                 "smartControl":$oldSmartControl,"adaptiveDisplay":$oldAdaptive,
                 "hiddenApps":$oldHidden,"onboarding":$oldOnboarding}
                """.trimIndent()
            // A code in the form of 10.x doesn't come along (see ImportExportTest).
            assertEquals(ImportResult.OK_SET_LOCKS_AGAIN, repo.importAllSettings(backup))
            assertOldValuesSurvived(zonePin = "")
        }

    private val grid =
        HomeLayout(columns = 5, rows = 7)
            .add("home", HomeContent.Block(HomeBlock.CLOCK), 3, 2)!!
            .add("home", HomeContent.Widget(5, "p/w"), 2, 2)!!
            .add("home", HomeContent.Folder("כסף", listOf(AppRef("bit"), AppRef("bank", ".Main", 10))))!!
            .add("home", HomeContent.Shortcut("chrome", "s1", "Site"))!!
            .add(HomeLayout.DOCK, HomeContent.App(AppRef("phone")))!!

    @Test fun `the home grid is null until saved, then round-trips through export`() =
        runBlocking {
            assertNull(repo.homeLayoutFlow.first())
            repo.saveHomeLayout(grid)
            assertEquals(grid, repo.homeLayoutFlow.first())
            val json = repo.exportAllSettings()
            val encrypted = repo.exportAllSettingsEncrypted("pw")

            repo.resetAll()
            assertNull(repo.homeLayoutFlow.first())
            assertEquals(ImportResult.OK, repo.importAllSettings(json))
            assertEquals(grid, repo.homeLayoutFlow.first())

            repo.resetAll()
            assertEquals(ImportResult.OK, repo.importAllSettingsEncrypted(encrypted, "pw"))
            assertEquals(grid, repo.homeLayoutFlow.first())
        }

    @Test fun `restoring a pre-11 backup keeps an arranged grid and rebuilds an untouched one`() =
        runBlocking {
            val old = repo.exportAllSettings().replace(Regex(",\\s*\"homeLayout\": null"), "")
            assertFalse(old.contains("homeLayout"))
            repo.saveHomeLayout(grid)
            assertEquals(ImportResult.OK, repo.importAllSettings(old))
            assertEquals(grid, repo.homeLayoutFlow.first())

            repo.saveHomeLayout(HomeLayout().add("home", HomeContent.Block(HomeBlock.CLOCK), 5, 2)!!)
            assertEquals(ImportResult.OK, repo.importAllSettings(old))
            assertNull(repo.homeLayoutFlow.first())
        }

    @Test fun `a page name is not tied to a stored resource id`() =
        runBlocking {
            ds.edit {
                it[stringPreferencesKey("pages")] =
                    """{"enabledPages":[{"id":"apps","displayName":"Apps","iconName":"apps","displayNameRes":2131755459}]}"""
            }
            val page =
                repo.pagesFlow
                    .first()
                    .enabledPages
                    .single()
            assertEquals(R.string.page_apps, page.displayNameRes)
        }

    @Test fun `an unreadable grid falls back to the previous one and is kept aside`() =
        runBlocking {
            val key = stringPreferencesKey("home_layout")
            repo.saveHomeLayout(grid)
            repo.saveHomeLayout(grid.remove(1)!!)
            ds.edit { it[key] = "not json" }
            assertEquals(grid, repo.homeLayoutFlow.first())

            repo.saveHomeLayout(grid)
            assertEquals("not json", ds.data.first()[stringPreferencesKey("home_layout_unreadable")])
        }

    @Test fun `restoring a pre-11 backup keeps an unreadable grid aside`() =
        runBlocking {
            val old = repo.exportAllSettings().replace(Regex(",\\s*\"homeLayout\": null"), "")
            ds.edit { it[stringPreferencesKey("home_layout")] = "not json" }

            assertEquals(ImportResult.OK, repo.importAllSettings(old))

            assertEquals("not json", ds.data.first()[stringPreferencesKey("home_layout_unreadable")])
        }

    @Test fun `an unreadable grid with no previous one is empty, not null`() =
        runBlocking {
            ds.edit { it[stringPreferencesKey("home_layout")] = "not json" }
            assertEquals(HomeLayout(), repo.homeLayoutFlow.first())
        }

    /** What a later version may write: a block and a kind of item this one has never heard of. */
    private fun withUnknownItems(json: String): String {
        val known = "\"content\": {"
        assertTrue(json.contains(known))
        val block = """{"id":90,"x":0,"y":3,"spanX":5,"content":{"type":"block","block":"FROM_THE_FUTURE"}}"""
        val kind = """{"id":91,"x":0,"y":4,"content":{"type":"hologram","depth":3}}"""
        return json.replaceFirst("\"home\": [", "\"home\": [$block,$kind,")
    }

    @Test fun `a stored grid with an unknown block keeps everything else`() =
        runBlocking {
            val key = stringPreferencesKey("home_layout")
            repo.saveHomeLayout(grid)
            ds.edit { it[key] = withUnknownItems(it[key]!!) }
            assertEquals(grid, repo.homeLayoutFlow.first())
        }

    @Test fun `a backup with an unknown block is restored without it`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            val backup = withUnknownItems(repo.exportAllSettings())
            repo.saveHomeLayout(HomeLayout())
            assertEquals(ImportResult.OK, repo.importAllSettings(backup))
            assertEquals(grid, repo.homeLayoutFlow.first())
        }

    @Test fun `replacing the grid keeps the old one, and it can come back`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            val other = HomeLayout(columns = 4)
            repo.replaceHomeLayout { other }
            assertEquals(other, repo.homeLayoutFlow.first())
            assertEquals(listOf(grid), repo.keptHomesFlow.first().map { it.layout })

            repo.replaceHomeLayout { grid }
            assertEquals(grid, repo.homeLayoutFlow.first())
            assertEquals(listOf(other, grid), repo.keptHomesFlow.first().map { it.layout })
        }

    @Test fun `an ordinary edit, or a replacement that changes nothing, keeps no copy`() =
        runBlocking {
            repo.saveHomeLayout(grid)
            repo.editHomeLayout { it.remove(1) }
            repo.replaceHomeLayout { it }
            assertTrue(repo.keptHomesFlow.first().isEmpty())
        }
}
