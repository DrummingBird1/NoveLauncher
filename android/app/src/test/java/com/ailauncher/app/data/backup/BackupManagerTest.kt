package com.ailauncher.app.data.backup

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.ailauncher.app.R
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.db.LauncherDatabase
import com.ailauncher.app.data.db.QuickItemsDao
import com.ailauncher.app.data.db.QuickNoteEntity
import com.ailauncher.app.data.db.QuickTaskEntity
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupDestination
import com.ailauncher.app.domain.models.BackupSchedule
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.notes.QuickItem
import com.ailauncher.app.domain.notes.QuickItems
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.security.CredentialHash
import com.ailauncher.app.security.PortableBackupCrypto
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** v20: chosen files, the NAS, the scheduled backup, and the notes and tasks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class BackupManagerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val asked = mutableListOf<URL>()
    private lateinit var scope: CoroutineScope
    private lateinit var repo: SettingsRepository
    private lateinit var db: LauncherDatabase
    private lateinit var manager: BackupManager

    private val notes: QuickItemsDao get() = db.quickItemsDao()

    @Before fun setUp() {
        server.start()
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "b_${System.nanoTime()}.preferences_pb") }
        repo = SettingsRepository(ctx, store)
        db = Room.inMemoryDatabaseBuilder(ctx, LauncherDatabase::class.java).allowMainThreadQueries().build()
        // The manager only talks https; the test server answers in its place.
        manager =
            BackupManager(ctx, repo, notes, connect = { url ->
                asked += url
                server.url(url.file).toUrl().openConnection() as HttpURLConnection
            })
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
        server.shutdown()
    }

    private fun url(
        address: String,
        path: String,
    ) = BackupManager.nasUrl(address, path)?.toString()

    @Test fun `the path can't move the request to another server`() {
        assertEquals("https://nas.local/evil.com/f.json", url("https://nas.local", "evil.com/f.json"))
        assertEquals("https://nas.local/.evil.com/f.json", url("https://nas.local", ".evil.com/f.json"))
        assertEquals("https://nas.local/%40evil.com/f.json", url("https://nas.local", "@evil.com/f.json"))
        assertEquals("https://nas.local/%3A443%40evil.com", url("https://nas.local", ":443@evil.com"))
        assertNull(url("https://nas.local", "../f.json"))
        assertNull(url("https://nas.local@evil.com", "f.json"))
        assertNull(url("https://nas.local?x=", "f.json"))
        assertNull(url("https://nas.local#", "f.json"))
    }

    @Test fun `slashes, ports, spaces and encoded paths`() {
        assertEquals("https://nas.local:5006/dav/My%20Backups/f.json", url(" https://nas.local:5006/dav/ ", "/My Backups//f.json"))
        assertEquals("https://nas.local/My%20Backups/f.json", url("HTTPS://nas.local", "My%20Backups/f.json"))
        assertEquals("https://[::1]:5006/f.json", url("https://[::1]:5006", "f.json"))
        assertNull(url("http://nas.local", "f.json"))
        assertNull(url("https://", "f.json"))
        assertNull(url("nas.local", "f.json"))
    }

    private suspend fun useNas() =
        repo.saveBackup(BackupSettings(nasAddress = "https://nas.local", nasPath = "backups", nasUsername = "u", nasPassword = "p"))

    @Test fun `a NAS backup is one PUT with the user's name, and is recorded`() =
        runBlocking {
            useNas()
            server.enqueue(MockResponse().setResponseCode(201))
            val result = manager.backup(BackupDestination.NAS)
            assertEquals(BackupManager.BackupResult.Success("NAS: nas.local"), result)
            assertEquals("nas.local", asked.single().host)
            val request = server.takeRequest()
            assertEquals("PUT", request.method)
            assertTrue(request.path!!, request.path!!.matches(Regex("/backups/.+\\.json")))
            assertEquals("Basic dTpw", request.getHeader("Authorization"))
            repo.backupFlow.first().let {
                assertTrue(it.lastBackupTimestamp > 0 && it.lastBackupSuccess)
                assertEquals("p", it.nasPassword)
            }
        }

    @Test fun `a redirect is a failure, not a saved backup`() =
        runBlocking {
            useNas()
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/login").toString()))
            server.enqueue(MockResponse().setResponseCode(200))
            val result = manager.backup(BackupDestination.NAS)
            assertEquals(BackupManager.BackupResult.Error(ctx.getString(R.string.backup_error_nas_http_code, 302)), result)
            assertEquals(1, server.requestCount)
            assertFalse(repo.backupFlow.first().lastBackupSuccess)
        }

    @Test fun `a missing NAS folder is named`() =
        runBlocking {
            useNas()
            server.enqueue(MockResponse().setResponseCode(409))
            val result = manager.backup(BackupDestination.NAS)
            assertEquals(BackupManager.BackupResult.Error(ctx.getString(R.string.backup_error_nas_folder, "backups")), result)
        }

    @Test fun `a backup saved to a chosen file restores from it`() =
        runBlocking {
            val file = Uri.parse("content://files/mine.json")
            for (password in listOf("", "pw")) {
                repo.saveAppearance(AppearanceSettings(iconSizeDp = 72))
                val out = ByteArrayOutputStream()
                shadowOf(ctx.contentResolver).registerOutputStream(file, out)
                assertEquals(BackupManager.BackupResult.Success("mine.json"), manager.backupTo(file, password))
                assertEquals(password.isNotEmpty(), PortableBackupCrypto.isEncrypted(out.toString("UTF-8")))

                repo.saveAppearance(AppearanceSettings(iconSizeDp = 40))
                shadowOf(ctx.contentResolver).registerInputStream(file, ByteArrayInputStream(out.toByteArray()))
                assertEquals(BackupManager.RestoreResult(ImportResult.OK), manager.restoreFromJson(manager.read(file)!!, password))
                assertEquals(72, repo.appearanceFlow.first().iconSizeDp)
            }
        }

    private val written =
        QuickItems(
            notes = listOf(QuickItem("wifi code", 10), QuickItem("gift ideas", 20)),
            tasks = listOf(QuickItem("milk", 30, done = true), QuickItem("bread", 40)),
        )

    private suspend fun writeNotes() {
        notes.insertNotes(written.notes.map { QuickNoteEntity(text = it.text, updatedAt = it.time) })
        notes.insertTasks(written.tasks.map { QuickTaskEntity(text = it.text, done = it.done, createdAt = it.time) })
    }

    private fun clearNotes() = db.clearAllTables()

    private suspend fun lockZone() = repo.saveSecurity(SecuritySettings(personalZonePin = CredentialHash.create("8642")))

    /** The result of a backup to a file, and what the file holds. */
    private suspend fun backUp(password: String = ""): Pair<BackupManager.BackupResult, String> {
        val file = Uri.parse("content://files/notes.json")
        val out = ByteArrayOutputStream()
        shadowOf(ctx.contentResolver).registerOutputStream(file, out)
        return manager.backupTo(file, password) to out.toString("UTF-8")
    }

    @Test fun `notes and tasks come back on an empty phone, and only once`() =
        runBlocking {
            writeNotes()
            val (result, file) = backUp()
            assertEquals(BackupManager.BackupResult.Success("notes.json"), result)

            clearNotes()
            repeat(2) {
                assertEquals(BackupManager.RestoreResult(ImportResult.OK), manager.restoreFromJson(file))
                assertEquals(written, notes.forBackup())
            }
        }

    @Test fun `a restore keeps what was written, ticked or typed again since`() =
        runBlocking {
            writeNotes()
            val (_, file) = backUp()
            notes.deleteNote(notes.notes().first().id)
            notes.setTaskDone(notes.tasks().last().id, true)
            notes.insertNote(QuickNoteEntity(text = "new here", updatedAt = 50))

            manager.restoreFromJson(file)
            assertEquals(listOf("gift ideas", "new here", "wifi code"), notes.notes().map { it.text })
            assertEquals(listOf("milk" to true, "bread" to true), notes.tasks().map { it.text to it.done })
        }

    @Test fun `a readable backup leaves out what is behind the zone's PIN, and both sides hear of it`() =
        runBlocking {
            writeNotes()
            lockZone()
            val (result, file) = backUp()
            assertEquals(BackupManager.BackupResult.Success("notes.json", notesLeftOut = true), result)
            (written.notes + written.tasks).forEach { assertFalse("${it.text} is in the backup", file.contains(it.text)) }

            assertEquals(BackupManager.RestoreResult(ImportResult.OK, notesLeftOut = true), manager.restoreFromJson(file))
            assertEquals("the ones on the phone stay", written, notes.forBackup())
        }

    @Test fun `a PIN with nothing behind it is not worth a word`() =
        runBlocking {
            lockZone()
            val (result, file) = backUp()
            assertEquals(BackupManager.BackupResult.Success("notes.json"), result)
            assertEquals(BackupManager.RestoreResult(ImportResult.OK), manager.restoreFromJson(file))
        }

    @Test fun `a restore tells that the zone's apps are not in the file, whether or not there is a PIN here`() =
        runBlocking {
            repo.saveHiddenApps(HiddenAppsSettings(privateFolderPackages = setOf("org.diary")))
            val open = backUp().second
            lockZone()
            val file = backUp().second
            assertEquals(BackupManager.RestoreResult(ImportResult.OK, zoneAppsLeftOut = true), manager.restoreFromJson(file))
            assertEquals(BackupManager.RestoreResult(ImportResult.OK), manager.restoreFromJson(open))

            repo.resetAll()
            assertEquals(
                BackupManager.RestoreResult(ImportResult.OK_SET_LOCKS_AGAIN, zoneAppsLeftOut = true),
                manager.restoreFromJson(file),
            )
        }

    @Test fun `a lock that can't come along from 10 says nothing about the zone's apps, which do`() =
        runBlocking {
            val old =
                LauncherSettings(
                    security = SecuritySettings(personalZonePin = "0".repeat(64)),
                    hiddenApps = HiddenAppsSettings(privateFolderPackages = setOf("org.diary")),
                )
            val file = Json { encodeDefaults = true }.encodeToString(LauncherSettings.serializer(), old)
            assertEquals(BackupManager.RestoreResult(ImportResult.OK_SET_LOCKS_AGAIN), manager.restoreFromJson(file))
            assertEquals(setOf("org.diary"), repo.hiddenAppsFlow.first().privateFolderPackages)
        }

    @Test fun `an encrypted backup holds the notes behind the PIN too`() =
        runBlocking {
            writeNotes()
            lockZone()
            val (result, file) = backUp("pw")
            assertEquals(BackupManager.BackupResult.Success("notes.json"), result)
            assertFalse(file.contains("wifi code"))

            clearNotes()
            assertEquals(BackupManager.RestoreResult(ImportResult.WRONG_PASSWORD), manager.restoreFromJson(file, "other"))
            assertEquals(QuickItems(), notes.forBackup())
            assertEquals(BackupManager.RestoreResult(ImportResult.OK), manager.restoreFromJson(file, "pw"))
            assertEquals(written, notes.forBackup())
        }

    @Test fun `a backup from before notes were in it restores and leaves them alone`() =
        runBlocking {
            writeNotes()
            val old = repo.exportAllSettings().replace(Regex(",\\s*\"quickItems\": \\{[^}]*\\}"), "")
            assertFalse(old.contains("quickItems"))
            assertEquals(BackupManager.RestoreResult(ImportResult.OK), manager.restoreFromJson(old))
            assertEquals(written, notes.forBackup())
        }

    @Test fun `when the notes can't be restored, the settings stay as they were`() =
        runBlocking {
            repo.saveAppearance(AppearanceSettings(iconSizeDp = 72))
            val (_, file) = backUp()
            repo.saveAppearance(AppearanceSettings(iconSizeDp = 40))
            val broken = mockk<QuickItemsDao> { coEvery { restore(any()) } throws IllegalStateException("disk full") }
            assertEquals(BackupManager.RestoreResult(ImportResult.INVALID), BackupManager(ctx, repo, broken).restoreFromJson(file))
            assertEquals(40, repo.appearanceFlow.first().iconSizeDp)
        }

    @Test fun `a huge file is not read into memory`() =
        runBlocking {
            val file = Uri.parse("content://files/movie.mp4")
            shadowOf(ctx.contentResolver).registerInputStream(file, ByteArrayInputStream(ByteArray(11 * 1024 * 1024)))
            assertNull(manager.read(file))
        }

    @Test
    @Config(sdk = [28])
    fun `Android 9 can't write to Downloads and says so`() =
        runBlocking {
            assertFalse(BackupManager.canUseDownloads)
            assertEquals(
                BackupManager.BackupResult.Error(ctx.getString(R.string.backup_error_save)),
                manager.backup(BackupDestination.LOCAL),
            )
            assertTrue(manager.listLocalBackups().isEmpty())
        }

    private fun worker(attempt: Int): ScheduledBackupWorker {
        val params = mockk<WorkerParameters>(relaxed = true) { every { runAttemptCount } returns attempt }
        return ScheduledBackupWorker(ctx, params, manager, repo)
    }

    @Test fun `the scheduled backup runs only when it is on, and stops trying after three failures`() =
        runBlocking {
            useNas()
            assertEquals(ListenableWorker.Result.success(), worker(0).doWork())
            assertEquals(0, server.requestCount)

            repo.editBackup {
                it.copy(autoBackupEnabled = true, schedule = BackupSchedule.DAILY, autoBackupDestination = BackupDestination.NAS)
            }
            server.enqueue(MockResponse().setResponseCode(201))
            assertEquals(ListenableWorker.Result.success(), worker(0).doWork())
            repeat(3) { server.enqueue(MockResponse().setResponseCode(500)) }
            assertEquals(ListenableWorker.Result.retry(), worker(0).doWork())
            assertEquals(ListenableWorker.Result.retry(), worker(1).doWork())
            assertEquals(ListenableWorker.Result.failure(), worker(2).doWork())
        }

    @Test fun `unread settings don't pass for a schedule that is off`() =
        runBlocking {
            val unread = mockk<SettingsRepository> { coEvery { backupOrNull() } returns null }

            fun worker(attempt: Int) =
                ScheduledBackupWorker(
                    ctx,
                    mockk<WorkerParameters>(relaxed = true) { every { runAttemptCount } returns attempt },
                    manager,
                    unread,
                )
            assertEquals(ListenableWorker.Result.retry(), worker(0).doWork())
            assertEquals(ListenableWorker.Result.failure(), worker(2).doWork())
        }
}
