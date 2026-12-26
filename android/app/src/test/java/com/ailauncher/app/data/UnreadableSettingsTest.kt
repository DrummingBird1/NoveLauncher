package com.ailauncher.app.data

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.backup.BackupManager
import com.ailauncher.app.data.db.QuickItemsDao
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupSchedule
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LOST_CODE
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.notes.QuickItems
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.security.CredentialHash
import com.ailauncher.app.security.KeystoreUnavailableException
import com.ailauncher.app.security.SecureCrypto
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import java.io.File

/** Settings that are stored encrypted, on a phone whose keystore fails or no longer has the key. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class UnreadableSettingsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var store: DataStore<Preferences>

    private val hash = CredentialHash.create("2468")
    private val locked =
        SecuritySettings(
            appLockMethod = LockMethod.PIN,
            appLockPin = hash,
            lockedAppPackages = setOf("bank"),
            launcherLockEnabled = true,
            launcherLockMethod = LockMethod.PIN,
            launcherLockPin = hash,
            personalZonePin = hash,
        )

    /** Every repository is a new process: it has cached nothing. */
    private fun repo(crypto: SecureCrypto) = SettingsRepository(context, store, crypto)

    private val working =
        mockk<SecureCrypto> {
            every { encrypt(any()) } answers { "enc:" + firstArg<String>() }
            every { decrypt(any()) } answers { firstArg<String>().removePrefix("enc:") }
        }

    /** Another phone: it can't read what [working] wrote, only what it wrote itself. */
    private val keyLost =
        mockk<SecureCrypto> {
            every { encrypt(any()) } answers { "new:" + firstArg<String>() }
            every { decrypt(any()) } answers {
                firstArg<String>().takeIf { it.startsWith("new:") }?.removePrefix("new:")
            }
        }
    private val down =
        mockk<SecureCrypto> {
            every { encrypt(any()) } throws IllegalStateException()
            every { decrypt(any()) } throws KeystoreUnavailableException(IllegalStateException())
        }

    @Before fun setUp() {
        store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "settings.preferences_pb") }
        phoneLock(true)
    }

    @After fun tearDown() = scope.cancel()

    private fun phoneLock(isSet: Boolean) = shadowOf(context.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(isSet)

    private suspend fun SettingsRepository.methods() = LockScope.entries.associateWith { securityFlow.first().methodOf(it) }

    @Test fun `locks whose codes can't be read stay locked, and the phone's own lock opens them`() =
        runBlocking {
            repo(working).saveSecurity(locked)

            for (crypto in listOf(keyLost, down)) {
                val repo = repo(crypto)
                assertEquals(
                    mapOf(
                        LockScope.APPS to LockMethod.FINGERPRINT,
                        LockScope.LAUNCHER to LockMethod.FINGERPRINT,
                        LockScope.PERSONAL_ZONE to LockMethod.FINGERPRINT,
                    ),
                    repo.methods(),
                )
                val locks = AppLockManager(context, repo)
                listOf("", "2468", LOST_CODE).forEach { assertFalse(locks.verify(LockScope.PERSONAL_ZONE, it)) }
            }
        }

    @Test fun `only the locks that were set stay`() =
        runBlocking {
            repo(working).saveSecurity(SecuritySettings(personalZonePin = hash, isLayoutLocked = true))

            val methods = repo(keyLost).methods()

            assertEquals(setOf(LockScope.PERSONAL_ZONE), methods.filterValues { it != LockMethod.NONE }.keys)
        }

    @Test fun `without a lock on the phone nothing could open them, so they are gone`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            phoneLock(false)

            assertTrue(repo(keyLost).methods().values.all { it == LockMethod.NONE })
        }

    @Test fun `a keystore that fails for a moment changes nothing`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            var failures = 2
            val slow =
                mockk<SecureCrypto> {
                    every { decrypt(any()) } answers {
                        if (failures-- > 0) throw KeystoreUnavailableException(IllegalStateException())
                        firstArg<String>().removePrefix("enc:")
                    }
                }

            assertEquals(locked, repo(slow).securityFlow.first())
        }

    @Test fun `a backup made while the keystore is silent still keeps the zone to itself`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            repo(working).saveHiddenApps(HiddenAppsSettings(privateFolderPackages = setOf("org.diary")))
            phoneLock(false)

            suspend fun check() {
                val file = repo(down).exportAllSettings()
                assertFalse(file.contains("org.diary"))
                assertTrue(LockScope.PERSONAL_ZONE.name in file)
                assertTrue(repo(down).isZoneLockedForBackup())
            }
            check()
            store.edit { it.remove(stringSetPreferencesKey("locked_scopes")) }
            check()

            repo(working).saveSecurity(SecuritySettings())
            assertFalse("no lock was ever noted", repo(down).isZoneLockedForBackup())
        }

    @Test fun `a backup with a password is not made while the codes it should hold can't be read`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            for (secure in listOf(true, false)) {
                phoneLock(secure)
                val result = BackupManager(context, repo(down), noNotes).backupTo(Uri.parse("content://files/mine.json"), "pw")
                assertEquals(BackupManager.BackupResult.Error(context.getString(R.string.backup_error_locks_unreadable)), result)
            }
        }

    private val noNotes = mockk<QuickItemsDao> { coEvery { forBackup() } returns QuickItems() }

    @Test fun `reading works again once the keystore does`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            var broken = true
            val repo =
                repo(
                    mockk {
                        every { decrypt(any()) } answers {
                            if (broken) throw KeystoreUnavailableException(IllegalStateException())
                            firstArg<String>().removePrefix("enc:")
                        }
                    },
                )
            assertEquals(LockMethod.FINGERPRINT, repo.securityFlow.first().methodOf(LockScope.LAUNCHER))

            broken = false

            assertEquals(locked, repo.securityFlow.first())
        }

    @Test fun `locks saved by an older version are noted at the first start`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            store.edit { it.remove(stringSetPreferencesKey("locked_scopes")) }
            assertEquals(LockMethod.NONE, repo(keyLost).securityFlow.first().methodOf(LockScope.LAUNCHER))

            // An unreadable value says nothing about which locks were on, so nothing is noted for it.
            AppLockManager(context, repo(down)).hashPlainCodes()
            AppLockManager(context, repo(working)).hashPlainCodes()

            assertEquals(LockMethod.FINGERPRINT, repo(keyLost).securityFlow.first().methodOf(LockScope.LAUNCHER))
        }

    // ── Changes while the stored locks can't be read ─────────────────

    @Test fun `a small change waits until the locks can be read`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            val locks = AppLockManager(context, repo(down))

            assertFalse(locks.setLayoutLocked(true))
            assertFalse(locks.setAppLocked("other", true))

            assertEquals(locked, repo(working).securityFlow.first())
        }

    @Test fun `a new lock can be set at once, and the codes of the others come back`() =
        runBlocking {
            for (phoneIsLocked in listOf(true, false)) {
                phoneLock(phoneIsLocked)
                repo(working).saveSecurity(locked)
                val locks = AppLockManager(context, repo(down))
                locks.allowChanges(LockScope.APPS)
                assertTrue(locks.setAppLock(LockMethod.PIN, "1357"))
                assertTrue(locks.setAppLocked("other", true))

                val repo = repo(working)
                repo.recoverStored()

                val now = repo.securityFlow.first()
                assertEquals(locked.launcherLockPin, now.launcherLockPin)
                assertEquals(locked.personalZonePin, now.personalZonePin)
                assertEquals(setOf("bank", "other"), now.lockedAppPackages)
                assertTrue(AppLockManager(context, repo).verify(LockScope.APPS, "1357"))
                assertFalse(AppLockManager(context, repo).verify(LockScope.APPS, "2468"))
            }
        }

    @Test fun `on a new phone every change works, and only the codes are gone`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            val repo = repo(keyLost)
            assertTrue(AppLockManager(context, repo).setLayoutLocked(true))
            repo.recoverStored()

            assertEquals(LockScope.entries.associateWith { LockMethod.FINGERPRINT }, repo.methods())
            assertTrue(repo.securityFlow.first().isLayoutLocked)
        }

    @Test fun `a lock whose code is lost opens when the phone's own lock is taken off, also after a change`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            val repo = repo(keyLost)
            AppLockManager(context, repo).setLayoutLocked(true)

            phoneLock(false)

            assertTrue(repo.methods().values.all { it == LockMethod.NONE })
        }

    @Test fun `whoever keeps watching gets the locks once the keystore answers`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            var broken = true
            val repo =
                repo(
                    mockk {
                        every { decrypt(any()) } answers {
                            if (broken) throw KeystoreUnavailableException(IllegalStateException())
                            firstArg<String>().removePrefix("enc:")
                        }
                    },
                )
            val seen = mutableListOf<SecuritySettings>()
            val watching = launch { repo.securityFlow.take(2).toList(seen) }
            while (seen.isEmpty()) delay(20)
            assertEquals(LockMethod.FINGERPRINT, seen.single().methodOf(LockScope.LAUNCHER))

            broken = false
            withTimeout(5_000) { watching.join() }

            assertEquals(locked, seen.last())
        }

    @Test fun `locks that can never be read are tried only once`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            val repo = repo(keyLost)
            repeat(3) { repo.saveAppearance(AppearanceSettings(gridColumns = 3 + it)) }
            repeat(3) { repo.securityFlow.first() }

            verify(exactly = 1) { keyLost.decrypt(any()) }
        }

    // ── Backup settings and restores ─────────────────────────────────

    @Test fun `what the user changes meanwhile is saved, and the NAS comes back`() =
        runBlocking {
            val mine = BackupSettings(nasAddress = "https://nas.example", nasUsername = "me", nasPassword = "secret")
            repo(working).saveBackup(mine)
            val daily: (BackupSettings) -> BackupSettings = { it.copy(autoBackupEnabled = true, schedule = BackupSchedule.DAILY) }
            assertTrue(repo(down).editBackup(evenIfUnreadable = true, daily))
            assertEquals(BackupSchedule.DAILY, repo(down).backupFlow.first().activeSchedule)

            val repo = repo(working)
            repo.recoverStored()

            assertEquals(daily(mine), repo.backupFlow.first())
        }

    @Test fun `unread backup settings aren't taken for the defaults`() =
        runBlocking {
            assertEquals(BackupSettings(), repo(down).backupOrNull())
            repo(working).saveBackup(BackupSettings(maxLocalBackupsToKeep = 0))

            assertNull(repo(down).backupOrNull())
            assertNull(repo(keyLost).backupOrNull())
            assertEquals(0, repo(working).backupOrNull()?.maxLocalBackupsToKeep)
        }

    @Test fun `a restore while nothing can be read takes no lock and no password from the phone`() =
        runBlocking {
            for (phoneIsLocked in listOf(true, false)) {
                phoneLock(phoneIsLocked)
                val mine = BackupSettings(nasAddress = "https://nas.example", nasPassword = "secret")
                repo(working).saveBackup(mine)
                val otherCode = CredentialHash.create("0000")
                repo(working).saveSecurity(locked.copy(launcherLockPin = otherCode))
                val file = repo(working).exportAllSettingsEncrypted("password")
                repo(working).saveSecurity(locked)

                assertEquals(ImportResult.OK_LOCKS_UNREADABLE, repo(down).importAllSettingsEncrypted(file, "password"))
                val repo = repo(working)
                repo.recoverStored()

                assertEquals(locked, repo.securityFlow.first())
                assertEquals(mine, repo.backupFlow.first())
            }
        }

    @Test fun `on a new phone a restore says that the phone's codes are lost`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            val file = repo(working).exportAllSettingsEncrypted("password")

            assertEquals(ImportResult.OK_LOCKS_UNREADABLE, repo(keyLost).importAllSettingsEncrypted(file, "password"))

            // Without a lock on the phone those locks are gone, so the backup's can take their place.
            repo(working).saveSecurity(locked)
            phoneLock(false)
            val open = repo(keyLost)
            assertEquals(ImportResult.OK, open.importAllSettingsEncrypted(file, "password"))
            assertEquals(locked, open.securityFlow.first())
        }

    @Test fun `the NAS and the schedule aren't replaced by defaults while they can't be read`() =
        runBlocking {
            val mine = BackupSettings(nasAddress = "https://nas.example", nasPassword = "secret")
            repo(working).saveBackup(mine)

            assertFalse(repo(down).editBackup { it.copy(lastBackupTimestamp = 5L) })

            assertEquals(mine, repo(working).backupFlow.first())
        }

    @Test fun `a lock without a code doesn't travel in a backup`() =
        runBlocking {
            repo(working).saveSecurity(locked)
            val backup = repo(keyLost).exportAllSettingsEncrypted("password")
            val other = repo(working)
            other.resetAll()

            assertEquals(ImportResult.OK_SET_LOCKS_AGAIN, other.importAllSettingsEncrypted(backup, "password"))
            assertTrue(other.methods().values.all { it == LockMethod.NONE })
        }
}
