package com.ailauncher.app.data

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.security.CredentialHash
import com.ailauncher.app.security.KeystoreUnavailableException
import com.ailauncher.app.security.SecureCrypto
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
    private val keyLost = mockk<SecureCrypto> { every { decrypt(any()) } returns null }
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
                        LockScope.PERSONAL_ZONE to LockMethod.PIN,
                    ),
                    repo.methods(),
                )
                val locks = AppLockManager(context, repo)
                listOf("", "2468", CredentialHash.UNREADABLE).forEach { assertFalse(locks.verify(LockScope.PERSONAL_ZONE, it)) }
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

    @Test fun `the NAS and the schedule aren't replaced by defaults while they can't be read`() =
        runBlocking {
            val mine = BackupSettings(nasAddress = "https://nas.example", nasPassword = "secret")
            repo(working).saveBackup(mine)

            repo(down).editBackup { it.copy(lastBackupTimestamp = 5L) }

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
