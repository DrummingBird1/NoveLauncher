package com.ailauncher.app.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * The app lock, the launcher lock and the Personal Zone PIN.
 *
 * v20: the launcher lock is enforced (it could be set before, but nothing asked for it), and
 * a lock that is set can only be changed or removed after [verify] or the phone's own lock.
 * That rule lives here, in [change], so no screen can skip it.
 */
class AppLockManager(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
) {
    // Touched from the main thread (dialogs, the screen-off receiver) and from background
    // dispatchers (verify), hence the concurrent types.
    private val unlockCache = ConcurrentHashMap<String, Long>()
    private val changeAllowedUntil = ConcurrentHashMap<LockScope, Long>()

    /** Serialises read-then-write of the settings, so two edits can't undo each other. */
    private val editing = Mutex()

    private val _launcherLocked = MutableStateFlow(true)

    /**
     * Whether the launcher has to be unlocked before it shows anything, if a launcher lock is
     * on. True in a new process, after the screen went off and after "lock now".
     */
    val launcherLocked: StateFlow<Boolean> = _launcherLocked.asStateFlow()

    private val _relocks = MutableStateFlow(0)

    /** Grows every time everything is locked again; screens use it to forget an unlock. */
    val relocks: StateFlow<Int> = _relocks.asStateFlow()

    // ── Wrong attempts ───────────────────────────────────────────────

    // Persisted, so force-stopping the app doesn't reset the growing wait between guesses.
    private val failedAttempts = AtomicInteger(0)
    private val lockoutUntil = AtomicLong(0L)
    private val lockoutHydrated = AtomicBoolean(false)

    // Reading the preferences sets up the keystore the first time: never on the main thread.
    private fun hydrateLockoutIfNeeded() {
        if (lockoutHydrated.compareAndSet(false, true)) {
            runCatching {
                failedAttempts.set(securePrefs.getInt(ATTEMPTS_KEY, 0))
                lockoutUntil.set(securePrefs.getLong(LOCKOUT_UNTIL_KEY, 0L))
            }
        }
    }

    private fun persistLockout() {
        runCatching {
            securePrefs
                .edit()
                .putInt(ATTEMPTS_KEY, failedAttempts.get())
                .putLong(LOCKOUT_UNTIL_KEY, lockoutUntil.get())
                .apply()
        }
    }

    /** Milliseconds until the next attempt counts, 0 when there is no wait. */
    suspend fun lockoutRemainingMs(): Long =
        withContext(Dispatchers.IO) {
            hydrateLockoutIfNeeded()
            (lockoutUntil.get() - System.currentTimeMillis()).coerceAtLeast(0L)
        }

    private suspend fun recordFailure() =
        withContext(Dispatchers.IO) {
            hydrateLockoutIfNeeded()
            val attempts = failedAttempts.incrementAndGet()
            if (attempts >= MAX_ATTEMPTS) {
                val backoff = LOCKOUT_DURATION_MS * (1 shl (attempts - MAX_ATTEMPTS).coerceAtMost(5))
                lockoutUntil.set(System.currentTimeMillis() + backoff)
            }
            persistLockout()
        }

    private suspend fun recordSuccess() =
        withContext(Dispatchers.IO) {
            lockoutHydrated.set(true)
            failedAttempts.set(0)
            lockoutUntil.set(0L)
            persistLockout()
        }

    // ── Locking again ────────────────────────────────────────────────

    /** Forgets which apps are open. Also called after a while away from the launcher. */
    fun clearUnlockCache() = unlockCache.clear()

    /** The screen went off: everything asks again. */
    fun lockEverything() {
        clearUnlockCache()
        forgetChangePermission()
        lockLauncher()
        _relocks.update { it + 1 }
    }

    /** The Quick Settings tile's "lock now". */
    fun lockLauncher() {
        _launcherLocked.value = true
    }

    fun unlockLauncher() {
        _launcherLocked.value = false
    }

    // ── Stored codes ─────────────────────────────────────────────────

    private enum class Slot(
        val read: (SecuritySettings) -> String,
        val write: (SecuritySettings, String) -> SecuritySettings,
    ) {
        APP_PIN({ it.appLockPin }, { s, v -> s.copy(appLockPin = v) }),
        APP_PASSWORD({ it.appLockPassword }, { s, v -> s.copy(appLockPassword = v) }),

        // The raw list is what versions before 9 stored; it reads as a plain code.
        APP_PATTERN(
            { it.appLockPatternHash.ifEmpty { it.appLockPattern.asCode() } },
            { s, v -> s.copy(appLockPatternHash = v, appLockPattern = emptyList()) },
        ),
        LAUNCHER_PIN({ it.launcherLockPin }, { s, v -> s.copy(launcherLockPin = v) }),
        LAUNCHER_PASSWORD({ it.launcherLockPassword }, { s, v -> s.copy(launcherLockPassword = v) }),
        ZONE_PIN({ it.personalZonePin }, { s, v -> s.copy(personalZonePin = v) }),
    }

    private val securePrefs: SharedPreferences by lazy {
        try {
            val masterKey =
                MasterKey
                    .Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
            EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (_: Exception) {
            // No usable keystore: plain preferences. They hold no code, only the attempt
            // counter and the salt that values from 8.x to 10.x were made with.
            context.getSharedPreferences("${SECURE_PREFS}_fallback", Context.MODE_PRIVATE)
        }
    }

    /** The one salt per install that codes from 8.x to 10.x were hashed with. */
    private fun deviceSalt(): ByteArray {
        securePrefs.getString(SALT_KEY, null)?.let { return Base64.decode(it, Base64.NO_WRAP) }
        // Nothing was ever hashed with it here, so any salt gives the right answer: no match.
        return ByteArray(16).also { SecureRandom().nextBytes(it) }
    }

    private suspend fun security(): SecuritySettings = settingsRepo.securityFlow.first()

    private suspend fun edit(change: (SecuritySettings) -> SecuritySettings) =
        editing.withLock {
            val current = security()
            val next = change(current)
            if (next != current) settingsRepo.saveSecurity(next)
        }

    /**
     * Replaces codes that are readable as they are with hashes. The launcher password was
     * stored that way until 10.x. Runs once per process, in the background.
     */
    suspend fun hashPlainCodes() {
        val stored = security()
        val plain = Slot.entries.filter { CredentialHash.isPlain(it.read(stored)) }
        if (plain.isEmpty()) return
        val hashed = withContext(Dispatchers.Default) { plain.associateWith { CredentialHash.create(it.read(stored)) } }
        edit { current ->
            hashed.entries.fold(current) { s, (slot, value) -> if (slot.read(s) == slot.read(stored)) slot.write(s, value) else s }
        }
    }

    // ── Questions ────────────────────────────────────────────────────

    suspend fun isAppLocked(packageName: String): Boolean {
        val sec = security()
        if (sec.methodOf(LockScope.APPS) == LockMethod.NONE) return false
        if (packageName !in sec.lockedAppPackages) return false
        return System.currentTimeMillis() >= (unlockCache[packageName] ?: 0L)
    }

    /** How [scope] is locked now; NONE when it isn't. */
    suspend fun methodOf(scope: LockScope): LockMethod = security().methodOf(scope)

    // ── Proving it's you ─────────────────────────────────────────────

    /**
     * Checks a PIN, a password or a pattern ([asCode]) against what protects [scope]. A wrong
     * one counts once, and after a few of them every answer is no until the wait is over.
     */
    suspend fun verify(
        scope: LockScope,
        code: String,
    ): Boolean {
        if (lockoutRemainingMs() > 0) return false
        val sec = security()
        val slots =
            when (scope) {
                LockScope.APPS -> listOfNotNull(appSlot(sec.appLockMethod))

                LockScope.LAUNCHER -> listOfNotNull(launcherSlot(sec.methodOf(LockScope.LAUNCHER)))

                // The app PIN opens the zone too, as it always has.
                LockScope.PERSONAL_ZONE -> listOfNotNull(Slot.ZONE_PIN, Slot.APP_PIN.takeIf { sec.appLockMethod == LockMethod.PIN })
            }
        for (slot in slots) {
            val stored = slot.read(sec)
            val upgraded =
                withContext(Dispatchers.Default) {
                    when {
                        !CredentialHash.matches(code, stored, ::deviceSalt) -> null
                        CredentialHash.isCurrent(stored) -> stored
                        else -> CredentialHash.create(code)
                    }
                } ?: continue
            if (upgraded != stored) edit { if (slot.read(it) == stored) slot.write(it, upgraded) else it }
            recordSuccess()
            return true
        }
        recordFailure()
        return false
    }

    private fun appSlot(method: LockMethod): Slot? =
        when (method) {
            LockMethod.PIN -> Slot.APP_PIN
            LockMethod.PASSWORD -> Slot.APP_PASSWORD
            LockMethod.PATTERN -> Slot.APP_PATTERN
            LockMethod.NONE, LockMethod.FINGERPRINT, LockMethod.FACE -> null
        }

    private fun launcherSlot(method: LockMethod): Slot? =
        when (method) {
            LockMethod.PIN -> Slot.LAUNCHER_PIN
            LockMethod.PASSWORD -> Slot.LAUNCHER_PASSWORD
            else -> null
        }

    /** The app opens without asking for a few minutes. */
    fun grantAppUnlock(packageName: String) {
        unlockCache[packageName] = System.currentTimeMillis() + UNLOCK_DURATION_MS
    }

    // ── Changing a lock ──────────────────────────────────────────────

    /** True when [scope] isn't locked, or the user has just proven who they are for it. */
    suspend fun mayChange(scope: LockScope): Boolean =
        methodOf(scope) == LockMethod.NONE || System.currentTimeMillis() < (changeAllowedUntil[scope] ?: 0L)

    /** Call after [verify], a biometric or the phone's own lock said yes for [scope]. */
    fun allowChanges(scope: LockScope) {
        changeAllowedUntil[scope] = System.currentTimeMillis() + UNLOCK_DURATION_MS
    }

    /** Leaving Settings: the next change asks again. */
    fun forgetChangePermission() = changeAllowedUntil.clear()

    /** False, with nothing changed, when [scope] is locked and wasn't opened first. */
    private suspend fun change(
        scope: LockScope,
        change: (SecuritySettings) -> SecuritySettings,
    ): Boolean {
        if (!mayChange(scope)) return false
        edit(change)
        return true
    }

    /**
     * Sets how the chosen apps are locked. [code] is the new PIN, password or pattern
     * ([asCode]); NONE and the biometric methods have none.
     */
    suspend fun setAppLock(
        method: LockMethod,
        code: String = "",
    ): Boolean {
        val slot = appSlot(method)
        val hash = slot?.let { hashNew(code) }
        return change(LockScope.APPS) { s ->
            // Codes of the method that was in use before don't stay behind.
            val cleared =
                s.copy(
                    appLockMethod = method,
                    appLockPin = "",
                    appLockPassword = "",
                    appLockPatternHash = "",
                    appLockPattern = emptyList(),
                )
            if (slot != null && hash != null) slot.write(cleared, hash) else cleared
        }
    }

    /** Turns the launcher lock on, or off with NONE. The launcher stays open until it locks next. */
    suspend fun setLauncherLock(
        method: LockMethod,
        code: String = "",
    ): Boolean {
        require(method != LockMethod.PATTERN) { "The launcher lock has no pattern" }
        val slot = launcherSlot(method)
        val hash = slot?.let { hashNew(code) }
        unlockLauncherIfOff()
        return change(LockScope.LAUNCHER) { s ->
            val cleared =
                s.copy(
                    launcherLockEnabled = method != LockMethod.NONE,
                    launcherLockMethod = method,
                    launcherLockPin = "",
                    launcherLockPassword = "",
                )
            if (slot != null && hash != null) slot.write(cleared, hash) else cleared
        }
    }

    /** Without this, turning the lock on would lock the user out of the screen they are on. */
    private suspend fun unlockLauncherIfOff() {
        if (methodOf(LockScope.LAUNCHER) == LockMethod.NONE) unlockLauncher()
    }

    /** An empty [pin] removes it, and the zone is open. */
    suspend fun setPersonalZonePin(pin: String): Boolean {
        val hash = if (pin.isEmpty()) "" else hashNew(pin)
        return change(LockScope.PERSONAL_ZONE) { it.copy(personalZonePin = hash) }
    }

    private suspend fun hashNew(code: String): String {
        require(code.isNotEmpty()) { "A lock needs a code" }
        return withContext(Dispatchers.Default) { CredentialHash.create(code) }
    }

    /** Locking one more app is always fine; taking one off the list needs [mayChange]. */
    suspend fun setAppLocked(
        packageName: String,
        locked: Boolean,
    ): Boolean {
        if (locked) {
            edit { it.copy(lockedAppPackages = it.lockedAppPackages + packageName) }
            return true
        }
        return change(LockScope.APPS) { it.copy(lockedAppPackages = it.lockedAppPackages - packageName) }
    }

    suspend fun setLayoutLocked(locked: Boolean) = edit { it.copy(isLayoutLocked = locked) }

    companion object {
        /** A pattern as the text [verify] and [setAppLock] take. */
        fun List<Int>.asCode(): String = joinToString("-")

        private const val UNLOCK_DURATION_MS = 5 * 60 * 1000L
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L // grows after repeated trips
        private const val SECURE_PREFS = "secure_lock_prefs"
        private const val SALT_KEY = "salt"
        private const val ATTEMPTS_KEY = "failed_attempts"
        private const val LOCKOUT_UNTIL_KEY = "lockout_until"
    }
}
