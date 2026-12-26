package com.ailauncher.app.security

import android.app.Application
import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.security.AppLockManager.Companion.asCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The locks, against a real SettingsRepository on a temporary file. AndroidKeyStore doesn't
 * exist on the JVM, so the attempt counter and the old salt are in the plain fallback file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AppLockManagerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var repo: SettingsRepository
    private lateinit var locks: AppLockManager

    @Before fun setUp() {
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "settings.preferences_pb") }
        repo = SettingsRepository(context, store)
        locks = AppLockManager(context, repo)
    }

    @After fun tearDown() = scope.cancel()

    private fun oldPrefs() = context.getSharedPreferences("secure_lock_prefs_fallback", Context.MODE_PRIVATE)

    private suspend fun stored() = repo.securityFlow.first()

    // ── Codes ────────────────────────────────────────────────────────

    @Test fun `a code opens its lock and is never stored as typed`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")

            assertTrue(locks.verify(LockScope.APPS, "2468"))
            assertFalse(locks.verify(LockScope.APPS, "2469"))
            assertFalse(locks.verify(LockScope.APPS, ""))
            assertFalse("2468" in stored().appLockPin)
        }

    @Test fun `the launcher password is stored as a hash`() =
        runBlocking {
            locks.setLauncherLock(LockMethod.PASSWORD, "open sesame")

            assertFalse("open sesame" in stored().launcherLockPassword)
            assertTrue(locks.verify(LockScope.LAUNCHER, "open sesame"))
        }

    @Test fun `a launcher password an older version stored as typed is hashed at start and still works`() =
        runBlocking {
            repo.saveSecurity(
                SecuritySettings(
                    launcherLockEnabled = true,
                    launcherLockMethod = LockMethod.PASSWORD,
                    launcherLockPassword = "open sesame",
                ),
            )

            locks.hashPlainCodes()

            assertFalse("open sesame" in stored().launcherLockPassword)
            assertTrue(locks.verify(LockScope.LAUNCHER, "open sesame"))
        }

    @Test fun `a code still works on another phone`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")

            // What a restored backup looks like: the same settings, none of this install's own files.
            oldPrefs().edit().clear().commit()
            val otherPhone = AppLockManager(context, repo)

            assertTrue(otherPhone.verify(LockScope.APPS, "2468"))
        }

    @Test fun `the same code is stored differently each time`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")
            locks.setLauncherLock(LockMethod.PIN, "2468")

            assertNotEquals(stored().appLockPin, stored().launcherLockPin)
        }

    @Test fun `codes from older versions work and are upgraded`() =
        runBlocking {
            val salt = ByteArray(16) { it.toByte() }
            oldPrefs().edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).commit()
            val pbkdf2 =
                SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(PBEKeySpec("2468".toCharArray(), salt, 100_000, 256))
                    .encoded
            val sha256 = MessageDigest.getInstance("SHA-256").digest("2468".toByteArray())
            val old = mapOf("8.x to 10.x" to "pbkdf2:" + pbkdf2.hex(), "7.x" to sha256.hex(), "before that" to "2468")

            for ((version, value) in old) {
                repo.saveSecurity(SecuritySettings(appLockMethod = LockMethod.PIN, appLockPin = value))

                assertFalse(version, locks.verify(LockScope.APPS, "1111"))
                assertTrue(version, locks.verify(LockScope.APPS, "2468"))
                assertNotEquals(version, value, stored().appLockPin)
                assertTrue(version, locks.verify(LockScope.APPS, "2468"))
            }
        }

    @Test fun `a pattern from before 9 works and its raw form is dropped`() =
        runBlocking {
            val pattern = listOf(0, 1, 2, 5)
            repo.saveSecurity(SecuritySettings(appLockMethod = LockMethod.PATTERN, appLockPattern = pattern))

            assertTrue(locks.verify(LockScope.APPS, pattern.asCode()))

            assertEquals(emptyList<Int>(), stored().appLockPattern)
            assertTrue(locks.verify(LockScope.APPS, pattern.asCode()))
            assertFalse(locks.verify(LockScope.APPS, pattern.reversed().asCode()))
        }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    // ── Changing a lock ──────────────────────────────────────────────

    @Test fun `a lock can't be changed or removed without proving who you are`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")
            locks.setLauncherLock(LockMethod.PIN, "1357")
            locks.setPersonalZonePin("8642")
            locks.setAppLocked("com.bank", true)
            val before = stored()

            assertFalse(locks.setAppLock(LockMethod.NONE))
            assertFalse(locks.setAppLock(LockMethod.PIN, "0000"))
            assertFalse(locks.setAppLocked("com.bank", false))
            assertFalse(locks.setLauncherLock(LockMethod.NONE))
            assertFalse(locks.setPersonalZonePin(""))

            assertEquals(before, stored())
        }

    @Test fun `proving one lock doesn't open the others`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")
            locks.setLauncherLock(LockMethod.PIN, "1357")

            locks.allowChanges(LockScope.APPS)

            assertFalse(locks.setLauncherLock(LockMethod.NONE))
            assertTrue(locks.setAppLock(LockMethod.NONE))
            assertEquals("", stored().appLockPin)
        }

    @Test fun `permission to change ends when Settings closes and when the screen goes off`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")

            locks.allowChanges(LockScope.APPS)
            locks.forgetChangePermission()
            assertFalse(locks.mayChange(LockScope.APPS))

            locks.allowChanges(LockScope.APPS)
            locks.lockEverything()
            assertFalse(locks.mayChange(LockScope.APPS))
        }

    @Test fun `locking one more app never needs a code`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")

            assertTrue(locks.setAppLocked("com.bank", true))

            assertTrue(locks.isAppLocked("com.bank"))
        }

    @Test fun `edits at the same time all arrive`() =
        runBlocking {
            val apps = (1..20).map { "com.app$it" }

            apps.map { launch(Dispatchers.Default) { locks.setAppLocked(it, true) } }.joinAll()

            assertEquals(apps.toSet(), stored().lockedAppPackages)
        }

    // ── The launcher lock ────────────────────────────────────────────

    @Test fun `a launcher lock picked before 20, which never locked, stays off until it is turned on`() =
        runBlocking {
            repo.saveSecurity(SecuritySettings(launcherLockMethod = LockMethod.PIN, launcherLockPin = "1357"))

            assertEquals(LockMethod.NONE, locks.methodOf(LockScope.LAUNCHER))
        }

    @Test fun `turning the launcher lock on leaves an open launcher open until the screen goes off`() =
        runBlocking {
            locks.unlockLauncher()
            locks.setLauncherLock(LockMethod.PIN, "1357")
            assertEquals(LockMethod.PIN, locks.methodOf(LockScope.LAUNCHER))
            assertFalse(locks.launcherLocked.value)

            locks.lockEverything()
            assertTrue(locks.launcherLocked.value)

            locks.unlockLauncher()
            locks.lockLauncher() // the Quick Settings tile
            assertTrue(locks.launcherLocked.value)
        }

    @Test fun `the launcher starts locked in a new process`() {
        assertTrue(AppLockManager(context, repo).launcherLocked.value)
    }

    @Test fun `a method whose code is missing locks nothing`() {
        val broken = SecuritySettings(appLockMethod = LockMethod.PIN, launcherLockEnabled = true, launcherLockMethod = LockMethod.PASSWORD)

        for (scope in LockScope.entries) assertEquals(scope.name, LockMethod.NONE, broken.methodOf(scope))
    }

    // ── App unlocks, the Personal Zone, wrong attempts ───────────────

    @Test fun `an opened app asks again after the screen went off`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")
            locks.setAppLocked("com.bank", true)
            locks.grantAppUnlock("com.bank")
            assertFalse(locks.isAppLocked("com.bank"))
            val relocks = locks.relocks.value

            locks.lockEverything()

            assertTrue(locks.isAppLocked("com.bank"))
            assertNotEquals(relocks, locks.relocks.value)
        }

    @Test fun `the zone opens only with its own PIN`() =
        runBlocking {
            // Anyone holding the phone can turn the app lock on when it is off, with a code of their own.
            locks.setAppLock(LockMethod.PIN, "2468")
            locks.setPersonalZonePin("8642")

            assertTrue(locks.verify(LockScope.PERSONAL_ZONE, "8642"))
            assertFalse(locks.verify(LockScope.PERSONAL_ZONE, "2468"))
            assertFalse(locks.verify(LockScope.APPS, "8642"))
        }

    @Test fun `a wrong zone PIN counts as one attempt, and five of them start a wait`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")
            locks.setPersonalZonePin("8642")

            repeat(4) { assertFalse(locks.verify(LockScope.PERSONAL_ZONE, "0000")) }
            assertEquals(0L, locks.lockoutRemainingMs(LockScope.PERSONAL_ZONE))

            assertFalse(locks.verify(LockScope.PERSONAL_ZONE, "0000"))
            assertTrue(locks.lockoutRemainingMs(LockScope.PERSONAL_ZONE) > 0)
            assertFalse("the right code has to wait too", locks.verify(LockScope.PERSONAL_ZONE, "8642"))

            // The wait is kept across a restart of the app.
            assertTrue(AppLockManager(context, repo).lockoutRemainingMs(LockScope.PERSONAL_ZONE) > 0)
        }

    @Test fun `wrong codes for one lock don't touch another`() =
        runBlocking {
            locks.setAppLock(LockMethod.PIN, "2468")
            locks.setPersonalZonePin("8642")

            repeat(4) { locks.verify(LockScope.PERSONAL_ZONE, "0000") }
            assertTrue(locks.verify(LockScope.APPS, "2468"))
            locks.verify(LockScope.PERSONAL_ZONE, "0000")

            assertTrue("a right app PIN must not buy more guesses", locks.lockoutRemainingMs(LockScope.PERSONAL_ZONE) > 0)
            assertEquals(0L, locks.lockoutRemainingMs(LockScope.APPS))
        }

    @Test fun `the phone's own lock ends the wait`() =
        runBlocking {
            locks.setPersonalZonePin("8642")
            repeat(5) { locks.verify(LockScope.PERSONAL_ZONE, "0000") }

            locks.forgetAttempts(LockScope.PERSONAL_ZONE)

            assertTrue(locks.verify(LockScope.PERSONAL_ZONE, "8642"))
        }

    @Test fun `a clock that was moved back doesn't lock the user out for longer`() =
        runBlocking {
            locks.setPersonalZonePin("8642")
            val nextYear = System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000
            oldPrefs().edit().putLong("lockout_until_PERSONAL_ZONE", nextYear).commit()

            assertTrue(AppLockManager(context, repo).verify(LockScope.PERSONAL_ZONE, "8642"))
        }

    @Test fun `the screen going off while a code is checked keeps the lock closed`() =
        runBlocking {
            locks.setLauncherLock(LockMethod.PIN, "1357")
            locks.lockEverything()

            val verdict = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) { locks.verify(LockScope.LAUNCHER, "1357") }
            while (verdict.isActive) locks.lockEverything()

            assertFalse(verdict.await())
        }
}
