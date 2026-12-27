package com.ailauncher.app.domain.repository

import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.models.AdaptiveDisplaySettings
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.OnboardingState
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.RepairSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.models.WidgetSlot
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.domain.notes.QuickItems
import kotlinx.coroutines.flow.Flow

/** The keystore gives no answer just now, so the stored locks can't be read. They may be fine a moment later. */
class LocksUnreadableException : Exception()

/**
 * v9: Domain-layer contract for the launcher's settings store. The single
 * implementation lives in [com.ailauncher.app.data.SettingsRepository] (the
 * existing class was kept in place — only the abstraction was added).
 *
 * Why now: lets unit tests construct a fake that emits canned Flows without
 * spinning up DataStore, AndroidKeyStore, or coroutines plumbing. Existing
 * production wiring through Hilt is unchanged.
 *
 * Why not split the class itself: every call site already named the type as a
 * `class SettingsRepository`. Renaming would touch ~50 call sites and the only
 * win is naming purity — not worth the diff. The interface and the implementation
 * share a fully-qualified name (`...repository.SettingsRepository` vs.
 * `...data.SettingsRepository`); imports disambiguate.
 */

interface SettingsRepository {
    val appearanceFlow: Flow<AppearanceSettings>
    val pagesFlow: Flow<PagesSettings>

    /** v20: the page settings as saved; null when absent or unreadable, never a default. */
    val storedPagesFlow: Flow<PagesSettings?>
    val securityFlow: Flow<SecuritySettings>
    val backupFlow: Flow<BackupSettings>
    val widgetsFlow: Flow<List<WidgetSlot>>
    val newsFlow: Flow<NewsSettings>
    val hiddenAppsFlow: Flow<HiddenAppsSettings>
    val smartControlFlow: Flow<SmartControlSettings>

    /** v20: the home screen by time of day. */
    val momentsFlow: Flow<MomentSettings>
    val adaptiveDisplayFlow: Flow<AdaptiveDisplaySettings>
    val repairFlow: Flow<RepairSettings>
    val onboardingFlow: Flow<OnboardingState>

    /** v20: the main home grid and the saved ones; null until one has been saved. */
    val homeLayoutsFlow: Flow<HomeLayouts?>

    /** v20: the home grid; null until one has been saved. v20: the active one. */
    val homeLayoutFlow: Flow<HomeLayout?>

    /** v20: the names and icons the user gave apps. */
    val appLooksFlow: Flow<AppLooks>

    /** Replaces the main layout. */
    suspend fun saveHomeLayout(layout: HomeLayout)

    /** v20: reads and writes the active grid in one step. Null from [change], or no grid yet, writes nothing. */
    suspend fun editHomeLayout(change: (HomeLayout) -> HomeLayout?)

    /** v20: the same for all layouts. Opening one brings back the pages it has things on. */
    suspend fun editHomeLayouts(change: (HomeLayouts) -> HomeLayouts?)

    /** v20: every widget id a stored layout has, also one that can't be read; null before the first layout. */
    suspend fun storedWidgetIds(): Set<Int>?

    /** v20: reads and writes the moments in one step. */
    suspend fun editMoments(change: (MomentSettings) -> MomentSettings)

    /** v20: whether a stored layout can't be read, so that what it has on it isn't known. */
    suspend fun hasUnreadableLayouts(): Boolean

    /** v20: the order and the folders of the Apps page. */
    val drawerFlow: Flow<DrawerSettings>

    suspend fun editDrawer(change: (DrawerSettings) -> DrawerSettings)

    /** v20: reads and writes in one step, then deletes the pictures no app uses, except those of the last hour. */
    suspend fun editAppLooks(change: (AppLooks) -> AppLooks)

    suspend fun saveAppearance(s: AppearanceSettings)

    suspend fun savePages(s: PagesSettings)

    suspend fun saveSecurity(s: SecuritySettings)

    /**
     * v20: reads and writes the locks in one step. False, with nothing written, when they can't be
     * read just now. With [evenIfUnreadable], for a lock the user sets or removes, they are kept
     * aside instead, and those that aren't replaced wait for [recoverStored].
     */
    suspend fun editSecurity(
        evenIfUnreadable: Boolean = false,
        change: (SecuritySettings) -> SecuritySettings,
    ): Boolean

    /**
     * v20: once per process. Takes back locks and backup settings that were kept aside because they
     * couldn't be read, and notes which locks of an older version are on, for the day they can't be.
     */
    suspend fun recoverStored()

    suspend fun saveBackup(s: BackupSettings)

    /** v20: like [editSecurity]. In one step, so a backup that ends while the user types loses nothing. */
    suspend fun editBackup(
        evenIfUnreadable: Boolean = false,
        change: (BackupSettings) -> BackupSettings,
    ): Boolean

    /** v20: null when they can't be read, where [backupFlow] has the defaults. */
    suspend fun backupOrNull(): BackupSettings?

    suspend fun saveWidgets(w: List<WidgetSlot>)

    suspend fun saveNews(s: NewsSettings)

    suspend fun saveHiddenApps(s: HiddenAppsSettings)

    suspend fun saveSmartControl(s: SmartControlSettings)

    /** v20: reads and writes in one step. */
    suspend fun editSmartControl(change: (SmartControlSettings) -> SmartControlSettings)

    suspend fun saveAdaptiveDisplay(s: AdaptiveDisplaySettings)

    suspend fun saveRepair(s: RepairSettings)

    suspend fun saveOnboarding(s: OnboardingState)

    /** Whether a backup that anyone can read has to leave out what is in the Personal Zone. When that can't be told now, it does. */
    suspend fun isZoneLockedForBackup(): Boolean

    /** Readable by anyone who gets the file, so it holds no lock codes. [quickItems] go in as they are. */
    suspend fun exportAllSettings(quickItems: QuickItems = QuickItems()): String

    /**
     * Never opens, removes or replaces a lock that is set on this phone. What the backup
     * holds is handed to [restoreRest], for the notes and tasks; if that fails, nothing is restored.
     */
    suspend fun importAllSettings(
        jsonStr: String,
        restoreRest: suspend (LauncherSettings) -> Unit = {},
    ): ImportResult

    /**
     * The same with the lock codes, wrapped in password-derived AES-256-GCM (see PortableBackupCrypto).
     * Throws [LocksUnreadableException] while the codes can't be read.
     */
    suspend fun exportAllSettingsEncrypted(
        password: String,
        quickItems: QuickItems = QuickItems(),
    ): String

    /**
     * Accepts both a [PortableBackupCrypto]-encrypted export and a legacy plain-JSON
     * one — [password] is ignored for plain-JSON content.
     */
    suspend fun importAllSettingsEncrypted(
        content: String,
        password: String,
        restoreRest: suspend (LauncherSettings) -> Unit = {},
    ): ImportResult

    suspend fun resetAll()

    suspend fun recordCrash()

    suspend fun repairApp()
}
