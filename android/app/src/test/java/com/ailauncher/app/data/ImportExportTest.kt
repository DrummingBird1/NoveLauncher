package com.ailauncher.app.data

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.icons.IconPictures
import com.ailauncher.app.domain.drawer.DrawerFolder
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.DrawerSort
import com.ailauncher.app.domain.drawer.add
import com.ailauncher.app.domain.drawer.createFolder
import com.ailauncher.app.domain.drawer.editFolder
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.IconSwipe
import com.ailauncher.app.domain.gestures.actionFor
import com.ailauncher.app.domain.gestures.withGesture
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.addToStack
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.setAutoChange
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.BackupDestination
import com.ailauncher.app.domain.models.BackupSchedule
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** v20: what a backup may hold, and what restoring one may never do to the phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class ImportExportTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var repo: SettingsRepository

    private val pin = CredentialHash.create("2468")
    private val password = CredentialHash.create("open sesame")
    private val zonePin = CredentialHash.create("8642")
    private val locked =
        SecuritySettings(
            appLockMethod = LockMethod.PIN,
            appLockPin = pin,
            lockedAppPackages = setOf("bank"),
            launcherLockEnabled = true,
            launcherLockMethod = LockMethod.PASSWORD,
            launcherLockPassword = password,
            personalZonePin = zonePin,
        )

    @Before fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s_${System.nanoTime()}.preferences_pb") }
        repo = SettingsRepository(ApplicationProvider.getApplicationContext(), store)
    }

    @After fun tearDown() = scope.cancel()

    private suspend fun security() = repo.securityFlow.first()

    private fun backup(settings: LauncherSettings) =
        Json { encodeDefaults = true }.encodeToJsonElement(LauncherSettings.serializer(), settings).jsonObject

    @Test fun `the gestures travel with a backup`() =
        runBlocking {
            val chat = AppRef("com.chat")
            val friend = GestureAction.OpenShortcut(HomeContent.Shortcut("com.chat", "friend", "Friend", 0))
            repo.editSmartControl {
                it
                    .copy(doubleTapToSleep = true)
                    .withGesture(HomeGesture.PINCH_IN, GestureAction.OpenPage("news"))
                    .withGesture(HomeGesture.SWIPE_UP, GestureAction.None)
                    .copy(iconSwipes = listOf(IconSwipe(chat, friend)))
            }
            val saved = repo.smartControlFlow.first()
            assertEquals(GestureAction.LockScreen, saved.actionFor(HomeGesture.DOUBLE_TAP))
            val json = repo.exportAllSettings()

            repo.resetAll()
            assertEquals(ImportResult.OK, repo.importAllSettings(json))
            assertEquals(saved, repo.smartControlFlow.first())
        }

    @Test fun `a password typed into the NAS address isn't in any backup`() =
        runBlocking {
            val inBackup =
                mapOf(
                    "https://me:s3cret@nas.example" to "https://nas.example",
                    "https://me:s3/cr@et@nas.example" to "https://nas.example",
                    "me:s3/cr@et@nas.example" to "nas.example",
                    // Nothing secret in these: an "@" in the path is part of it.
                    "https://nas.example:5006" to "https://nas.example:5006",
                    "https://cloud.example/dav/files/me@mail.example" to "https://cloud.example/dav/files/me@mail.example",
                )
            inBackup.forEach { (typed, exported) ->
                repo.saveBackup(BackupSettings(nasAddress = typed))
                val file = Json.parseToJsonElement(repo.exportAllSettings()).jsonObject
                assertEquals(
                    exported,
                    file
                        .getValue("backup")
                        .jsonObject
                        .getValue("nasAddress")
                        .jsonPrimitive.content,
                )
            }
        }

    @Test fun `a file can't start automatic backups to a server it names`() =
        runBlocking {
            val daily =
                BackupSettings(autoBackupEnabled = true, schedule = BackupSchedule.DAILY, autoBackupDestination = BackupDestination.NAS)
            repo.saveBackup(daily.copy(nasAddress = "https://theirs.example"))
            val file = repo.exportAllSettings()
            assertEquals(ImportResult.OK, repo.importAllSettings(file))
            assertEquals("the same server as on the phone", BackupSchedule.DAILY, repo.backupFlow.first().activeSchedule)

            repo.saveBackup(BackupSettings(nasAddress = "https://mine.example"))
            assertEquals(ImportResult.OK, repo.importAllSettings(file))
            assertEquals(BackupSchedule.MANUAL, repo.backupFlow.first().activeSchedule)
        }

    @Test
    @Config(sdk = [28])
    fun `a schedule to Downloads doesn't move to an Android that can't save there`() =
        runBlocking {
            repo.saveBackup(BackupSettings(autoBackupEnabled = true, schedule = BackupSchedule.DAILY))
            assertEquals(ImportResult.OK, repo.importAllSettings(repo.exportAllSettings()))
            assertEquals(BackupSchedule.MANUAL, repo.backupFlow.first().activeSchedule)
        }

    @Test fun `a plain backup holds no code, and says that locks are missing`() =
        runBlocking {
            repo.saveSecurity(locked)
            val json = repo.exportAllSettings()
            listOf(pin, password, zonePin, "pbkdf2").forEach { assertFalse("$it is in the backup", json.contains(it)) }
            assertTrue("the list of locked apps stays", json.contains("bank"))

            repo.resetAll()
            assertEquals(ImportResult.OK_SET_LOCKS_AGAIN, repo.importAllSettings(json))
            assertEquals(SecuritySettings(lockedAppPackages = setOf("bank")), security())
        }

    @Test fun `a backup brings the drawer's order and folders back`() =
        runBlocking {
            val mine =
                DrawerSettings(
                    sort = DrawerSort.NAME,
                    automaticFolders = false,
                ).createFolder("Work", listOf(AppRef("mail", "mail.Main")))
            repo.editDrawer { mine }
            val json = repo.exportAllSettings()

            repo.resetAll()
            assertEquals(DrawerSettings(), repo.drawerFlow.first())
            repo.importAllSettings(json)
            assertEquals(mine, repo.drawerFlow.first())
        }

    @Test fun `with a PIN on the Personal Zone, only a backup with a password says which folder its apps were in`() =
        runBlocking {
            val mine = DrawerSettings().createFolder("Work", listOf(AppRef("diary"), AppRef("mail")))
            repo.editDrawer { mine }
            repo.saveHiddenApps(HiddenAppsSettings(privateFolderPackages = setOf("diary")))

            suspend fun inBackup(file: String) =
                file.also { repo.resetAll() }.let {
                    repo.importAllSettingsEncrypted(it, "pw")
                    repo.drawerFlow
                        .first()
                        .folders
                        .single()
                        .apps
                }
            assertEquals("no PIN", mine.folders.single().apps, inBackup(repo.exportAllSettings()))

            repo.saveSecurity(SecuritySettings(personalZonePin = zonePin))
            val encrypted = repo.exportAllSettingsEncrypted("pw")
            val plain = repo.exportAllSettings()
            assertEquals(listOf(AppRef("mail")), inBackup(plain))
            assertEquals(mine.folders.single().apps, inBackup(encrypted))
        }

    @Test fun `a restore keeps the zone's apps in the folders here when the backup had to leave them out`() =
        runBlocking {
            repo.editDrawer { DrawerSettings().createFolder("Work", listOf(AppRef("mail"), AppRef("diary"))) }
            repo.saveHiddenApps(HiddenAppsSettings(privateFolderPackages = setOf("diary")))
            repo.saveSecurity(SecuritySettings(personalZonePin = zonePin))
            val plain = repo.exportAllSettings()

            repo.editDrawer {
                it
                    .editFolder(
                        1,
                    ) { folder -> folder.add(listOf(AppRef("maps"))) }
                    .createFolder("New", listOf(AppRef("diary")))
            }
            repo.importAllSettings(plain)

            assertEquals(listOf(DrawerFolder(1, "Work", listOf(AppRef("mail"), AppRef("diary")))), repo.drawerFlow.first().folders)
        }

    @Test fun `a backup from before the drawer had settings leaves this phone's folders alone`() =
        runBlocking {
            val old = JsonObject(backup(LauncherSettings()) - "drawer")
            val mine = DrawerSettings().createFolder("Work", listOf(AppRef("mail")))
            repo.editDrawer { mine }

            assertEquals(ImportResult.OK, repo.importAllSettings(old.toString()))
            assertEquals(mine, repo.drawerFlow.first())
        }

    @Test fun `two folders with one id in a backup do not both get in`() =
        runBlocking {
            val folder = DrawerFolder(1, "A")
            val json = backup(LauncherSettings(drawer = DrawerSettings(folders = listOf(folder, folder.copy(name = "B")))))

            assertEquals(ImportResult.OK, repo.importAllSettings(json.toString()))
            assertEquals(listOf(folder), repo.drawerFlow.first().folders)
        }

    @Test fun `an encrypted backup brings every lock to another phone`() =
        runBlocking {
            repo.saveSecurity(locked)
            val content = repo.exportAllSettingsEncrypted("pw")
            assertFalse(content.contains(pin))

            repo.resetAll()
            assertEquals(ImportResult.WRONG_PASSWORD, repo.importAllSettingsEncrypted(content, "other"))
            assertEquals(SecuritySettings(), security())
            assertEquals(ImportResult.OK, repo.importAllSettingsEncrypted(content, "pw"))
            assertEquals(locked, security())
        }

    @Test fun `a code that opens nothing any more isn't in an encrypted backup either`() =
        runBlocking {
            val unused =
                SecuritySettings(
                    appLockMethod = LockMethod.FINGERPRINT,
                    appLockPin = pin,
                    launcherLockMethod = LockMethod.PASSWORD,
                    launcherLockPassword = password,
                )
            repo.saveSecurity(unused)

            val json = PortableBackupCrypto().decryptOrNull(repo.exportAllSettingsEncrypted("pw"), "pw")!!

            listOf(pin, password).forEach { assertFalse("$it is in the backup", json.contains(it)) }
        }

    @Test fun `no backup opens or replaces a lock that is set here`() =
        runBlocking {
            val open = repo.exportAllSettings()
            repo.saveSecurity(
                locked.copy(
                    appLockPin = CredentialHash.create("1111"),
                    launcherLockPassword = CredentialHash.create("mine now"),
                    personalZonePin = CredentialHash.create("1111"),
                    lockedAppPackages = setOf("other"),
                ),
            )
            val otherLocks = repo.exportAllSettingsEncrypted("pw")

            repo.saveSecurity(locked)
            assertEquals(ImportResult.OK, repo.importAllSettings(open))
            assertEquals(locked, security())
            assertEquals(ImportResult.OK, repo.importAllSettingsEncrypted(otherLocks, "pw"))
            assertEquals(locked.copy(lockedAppPackages = setOf("bank", "other")), security())
        }

    @Test fun `only the scopes that are open here take the backup's lock`() =
        runBlocking {
            repo.saveSecurity(locked)
            val content = repo.exportAllSettingsEncrypted("pw")
            val mine = CredentialHash.create("1111")
            repo.saveSecurity(SecuritySettings(personalZonePin = mine))
            repo.importAllSettingsEncrypted(content, "pw")
            assertEquals(locked.copy(personalZonePin = mine), security())
        }

    @Test fun `a code from 10_x or biometrics can't come along, and nothing is left half locked`() =
        runBlocking {
            for (old in listOf(
                SecuritySettings(appLockMethod = LockMethod.PIN, appLockPin = "pbkdf2:abcd", lockedAppPackages = setOf("bank")),
                SecuritySettings(appLockMethod = LockMethod.PATTERN, appLockPattern = listOf(1, 2, 3), lockedAppPackages = setOf("bank")),
                SecuritySettings(appLockMethod = LockMethod.FINGERPRINT, lockedAppPackages = setOf("bank")),
            )) {
                repo.resetAll()
                repo.saveSecurity(old)
                val content = repo.exportAllSettingsEncrypted("pw")
                repo.resetAll()
                assertEquals(ImportResult.OK_SET_LOCKS_AGAIN, repo.importAllSettingsEncrypted(content, "pw"))
                assertEquals(SecuritySettings(lockedAppPackages = setOf("bank")), security())
                assertEquals(LockMethod.NONE, security().methodOf(LockScope.APPS))
            }
        }

    @Test fun `a launcher method that 10_x stored but never asked for is not a lost lock`() =
        runBlocking {
            repo.saveSecurity(SecuritySettings(launcherLockMethod = LockMethod.PASSWORD, launcherLockPassword = "typed in clear"))
            val json = repo.exportAllSettings()
            assertFalse(json.contains("typed in clear"))
            repo.resetAll()
            assertEquals(ImportResult.OK, repo.importAllSettings(json))
            assertEquals(SecuritySettings(), security())
        }

    @Test fun `hidden apps stay hidden while the zone has a PIN`() =
        runBlocking {
            repo.saveHiddenApps(HiddenAppsSettings(setOf("theirs"), setOf("their zone")))
            val json = repo.exportAllSettings()
            val here = HiddenAppsSettings(setOf("mine"), setOf("my zone"))

            repo.saveHiddenApps(here)
            repo.importAllSettings(json)
            assertEquals(HiddenAppsSettings(setOf("theirs"), setOf("their zone")), repo.hiddenAppsFlow.first())

            repo.saveHiddenApps(here)
            repo.saveSecurity(SecuritySettings(personalZonePin = zonePin))
            repo.importAllSettings(json)
            assertEquals(HiddenAppsSettings(setOf("theirs", "mine"), setOf("their zone", "my zone")), repo.hiddenAppsFlow.first())
        }

    @Test fun `any other JSON file is refused and changes nothing`() =
        runBlocking {
            repo.saveBackup(BackupSettings(nasAddress = "https://nas.local"))
            for (file in listOf("{}", "[]", "", "null", """{"name":"x","version":1}""", """{"appearance":{}}""", """{"pages":{}}""")) {
                assertEquals(file, ImportResult.INVALID, repo.importAllSettings(file))
            }
            assertEquals("https://nas.local", repo.backupFlow.first().nasAddress)
        }

    @Test fun `the NAS password stays for the same server only`() =
        runBlocking {
            repo.saveBackup(BackupSettings(nasAddress = "https://nas.local", nasUsername = "u", nasPassword = "secret"))
            val same = repo.exportAllSettings()
            val other = same.replace("https://nas.local", "https://nas.example")
            assertTrue(other != same)

            repo.importAllSettings(same)
            assertEquals("secret", repo.backupFlow.first().nasPassword)
            repo.importAllSettings(other)
            assertEquals("https://nas.example" to "", repo.backupFlow.first().let { it.nasAddress to it.nasPassword })
        }

    @Test fun `a pre-11 backup keeps the pages that an arranged grid uses`() =
        runBlocking {
            val old = repo.exportAllSettings().replace(Regex(",\\s*\"homeLayout\": null"), "")
            assertFalse(old.contains("homeLayout"))
            val used = LauncherPage("custom_1", "Work", "star", isBuiltIn = false)
            val empty = LauncherPage("custom_2", "Empty", "star", isBuiltIn = false)
            repo.savePages(PagesSettings(enabledPages = listOf(LauncherPage.HOME, used, empty), customPages = listOf(used, empty)))
            repo.saveHomeLayout(HomeLayout().add("custom_1", HomeContent.App(AppRef("bank")))!!)

            repo.importAllSettings(old)
            val pages = repo.pagesFlow.first()
            assertEquals(PagesSettings().enabledPages + used, pages.enabledPages)
            assertEquals(listOf(used), pages.customPages)
            assertEquals(
                1,
                repo.homeLayoutFlow
                    .first()!!
                    .items("custom_1")
                    .size,
            )
        }

    private val stack =
        HomeLayout()
            .add("home", HomeContent.Block(HomeBlock.CLOCK), 5, 2)!!
            .addToStack(1, HomeContent.Widget(5, "p/w"))!!
            .setAutoChange(1, true)!!

    @Test fun `stacks travel with a backup, in the main layout and in the saved ones`() =
        runBlocking {
            repo.saveHomeLayout(stack)
            repo.editHomeLayouts { it.saveCopy("w", "Work") }
            assertEquals(setOf(5), repo.storedWidgetIds())
            val file = repo.exportAllSettings()
            repo.editHomeLayouts { HomeLayouts(HomeLayout()) }
            assertEquals(ImportResult.OK, repo.importAllSettings(file))
            val layouts = repo.homeLayoutsFlow.first()!!
            assertEquals(listOf(stack, stack), layouts.all)
        }

    @Test fun `a pre-11 backup leaves a stack of cards alone, since someone made it`() =
        runBlocking {
            val file = JsonObject(backup(LauncherSettings()) - "homeLayout").toString()
            val cards = HomeLayout().add("home", HomeContent.Block(HomeBlock.CLOCK), 5, 2)!!
            repo.saveHomeLayout(cards.addToStack(1, HomeContent.Block(HomeBlock.WEATHER))!!)
            repo.importAllSettings(file)
            assertEquals(
                2,
                repo.homeLayoutFlow
                    .first()!!
                    .items("home")
                    .single()
                    .entries.size,
            )
        }

    @Test fun `editing the backup settings keeps what another writer changed`() =
        runBlocking {
            repo.editBackup { it.copy(nasAddress = "https://nas.local") }
            repo.editBackup { it.copy(lastBackupTimestamp = 5L) }
            assertEquals(BackupSettings(nasAddress = "https://nas.local", lastBackupTimestamp = 5L), repo.backupFlow.first())
        }

    // ── v20: names and icons ─────────────────────────────────────────

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val mail = AppLook(AppRef("mail", "mail.Main"), name = "Post")

    private suspend fun picture(): String {
        val file = tmp.newFile()
        file.outputStream().use { Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        return IconPictures(context).import(Uri.fromFile(file))!!
    }

    @Test fun `names, chosen icons and small pictures survive a restore`() =
        runBlocking {
            val withPicture = mail.withPicture(picture())
            val fromPack = AppLook(AppRef("maps", "maps.Main", 10)).withPackIcon("pack", "ic_maps")
            val looks = AppLooks(listOf(withPicture, fromPack))
            repo.editAppLooks { looks }
            val json = repo.exportAllSettings()

            repo.resetAll()
            assertEquals(AppLooks(), repo.appLooksFlow.first())
            assertEquals("a reset deletes the pictures", null, IconPictures(context).load(withPicture.picture))

            assertEquals(ImportResult.OK, repo.importAllSettings(json))
            assertEquals(looks, repo.appLooksFlow.first())
            assertTrue(IconPictures(context).load(withPicture.picture) != null)
        }

    @Test fun `a backup from before names could be changed leaves them alone`() =
        runBlocking {
            repo.editAppLooks { it.replace(null, mail) }
            assertEquals(ImportResult.OK, repo.importAllSettings("""{"appearance":{},"pages":{}}"""))
            assertEquals(listOf(mail), repo.appLooksFlow.first().looks)
        }

    /** The mail app is in the Personal Zone under a name and picture of the user's, and the zone has a PIN. */
    private suspend fun nameBehindPin(): AppLook {
        val secret = mail.copy(name = "Someone dear").withPicture(picture())
        repo.editAppLooks { AppLooks(listOf(secret, maps)) }
        repo.saveHiddenApps(HiddenAppsSettings(privateFolderPackages = setOf("mail")))
        repo.saveSecurity(SecuritySettings(personalZonePin = zonePin))
        return secret
    }

    private val maps = AppLook(AppRef("maps", "maps.Main"), name = "Map")

    @Test fun `a readable backup holds no name or picture from behind the zone's PIN, and restoring it takes none away`() =
        runBlocking {
            val secret = nameBehindPin()
            val file = repo.exportAllSettings()
            assertFalse(file.contains("Someone dear"))
            val inFile = Json.parseToJsonElement(file).jsonObject
            assertEquals(JsonArray(emptyList()), inFile.getValue("iconPictures"))
            assertTrue("the others are there", file.contains("\"Map\""))

            repo.editAppLooks { AppLooks(listOf(secret, maps.copy(name = "Changed since"))) }
            assertEquals(ImportResult.OK, repo.importAllSettings(file))
            assertEquals(
                setOf(secret, maps),
                repo.appLooksFlow
                    .first()
                    .looks
                    .toSet(),
            )
            assertTrue(IconPictures(context).load(secret.picture) != null)
        }

    @Test fun `without a PIN, or with a password, a backup holds the names and pictures of the zone`() =
        runBlocking {
            val secret = nameBehindPin()
            val encrypted = repo.exportAllSettingsEncrypted("pw")
            repo.saveSecurity(SecuritySettings())
            val open = repo.exportAllSettings()

            for (file in listOf(encrypted, open)) {
                repo.resetAll()
                repo.importAllSettingsEncrypted(file, "pw")
                assertEquals(listOf(secret, maps), repo.appLooksFlow.first().looks)
                assertTrue(IconPictures(context).load(secret.picture) != null)
            }
        }

    @Test fun `a name from a backup is cut like a typed one`() =
        runBlocking {
            repo.editAppLooks { AppLooks(listOf(mail, maps)) }
            val file = repo.exportAllSettings().replace("\"Post\"", "\"${"x".repeat(100_000)}\"").replace("\"Map\"", "\"   \"")
            assertEquals(ImportResult.OK, repo.importAllSettings(file))
            assertEquals(listOf(mail.copy(name = "x".repeat(AppLook.MAX_NAME))), repo.appLooksFlow.first().looks)
        }

    @Test fun `a picture in an open dialog survives a change to another app`() =
        runBlocking {
            val chosen = picture()
            repo.editAppLooks { it.without("maps", 0) }
            assertTrue(IconPictures(context).load(chosen) != null)
        }

    @Test fun `a picture goes when the last app that used it lets go`() =
        runBlocking {
            val name = picture()
            val first = mail.withPicture(name)
            val second = AppLook(AppRef("maps")).withPicture(name)
            repo.editAppLooks { AppLooks(listOf(first, second)) }
            File(context.filesDir, "app_icons/$name").setLastModified(System.currentTimeMillis() - 7_200_000)

            repo.editAppLooks { it.without("mail", 0) }
            assertTrue(IconPictures(context).load(name) != null)
            repo.editAppLooks { it.without("maps", 0) }
            assertEquals(null, IconPictures(context).load(name))
        }
}
