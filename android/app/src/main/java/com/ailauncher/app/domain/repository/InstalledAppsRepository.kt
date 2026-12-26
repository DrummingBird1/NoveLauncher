package com.ailauncher.app.domain.repository

import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppStyle
import com.ailauncher.app.domain.models.ProfileState
import kotlinx.coroutines.flow.Flow

/**
 * v9: Domain-layer contract for the launchable-apps query. Real impl in
 * [com.ailauncher.app.data.InstalledAppsRepository], where the in-memory cache +
 * package broadcast receiver live. Tests can hand a fake list back without
 * touching PackageManager.
 */
interface InstalledAppsRepository {
    /**
     * Every launchable app across the user's available profiles, with the names and icons
     * [style] asks for. Cached; cheap on subsequent calls.
     */
    suspend fun getInstalledApps(style: AppStyle = AppStyle()): List<AppInfo>

    /** v20: how [app] would look with [look], for trying one out before saving it. */
    suspend fun preview(
        app: AppInfo,
        look: AppLook,
    ): AppInfo

    /** Non-personal profiles (work, Private Space, clone) and whether each is paused/locked. */
    fun getProfiles(): List<ProfileState>

    /** Pause/resume a profile (work) or lock/unlock it (Private Space). False if refused. */
    fun setQuietMode(
        userSerial: Long,
        enabled: Boolean,
    ): Boolean

    /** Emits whenever the app list or a profile's availability changed. */
    val changes: Flow<Unit>

    /** v11: an app was uninstalled: its package name and the profile's serial. */
    val removed: Flow<Pair<String, Long>>

    /** Force the next [getInstalledApps] to re-query. */
    fun invalidate()
}
