package com.ailauncher.app.domain.models

import androidx.annotation.StringRes
import com.ailauncher.app.R
import com.ailauncher.app.domain.gestures.GestureAction
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.gestures.IconSwipe
import kotlinx.serialization.Serializable

/**
 * App lock + per-app hiding + gesture toggles. Anything that gates the user
 * away from content, plus the smart-control toggles tied to security UX
 * (haptic feedback, etc.).
 */

@Serializable enum class LockMethod(
    @StringRes val displayNameRes: Int,
) {
    NONE(R.string.lock_method_none),
    PIN(R.string.lock_method_pin),
    PASSWORD(R.string.lock_method_password),
    PATTERN(R.string.lock_method_pattern),
    FINGERPRINT(R.string.lock_method_fingerprint),
    FACE(R.string.lock_method_face),
}

/** What a code protects. Proving one of them opens only that one. */
enum class LockScope {
    /** The apps chosen in Settings, Security. */
    APPS,

    /** The whole launcher. */
    LAUNCHER,

    /** The Personal Zone page and the list of apps in it. */
    PERSONAL_ZONE,
}

/** v20: in place of a code that was set but can't be read any more. Nothing typed matches it. */
const val LOST_CODE = "unreadable:"

/** Used only as the starting point of [SecuritySettings.withoutLock]. */
private val NO_LOCKS = SecuritySettings()

@Serializable data class SecuritySettings(
    val appLockMethod: LockMethod = LockMethod.NONE,
    val appLockPin: String = "",
    val appLockPassword: String = "",
    // v9: pattern is now PBKDF2-hashed like PIN/password. [appLockPattern] (raw list)
    // is retained only to migrate legacy installs on the next successful verify; new
    // patterns write [appLockPatternHash] and leave the list empty.
    val appLockPattern: List<Int> = emptyList(),
    val appLockPatternHash: String = "",
    val lockedAppPackages: Set<String> = emptySet(),
    val isLayoutLocked: Boolean = false,
    // v20: the launcher lock is on. Versions before 20 let the user pick a method that was
    // never asked for, so a method stored by one of them doesn't start locking by surprise.
    val launcherLockEnabled: Boolean = false,
    val launcherLockMethod: LockMethod = LockMethod.NONE,
    val launcherLockPin: String = "",
    val launcherLockPassword: String = "",
    val personalZonePin: String = "",
) {
    /** How [scope] is locked now. A method whose code is missing locks nothing: no answer could open it. */
    fun methodOf(scope: LockScope): LockMethod =
        when (scope) {
            LockScope.APPS -> {
                appLockMethod.takeUnless {
                    (it == LockMethod.PIN && appLockPin.isEmpty()) ||
                        (it == LockMethod.PASSWORD && appLockPassword.isEmpty()) ||
                        (it == LockMethod.PATTERN && appLockPatternHash.isEmpty() && appLockPattern.isEmpty())
                }
            }

            LockScope.LAUNCHER -> {
                launcherLockMethod.takeUnless {
                    !launcherLockEnabled ||
                        (it == LockMethod.PIN && launcherLockPin.isEmpty()) ||
                        (it == LockMethod.PASSWORD && launcherLockPassword.isEmpty())
                }
            }

            LockScope.PERSONAL_ZONE -> {
                when (personalZonePin) {
                    "" -> LockMethod.NONE
                    LOST_CODE -> LockMethod.FINGERPRINT
                    else -> LockMethod.PIN
                }
            }
        } ?: LockMethod.NONE

    /** The stored code that opens [scope]; empty when it has none (no lock, biometrics, an old raw pattern). */
    fun codeOf(scope: LockScope): String =
        when (methodOf(scope)) {
            LockMethod.PIN -> {
                when (scope) {
                    LockScope.APPS -> appLockPin
                    LockScope.LAUNCHER -> launcherLockPin
                    LockScope.PERSONAL_ZONE -> personalZonePin
                }
            }

            LockMethod.PASSWORD -> {
                if (scope == LockScope.APPS) appLockPassword else launcherLockPassword
            }

            LockMethod.PATTERN -> {
                appLockPatternHash
            }

            else -> {
                ""
            }
        }

    /** The whole lock of [scope], its method and every code, as it is in [other]. */
    fun withLockOf(
        scope: LockScope,
        other: SecuritySettings,
    ): SecuritySettings =
        when (scope) {
            LockScope.APPS -> {
                copy(
                    appLockMethod = other.appLockMethod,
                    appLockPin = other.appLockPin,
                    appLockPassword = other.appLockPassword,
                    appLockPattern = other.appLockPattern,
                    appLockPatternHash = other.appLockPatternHash,
                )
            }

            LockScope.LAUNCHER -> {
                copy(
                    launcherLockEnabled = other.launcherLockEnabled,
                    launcherLockMethod = other.launcherLockMethod,
                    launcherLockPin = other.launcherLockPin,
                    launcherLockPassword = other.launcherLockPassword,
                )
            }

            LockScope.PERSONAL_ZONE -> {
                copy(personalZonePin = other.personalZonePin)
            }
        }

    fun withoutLock(scope: LockScope): SecuritySettings = withLockOf(scope, NO_LOCKS)

    /** v20: [scope] stays locked although its code is lost, and the phone's own lock opens it. */
    fun withLostCode(scope: LockScope): SecuritySettings =
        withoutLock(scope).let {
            when (scope) {
                LockScope.APPS -> {
                    it.copy(appLockMethod = LockMethod.FINGERPRINT, appLockPin = LOST_CODE)
                }

                LockScope.LAUNCHER -> {
                    it.copy(launcherLockEnabled = true, launcherLockMethod = LockMethod.FINGERPRINT, launcherLockPin = LOST_CODE)
                }

                LockScope.PERSONAL_ZONE -> {
                    it.copy(personalZonePin = LOST_CODE)
                }
            }
        }

    fun isCodeLost(scope: LockScope): Boolean =
        LOST_CODE ==
            when (scope) {
                LockScope.APPS -> appLockPin
                LockScope.LAUNCHER -> launcherLockPin
                LockScope.PERSONAL_ZONE -> personalZonePin
            }

    /** Without the codes that open nothing now: of a lock that is off, or from before its method was changed. */
    fun withoutUnusedCodes(): SecuritySettings {
        val apps = methodOf(LockScope.APPS)
        val launcher = methodOf(LockScope.LAUNCHER)
        return copy(
            appLockPin = appLockPin.takeIf { apps == LockMethod.PIN }.orEmpty(),
            appLockPassword = appLockPassword.takeIf { apps == LockMethod.PASSWORD }.orEmpty(),
            appLockPattern = appLockPattern.takeIf { apps == LockMethod.PATTERN }.orEmpty(),
            appLockPatternHash = appLockPatternHash.takeIf { apps == LockMethod.PATTERN }.orEmpty(),
            launcherLockPin = launcherLockPin.takeIf { launcher == LockMethod.PIN }.orEmpty(),
            launcherLockPassword = launcherLockPassword.takeIf { launcher == LockMethod.PASSWORD }.orEmpty(),
        )
    }
}

@Serializable data class HiddenAppsSettings(
    val hiddenPackages: Set<String> = emptySet(),
    val privateFolderPackages: Set<String> = emptySet(),
)

// v5: Gesture settings with UI
@Serializable data class SmartControlSettings(
    val gesturesEnabled: Boolean = true,
    val doubleTapToSleep: Boolean = false,
    val swipeDownNotifications: Boolean = true,
    val swipeUpAppDrawer: Boolean = true,
    // Vibrate when an app's long-press sheet opens (Home and Apps). Settings → Gestures.
    val hapticFeedback: Boolean = true,
    val reduceMotion: Boolean = false,
    // v20: apps open from where they were touched and folders grow open. New installs have it on.
    val fullMotion: Boolean = false,
    // v10: opt-in. Asks GitHub's public API for the latest release at most once a
    // day; the only data sent is the request itself (IP + User-Agent).
    val checkForUpdates: Boolean = false,
    // v20: what each home-screen gesture does (GestureTable.kt). Null until it is first changed:
    // the three switches above decide until then, so an update or an old backup changes nothing.
    val gestures: Map<HomeGesture, GestureAction>? = null,
    // v20: apps whose icon on the home screen has a swipe up of its own.
    val iconSwipes: List<IconSwipe> = emptyList(),
    // v20: which days the suggestions treat as the weekend. Settings → Appearance.
    val weekend: WeekendDays = WeekendDays.AUTOMATIC,
)
