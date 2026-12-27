package com.ailauncher.app.data.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10: starts apps and app shortcuts through [LauncherApps], so the right
 * activity opens in the right profile (personal, work, Private Space).
 *
 * This only *starts* things. The app-lock check happens before any of these
 * are called — see LauncherActivity.launchAppWithLockCheck.
 */
@Singleton
class AppLauncher
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val launcherApps = context.getSystemService(LauncherApps::class.java)
        private val userManager = context.getSystemService(UserManager::class.java)

        /** v20: null when the app's profile is gone. Never the personal profile instead: that is another copy of the app. */
        private fun userOf(app: AppInfo): UserHandle? =
            if (app.profile == AppProfile.PERSONAL) Process.myUserHandle() else userManager.getUserForSerialNumber(app.userSerial)

        private fun componentOf(app: AppInfo) = ComponentName(app.packageName, app.activityName)

        /**
         * v20: a shortcut on the home screen, or null once its app no longer offers it.
         * A restored layout's shortcuts are not pinned here, so the app's own lists are
         * searched too unless [pinnedOnly]. v20: also null when its profile is gone, not the
         * personal app's shortcut of the same name.
         */
        fun homeShortcut(
            packageName: String,
            shortcutId: String,
            userSerial: Long,
            pinnedOnly: Boolean = false,
        ): ShortcutInfo? {
            if (!hasShortcutAccess()) return null
            return try {
                val query =
                    LauncherApps
                        .ShortcutQuery()
                        .setPackage(packageName)
                        .setShortcutIds(listOf(shortcutId))
                        .setQueryFlags(
                            if (pinnedOnly) {
                                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                            } else {
                                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
                                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                            },
                        )
                userManager.getUserForSerialNumber(userSerial)?.let { launcherApps.getShortcuts(query, it) }?.firstOrNull()
            } catch (e: Exception) {
                Timber.w(e, "Pinned shortcut could not be read")
                null
            }
        }

        /**
         * v20: tells the system which of an app's shortcuts are still on the home screen. That
         * replaces the whole list, so for a profile that is gone nothing may be sent: v20, the
         * personal app lost all of its pinned shortcuts with the last one of the work profile.
         */
        fun keepPinned(
            packageName: String,
            userSerial: Long,
            shortcutIds: List<String>,
        ) {
            val user = userManager.getUserForSerialNumber(userSerial) ?: return
            try {
                launcherApps.pinShortcuts(packageName, shortcutIds, user)
            } catch (e: Exception) {
                Timber.w(e, "pinShortcuts failed for %s", packageName)
            }
        }

        /**
         * Returns false if nothing could be started (app uninstalled, profile locked, …).
         * v20: only a personal app is then tried by its package name, which always opens the personal copy.
         */
        fun launch(
            app: AppInfo,
            sourceBounds: Rect? = null,
            options: Bundle? = null,
        ): Boolean {
            val user = userOf(app)
            if (app.activityName.isNotBlank() && user != null) {
                try {
                    launcherApps.startMainActivity(componentOf(app), user, sourceBounds, options)
                    return true
                } catch (e: Exception) {
                    Timber.w(e, "startMainActivity failed for %s", app.key)
                }
            }
            return app.profile == AppProfile.PERSONAL && launchPackage(app.packageName)
        }

        /** Personal-profile launch by package name only (Personal Zone, news app, tests). */
        fun launchPackage(packageName: String): Boolean {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            return try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: Exception) {
                Timber.w(e, "No launch activity for %s", packageName)
                false
            }
        }

        /** Returns false if it could not be opened; like [launch], it never shows another copy's page instead. */
        fun openAppInfo(app: AppInfo): Boolean {
            val user = userOf(app)
            if (app.activityName.isNotBlank() && user != null) {
                try {
                    launcherApps.startAppDetailsActivity(componentOf(app), user, null, null)
                    return true
                } catch (e: Exception) {
                    Timber.w(e, "startAppDetailsActivity failed for %s", app.key)
                }
            }
            return app.profile == AppProfile.PERSONAL && startForPackage(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        }

        /** Uninstall is offered for personal-profile apps only; other profiles go through App info. */
        fun requestUninstall(app: AppInfo): Boolean = startForPackage(Intent.ACTION_DELETE, app)

        private fun startForPackage(
            action: String,
            app: AppInfo,
        ): Boolean =
            try {
                context.startActivity(Intent(action, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: Exception) {
                Timber.w(e, "%s failed for %s", action, app.key)
                false
            }

        /**
         * App shortcuts (static manifest + dynamic + pinned), e.g. "New chat".
         * Only the default home app may read them; returns empty otherwise.
         */
        fun shortcutsFor(
            app: AppInfo,
            max: Int = 5,
        ): List<ShortcutInfo> {
            val user = userOf(app)
            if (user == null || !hasShortcutAccess()) return emptyList()
            return try {
                val query =
                    LauncherApps
                        .ShortcutQuery()
                        .setPackage(app.packageName)
                        .setQueryFlags(APP_SHORTCUTS)
                        .apply { if (app.activityName.isNotBlank()) setActivity(componentOf(app)) }
                (launcherApps.getShortcuts(query, user) ?: emptyList())
                    .filter { it.isEnabled }
                    .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
                    .take(max)
            } catch (e: Exception) {
                // SecurityException if we lost the home role between the check and the call.
                Timber.w(e, "getShortcuts failed for %s", app.key)
                emptyList()
            }
        }

        /**
         * v20: the shortcuts of all these [apps], each with the app it belongs to, in the order of
         * [apps]. One query per profile: asking app by app takes a few hundred calls to the system
         * on a full phone. It answers for every app there, so what wasn't asked for is dropped here.
         */
        fun shortcutsOf(apps: List<AppInfo>): List<Pair<AppInfo, ShortcutInfo>> {
            if (!hasShortcutAccess()) return emptyList()
            val place = apps.withIndex().associate { (i, app) -> app.key to i }
            return apps
                .groupBy(::userOf)
                .flatMap { (user, theirs) ->
                    if (user == null) return@flatMap emptyList()
                    val byPackage = theirs.groupBy { it.packageName }
                    try {
                        launcherApps
                            .getShortcuts(LauncherApps.ShortcutQuery().setQueryFlags(APP_SHORTCUTS), user)
                            .orEmpty()
                            .filter { it.isEnabled }
                            .mapNotNull { shortcut ->
                                val owners = byPackage[shortcut.`package`] ?: return@mapNotNull null
                                (owners.firstOrNull { it.activityName == shortcut.activity?.className } ?: owners.first()) to shortcut
                            }
                    } catch (e: Exception) {
                        // A paused or locked profile refuses.
                        Timber.w(e, "getShortcuts failed for a profile")
                        emptyList()
                    }
                }.sortedBy { (app) -> place[app.key] }
        }

        fun shortcutIcon(shortcut: ShortcutInfo): Drawable? =
            try {
                launcherApps.getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
            } catch (_: Exception) {
                null
            }

        /** With the app's badge, and the work profile's on a work shortcut. */
        fun badgedShortcutIcon(shortcut: ShortcutInfo): Drawable? =
            try {
                launcherApps.getShortcutBadgedIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
            } catch (_: Exception) {
                null
            }

        fun startShortcut(shortcut: ShortcutInfo): Boolean =
            try {
                launcherApps.startShortcut(shortcut, null, null)
                true
            } catch (e: Exception) {
                Timber.w(e, "startShortcut failed for %s", shortcut.id)
                false
            }

        fun hasShortcutAccess(): Boolean =
            try {
                launcherApps.hasShortcutHostPermission()
            } catch (_: Exception) {
                false
            }

        private companion object {
            const val APP_SHORTCUTS =
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
        }
    }
