package com.ailauncher.app.data

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.backup.AppsLeftOut
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.createFolder
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.IconSwipe
import com.ailauncher.app.domain.gestures.withGesture
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.editActive
import com.ailauncher.app.domain.home.sanitized
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.PageLayoutSettings
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.security.CredentialHash
import com.ailauncher.app.security.PortableBackupCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** v20: with a PIN on the Personal Zone, a backup without a password names its apps nowhere, and restoring it loses nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ZoneInBackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var scope: CoroutineScope
    private lateinit var store: DataStore<Preferences>
    private lateinit var repo: SettingsRepository

    private val diary = AppRef(DIARY, "$DIARY.Main")
    private val mail = AppRef("mail", "mail.Main")
    private val maps = AppRef("maps", "maps.Main")
    private val entry = HomeContent.Shortcut(DIARY, "today", SHORTCUT)
    private val savedKey = stringPreferencesKey("home_layouts_saved")

    @Before fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }
        repo = SettingsRepository(context, store)
    }

    @After fun tearDown() = scope.cancel()

    private fun HomeLayout.with(
        content: HomeContent,
        page: String = "home",
        spanX: Int = 1,
    ) = add(page, content, spanX)!!

    /** The app of the zone in every setting that can name one. */
    private suspend fun diaryEverywhere() {
        repo.saveAppearance(AppearanceSettings(iconPackPackage = DIARY))
        repo.savePages(PagesSettings(pageLayouts = mapOf("home" to PageLayoutSettings("home", listOf("mail", DIARY)))))
        repo.saveSecurity(SecuritySettings(personalZonePin = CredentialHash.create("8642"), lockedAppPackages = setOf("mail", DIARY)))
        repo.saveNews(NewsSettings(embeddedAppPackage = DIARY))
        repo.saveHiddenApps(HiddenAppsSettings(setOf("games", DIARY), setOf(DIARY)))
        repo.saveSmartControl(
            SmartControlSettings(
                iconSwipes =
                    listOf(
                        IconSwipe(mail, GestureAction.Search),
                        IconSwipe(maps, GestureAction.OpenShortcut(entry)),
                        IconSwipe(diary, GestureAction.Notifications),
                    ),
            ).withGesture(HomeGesture.PINCH_IN, GestureAction.OpenApp(diary))
                .withGesture(HomeGesture.SWIPE_UP, GestureAction.OpenShortcut(entry))
                .withGesture(HomeGesture.ROTATE, GestureAction.OpenApp(mail)),
        )
        repo.saveHomeLayout(
            HomeLayout()
                .with(HomeContent.App(diary))
                .with(HomeContent.App(mail))
                .with(entry)
                .with(HomeContent.Folder("Three", listOf(mail, maps, diary)))
                .with(HomeContent.Folder("Two", listOf(maps, diary)))
                .with(HomeContent.Folder(LABEL, listOf(diary, AppRef(DIARY, "$DIARY.Other"))))
                .with(HomeContent.Widget(7, "$DIARY/.Widget"), spanX = 2)
                .with(HomeContent.Widget(8, "maps/.Widget"), spanX = 2)
                .with(HomeContent.App(diary), HomeLayout.DOCK)
                .with(HomeContent.App(maps), HomeLayout.DOCK),
        )
        repo.editHomeLayouts { all ->
            all.saveCopy("w", "Work")!!.switchTo("w")!!.editActive { it.with(HomeContent.App(AppRef("work"))) }
        }
        val newer = """{"id":"x","name":"Newer","layout":{"pages":"new","of":"$DIARY"}}"""
        store.edit { it[savedKey] = it[savedKey]!!.replaceFirst("\"layouts\": [", "\"layouts\": [$newer,") }
        repo.editDrawer { DrawerSettings().createFolder("Drawer", listOf(mail, diary)) }
        repo.editAppLooks {
            AppLooks(
                listOf(AppLook(mail, name = "Post"), AppLook(maps, name = "Map").withPackIcon(DIARY, "ic"), AppLook(diary, name = LABEL)),
            )
        }
    }

    private fun HomeLayout.byId() = zones.associateWith { zone -> items(zone).sortedBy { it.id } }

    /** All there is on the phone, in a form that doesn't depend on the order things were put back in. */
    private suspend fun everything(): List<Any?> {
        val layouts = repo.homeLayoutsFlow.first()!!
        return listOf(
            repo.appearanceFlow.first(),
            repo.pagesFlow.first(),
            repo.securityFlow.first(),
            repo.newsFlow.first(),
            repo.hiddenAppsFlow.first(),
            repo.smartControlFlow.first(),
            layouts.main.byId(),
            layouts.saved.map { Triple(it.id, it.name, it.layout.byId()) },
            layouts.activeId,
            repo.drawerFlow.first(),
            repo.appLooksFlow
                .first()
                .looks
                .toSet(),
            "\"of\":\"$DIARY\"" in store.data.first()[savedKey]!!.filterNot(Char::isWhitespace),
        )
    }

    private fun assertNamesNothing(file: String) =
        listOf(DIARY, LABEL, SHORTCUT).forEach { assertFalse("$it is in the backup", file.contains(it)) }

    @Test fun `a readable backup names no app of the zone anywhere, and holds the rest`() =
        runBlocking {
            diaryEverywhere()
            val file = repo.exportAllSettings()
            assertNamesNothing(file)

            val settings = Json { ignoreUnknownKeys = true }.decodeFromString(LauncherSettings.serializer(), file)
            assertEquals(setOf("games"), settings.hiddenApps.hiddenPackages)
            assertEquals(setOf("mail"), settings.security.lockedAppPackages)
            val home = settings.homeLayout!!
            assertEquals("a layout with holes is a sound one", home, home.sanitized())
            assertEquals(
                listOf(
                    HomeContent.App(mail),
                    HomeContent.Folder("Three", listOf(mail, maps)),
                    HomeContent.App(maps),
                    HomeContent.Widget(8, "maps/.Widget"),
                ),
                home.items("home").map { it.content },
            )
            assertEquals(listOf("w"), settings.savedLayouts!!.layouts.map { it.id })
        }

    @Test fun `restoring it on the same phone changes nothing`() =
        runBlocking {
            diaryEverywhere()
            val before = everything()
            assertEquals(ImportResult.OK, repo.importAllSettings(repo.exportAllSettings()))
            assertEquals(before, everything())
        }

    @Test fun `the zone and its list stay also when its PIN is gone by then`() =
        runBlocking {
            diaryEverywhere()
            val file = repo.exportAllSettings()
            repo.editSecurity { it.copy(personalZonePin = "") }
            repo.importAllSettings(file)
            assertEquals(HiddenAppsSettings(setOf("games", DIARY), setOf(DIARY)), repo.hiddenAppsFlow.first())
            assertTrue(DIARY in repo.securityFlow.first().lockedAppPackages)
        }

    @Test fun `an app that left the zone since the backup loses nothing`() =
        runBlocking {
            diaryEverywhere()
            val file = repo.exportAllSettings()
            repo.saveHiddenApps(HiddenAppsSettings(setOf("games")))
            val before = everything()
            assertEquals(ImportResult.OK, repo.importAllSettings(file))
            assertEquals(before, everything())
        }

    @Test fun `which apps were left out is in no file that Android copies, and a full reset forgets it`() =
        runBlocking {
            diaryEverywhere()
            val file = repo.exportAllSettings()
            assertFalse(
                store.data
                    .first()
                    .asMap()
                    .keys
                    .any { "left_out" in it.name },
            )
            assertEquals(setOf(DIARY), AppsLeftOut(context).read())
            repo.resetAll()
            assertEquals(emptySet<String>(), AppsLeftOut(context).read())

            // Nor does a list that can't be read stop a restore.
            File(context.noBackupFilesDir, "apps_left_out_of_backups").mkdirs()
            assertEquals(emptySet<String>(), AppsLeftOut(context).read())
            assertEquals(ImportResult.OK_SET_LOCKS_AGAIN, repo.importAllSettings(file))
        }

    @Test fun `a later backup that names it only in a saved layout is followed too`() =
        runBlocking {
            diaryEverywhere()
            repo.exportAllSettings()
            repo.resetAllButTheNote()
            repo.saveHomeLayout(HomeLayout().with(HomeContent.App(mail)))
            repo.editHomeLayouts { all ->
                all
                    .saveCopy("w", "Work")!!
                    .switchTo("w")!!
                    .editActive { it.with(HomeContent.App(diary)) }!!
                    .switchTo("main")
            }
            val file = repo.exportAllSettings()
            assertTrue(file.contains(DIARY))
            repo.editHomeLayout { it.with(HomeContent.App(diary)) }
            repo.importAllSettings(file)
            assertEquals(
                listOf(HomeContent.App(mail)),
                repo.homeLayoutFlow
                    .first()!!
                    .items("home")
                    .map { it.content },
            )
        }

    /** A phone where the app has left the zone, which still has its PIN. */
    private suspend fun SettingsRepository.resetAllButTheNote() {
        resetAll()
        AppsLeftOut(context).add(setOf(DIARY))
        saveSecurity(SecuritySettings(personalZonePin = CredentialHash.create("8642")))
        saveHiddenApps(HiddenAppsSettings(privateFolderPackages = setOf("other")))
    }

    @Test fun `one that a later backup does name follows that backup`() =
        runBlocking {
            diaryEverywhere()
            repo.exportAllSettings()
            repo.saveHiddenApps(HiddenAppsSettings(privateFolderPackages = setOf("other")))
            repo.editAppLooks { AppLooks(listOf(AppLook(diary, name = "Then"))) }
            val file = repo.exportAllSettings()
            assertTrue(file.contains("Then"))
            repo.editAppLooks { AppLooks(listOf(AppLook(diary, name = "Now"))) }
            repo.importAllSettings(file)
            assertEquals(
                "Then",
                repo.appLooksFlow
                    .first()
                    .looks
                    .single()
                    .name,
            )
        }

    @Test fun `an app moved from the zone to the hidden list stays hidden, also without a PIN by then`() =
        runBlocking {
            diaryEverywhere()
            val file = repo.exportAllSettings()
            repo.saveHiddenApps(HiddenAppsSettings(setOf("games", DIARY)))
            repo.editSecurity { it.copy(personalZonePin = "") }
            repo.importAllSettings(file)
            assertEquals(HiddenAppsSettings(setOf("games", DIARY)), repo.hiddenAppsFlow.first())
        }

    @Test fun `on another phone everything else arrives, and nothing tells that the zone's apps were there`() =
        runBlocking {
            diaryEverywhere()
            val file = repo.exportAllSettings()
            repo.resetAll()
            assertEquals(ImportResult.OK_SET_LOCKS_AGAIN, repo.importAllSettings(file))

            // No PIN here, so this one would hold all there is.
            assertNamesNothing(repo.exportAllSettings())
            assertEquals(HiddenAppsSettings(setOf("games")), repo.hiddenAppsFlow.first())
            val layouts = repo.homeLayoutsFlow.first()!!
            assertEquals("w", layouts.activeId)
            assertEquals(5, layouts.active.items("home").size)
            assertEquals(listOf(HomeContent.App(maps)), layouts.main.dock.map { it.content })
        }

    @Test fun `a page made since the backup stays for the zone's app on it`() =
        runBlocking {
            diaryEverywhere()
            repo.editHomeLayouts { it.switchTo("main") }
            val file = repo.exportAllSettings()
            val page = LauncherPage("custom_1", "Evenings", "tab", isBuiltIn = false)
            repo.savePages(repo.pagesFlow.first().let { it.copy(enabledPages = it.enabledPages + page, customPages = listOf(page)) })
            repo.editHomeLayout { it.with(HomeContent.App(diary), page.id) }

            repo.importAllSettings(file)
            assertTrue(page in repo.pagesFlow.first().enabledPages)
            assertEquals(
                listOf(HomeContent.App(diary)),
                repo.homeLayoutFlow
                    .first()!!
                    .items(page.id)
                    .map { it.content },
            )
        }

    @Test fun `a backup with a password, or without a PIN on the zone, holds all of it`() =
        runBlocking {
            diaryEverywhere()
            val before = everything()
            val encrypted = repo.exportAllSettingsEncrypted("pw")
            assertNamesNothing(encrypted)
            val text = PortableBackupCrypto().decryptOrNull(encrypted, "pw")!!
            listOf(DIARY, LABEL, SHORTCUT).forEach { assertTrue(it, text.contains(it)) }

            repo.resetAll()
            assertEquals(ImportResult.OK, repo.importAllSettingsEncrypted(encrypted, "pw"))
            assertEquals(before, everything())

            repo.editSecurity { it.copy(personalZonePin = "") }
            assertTrue(repo.exportAllSettings().contains(SHORTCUT))
        }

    private companion object {
        const val DIARY = "org.secret.diary"
        const val LABEL = "Night thoughts"
        const val SHORTCUT = "Dear Someone"
    }
}
