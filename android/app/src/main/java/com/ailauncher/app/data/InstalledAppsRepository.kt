package com.ailauncher.app.data

import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.ailauncher.app.data.icons.AppIcons
import com.ailauncher.app.data.icons.IconState
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.AppStyle
import com.ailauncher.app.domain.models.IconShape
import com.ailauncher.app.domain.models.ProfileState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Retrieves every launchable app the user can see, across all of their profiles.
 *
 * v10: built on [LauncherApps] instead of `PackageManager.queryIntentActivities`.
 * The PackageManager query only ever sees the current user, so:
 * - work-profile apps never appeared at all;
 * - Android 15's Private Space was invisible (it is only exposed to the default
 *   launcher, through LauncherApps, with ACCESS_HIDDEN_PROFILES);
 * - app shortcuts and per-profile launching weren't possible.
 *
 * Profiles in quiet mode (work apps paused, Private Space locked) contribute no
 * apps; [getProfiles] reports them so the UI can offer to turn them back on.
 *
 * v9 caching carries over: the list is computed once and held until something
 * actually changes. A [LauncherApps.Callback] (covers every profile, unlike the
 * old package broadcasts) and profile-availability broadcasts invalidate it,
 * and [changes] tells the ViewModel to refresh immediately — the user may
 * unlock Private Space without ever leaving the launcher, so waiting for the
 * next onResume isn't good enough.
 *
 * Singleton via Hilt — callbacks stay registered for the process lifetime.
 */
class InstalledAppsRepository(
    private val context: Context,
    private val categoryProvider: AppCategoryProvider,
    private val iconCache: IconCache,
    private val appIcons: AppIcons,
) : com.ailauncher.app.domain.repository.InstalledAppsRepository {
    /** [undressed] is the list before the user's own names and icons, so changing one of those scans nothing again. */
    private data class Snapshot(
        val style: AppStyle,
        val icons: IconState,
        val undressed: List<AppInfo>,
        val apps: List<AppInfo>,
        val generation: Int,
    )

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)

    private val cache = AtomicReference<Snapshot?>(null)

    /** Goes up with every change, so that a list whose reading began before one isn't taken for the list after it. */
    private val generation = AtomicInteger()

    private fun current(): Snapshot? = cache.get()?.takeIf { it.generation == generation.get() }

    private val refreshMutex = Mutex()

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    private val _removed = MutableSharedFlow<Pair<String, Long>>(extraBufferCapacity = 64)
    override val removed: SharedFlow<Pair<String, Long>> = _removed.asSharedFlow()

    private fun onSomethingChanged(packageName: String?) {
        invalidate()
        // Drop the changed app's icons so an update doesn't keep showing the old one. When it
        // is an icon pack, any app may be wearing one of its icons.
        val wasPack = packageName != null && appIcons.forgetPack(packageName)
        if (packageName != null && !wasPack) iconCache.invalidatePackage(packageName) else iconCache.invalidateAll()
        _changes.tryEmit(Unit)
    }

    /** v20: refreshes the list if its icons show another date or other system colours than they should by now. */
    private fun onDateOrColorsMayHaveChanged() {
        val shown = current()
        if (shown == null || appIcons.stateFor(shown.style) != shown.icons) _changes.tryEmit(Unit)
    }

    private val dateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                c: Context?,
                intent: Intent?,
            ) = onDateOrColorsMayHaveChanged()
        }

    /** Dark mode, and the colours the system takes from a new wallpaper, both arrive as a configuration change. */
    private val configurationCallback =
        object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) = onDateOrColorsMayHaveChanged()

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        }

    private val launcherAppsCallback =
        object : LauncherApps.Callback() {
            override fun onPackageRemoved(
                packageName: String,
                user: UserHandle,
            ) {
                _removed.tryEmit(packageName to userManager.getSerialNumberForUser(user))
                onSomethingChanged(packageName)
            }

            override fun onPackageAdded(
                packageName: String,
                user: UserHandle,
            ) = onSomethingChanged(packageName)

            override fun onPackageChanged(
                packageName: String,
                user: UserHandle,
            ) = onSomethingChanged(packageName)

            override fun onPackagesAvailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = onSomethingChanged(null)

            override fun onPackagesUnavailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean,
            ) = onSomethingChanged(null)

            override fun onPackagesSuspended(
                packageNames: Array<out String>,
                user: UserHandle,
            ) = onSomethingChanged(null)

            override fun onPackagesUnsuspended(
                packageNames: Array<out String>,
                user: UserHandle,
            ) = onSomethingChanged(null)
        }

    /** Work profile paused/resumed, Private Space locked/unlocked. */
    private val profileReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                c: Context?,
                intent: Intent?,
            ) {
                Timber.d("Profile broadcast: %s", intent?.action)
                onSomethingChanged(null)
            }
        }

    init {
        try {
            launcherApps.registerCallback(launcherAppsCallback)
        } catch (e: Exception) {
            Timber.w(e, "LauncherApps.registerCallback failed")
        }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
                addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
                addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
                addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    addAction(Intent.ACTION_PROFILE_AVAILABLE)
                    addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
                    addAction(Intent.ACTION_PROFILE_ADDED)
                    addAction(Intent.ACTION_PROFILE_REMOVED)
                }
            }
        try {
            ContextCompat.registerReceiver(
                context,
                profileReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } catch (e: Exception) {
            Timber.w(e, "Could not register profile broadcast receiver")
        }
        val dateFilter =
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        ContextCompat.registerReceiver(context, dateReceiver, dateFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        context.registerComponentCallbacks(configurationCallback)
    }

    override fun invalidate() {
        generation.incrementAndGet()
        cache.set(null)
    }

    override suspend fun getInstalledApps(style: AppStyle): List<AppInfo> {
        val icons = appIcons.stateFor(style)
        current()?.takeIf { it.icons == icons && it.style == style }?.let { return it.apps }
        return refreshMutex.withLock {
            // Check again inside the lock so concurrent callers don't both pay the walk.
            val readFrom = generation.get()
            val held = current()?.takeIf { it.icons == icons }
            if (held?.style == style) return@withLock held.apps
            val undressed = held?.undressed ?: computeFreshList(icons)
            val apps = withContext(Dispatchers.Default) { dressed(undressed, style) }
            cache.set(Snapshot(style, icons, undressed, apps, readFrom))
            apps
        }
    }

    override suspend fun preview(
        app: AppInfo,
        look: AppLook,
    ): AppInfo =
        withContext(Dispatchers.Default) {
            val held = cache.get()
            (held?.undressed?.firstOrNull { it.key == app.key } ?: app).wearing(look, held?.style?.iconShape ?: IconShape.ROUNDED_SQUARE)
        }

    /** v20: [apps] with the user's own names and icons: the one place they are applied. */
    private fun dressed(
        apps: List<AppInfo>,
        style: AppStyle,
    ): List<AppInfo> {
        val looks = style.looks
        if (looks.looks.isEmpty()) return apps
        val serials = getProfiles().mapTo(apps.mapTo(hashSetOf()) { it.userSerial }) { it.userSerial }
        // Private Space apps have no look. One from another phone may name this phone's serial of that space.
        val byApp = looks.byApp(apps.filter { it.profile != AppProfile.PRIVATE }, serials)
        return apps.map { app -> byApp[app.key]?.let { app.wearing(it, style.iconShape) } ?: app }
    }

    private fun AppInfo.wearing(
        look: AppLook,
        shape: IconShape,
    ): AppInfo {
        val chosen = appIcons.chosenIcon(look, userSerial, shape)
        return copy(
            label = look.name.ifEmpty { originalLabel },
            icon = chosen?.drawable ?: icon,
            iconVariant = chosen?.variant ?: iconVariant,
            look = look,
        )
    }

    override fun getProfiles(): List<ProfileState> =
        try {
            launcherApps.profiles
                .filter { it != Process.myUserHandle() }
                .map { user ->
                    ProfileState(
                        profile = profileOf(user),
                        userSerial = userManager.getSerialNumberForUser(user),
                        isQuietModeEnabled = userManager.isQuietModeEnabled(user),
                    )
                }
        } catch (e: Exception) {
            Timber.w(e, "getProfiles failed")
            emptyList()
        }

    /**
     * Pauses/resumes the work profile or locks/unlocks Private Space. The OS
     * shows its own credential prompt when unlocking requires it. Only the
     * default launcher (or a holder of MODIFY_QUIET_MODE) may call this, and
     * only on API 28+. Returns false if the request was refused.
     */
    override fun setQuietMode(
        userSerial: Long,
        enabled: Boolean,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val user = userManager.getUserForSerialNumber(userSerial) ?: return false
        return try {
            userManager.requestQuietModeEnabled(enabled, user)
        } catch (e: SecurityException) {
            Timber.w(e, "requestQuietModeEnabled refused — not the default launcher?")
            false
        }
    }

    private suspend fun computeFreshList(icons: IconState): List<AppInfo> =
        withContext(Dispatchers.Default) {
            val profiles =
                try {
                    launcherApps.profiles
                } catch (_: Exception) {
                    listOf(Process.myUserHandle())
                }
            val entries =
                profiles.flatMap { user ->
                    if (user != Process.myUserHandle() && userManager.isQuietModeEnabled(user)) return@flatMap emptyList()
                    val profile = profileOf(user)
                    val serial = userManager.getSerialNumberForUser(user)
                    val activities =
                        try {
                            launcherApps.getActivityList(null, user)
                        } catch (e: Exception) {
                            Timber.w(e, "getActivityList failed for %s", profile)
                            emptyList()
                        }
                    activities.mapNotNull { lai ->
                        val component = lai.componentName
                        if (component.packageName == context.packageName && profile == AppProfile.PERSONAL) return@mapNotNull null
                        { toAppInfo(lai, component, profile, serial, icons) }
                    }
                }
            // v20: a name and an icon are read from each app's own files, so a few at a time. The order stays.
            entries
                .chunked((entries.size / READERS).coerceAtLeast(1))
                .map { part -> async { part.map { read -> read() } } }
                .awaitAll()
                .flatten()
        }

    private fun toAppInfo(
        lai: LauncherActivityInfo,
        component: ComponentName,
        profile: AppProfile,
        serial: Long,
        icons: IconState,
    ): AppInfo {
        val appInfo: ApplicationInfo? = lai.applicationInfo
        val pkg = component.packageName
        val icon = appIcons.iconOf(lai, profile, icons)
        return AppInfo(
            packageName = pkg,
            label = lai.label?.toString() ?: pkg,
            icon = icon.drawable,
            category = categoryProvider.categorize(pkg, appInfo),
            isSystemApp = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            installTime = lai.firstInstallTime,
            activityName = component.className,
            profile = profile,
            userSerial = serial,
            // An updated app is installed in another folder. Its icon could otherwise come from the disk as it
            // was before: after an update while the launcher wasn't running, or during a reading of the list.
            iconVariant = listOfNotNull(appInfo?.sourceDir?.hashCode()?.toString(16), icon.variant.ifEmpty { null }).joinToString(":"),
        )
    }

    private fun profileOf(user: UserHandle): AppProfile {
        if (user == Process.myUserHandle()) return AppProfile.PERSONAL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val type =
                try {
                    launcherApps.getLauncherUserInfo(user)?.userType
                } catch (_: Exception) {
                    null
                }
            return when (type) {
                UserManager.USER_TYPE_PROFILE_PRIVATE -> AppProfile.PRIVATE
                UserManager.USER_TYPE_PROFILE_CLONE -> AppProfile.CLONE
                else -> AppProfile.WORK
            }
        }
        // Before Android 15 the only other profile a launcher can see is a managed (work) profile.
        return AppProfile.WORK
    }

    private companion object {
        const val READERS = 4
    }
}
