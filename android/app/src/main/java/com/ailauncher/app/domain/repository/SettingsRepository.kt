package com.ailauncher.app.domain.repository

import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.models.AdaptiveDisplaySettings
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.OnboardingState
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.RepairSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.models.WidgetSlot
import com.ailauncher.app.domain.notes.QuickItems
import kotlinx.coroutines.flow.Flow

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

    /** v11: the page settings as saved; null when absent or unreadable, never a default. */
    val storedPagesFlow: Flow<PagesSettings?>
    val securityFlow: Flow<SecuritySettings>
    val backupFlow: Flow<BackupSettings>
    val widgetsFlow: Flow<List<WidgetSlot>>
    val newsFlow: Flow<NewsSettings>
    val hiddenAppsFlow: Flow<HiddenAppsSettings>
    val smartControlFlow: Flow<SmartControlSettings>
    val adaptiveDisplayFlow: Flow<AdaptiveDisplaySettings>
    val repairFlow: Flow<RepairSettings>
    val onboardingFlow: Flow<OnboardingState>

    /** v11: the home grid; null until one has been saved. */
    val homeLayoutFlow: Flow<HomeLayout?>

    /** v20: the names and icons the user gave apps. */
    val appLooksFlow: Flow<AppLooks>

    suspend fun saveHomeLayout(layout: HomeLayout)

    /** v11: reads and writes the grid in one step. Null from [change], or no grid yet, writes nothing. */
    suspend fun editHomeLayout(change: (HomeLayout) -> HomeLayout?)

    /** v20: reads and writes in one step, then deletes the pictures no app uses any more. */
    suspend fun editAppLooks(change: (AppLooks) -> AppLooks)

    suspend fun saveAppearance(s: AppearanceSettings)

    suspend fun savePages(s: PagesSettings)

    suspend fun saveSecurity(s: SecuritySettings)

    /** For locks saved by a version before 20: notes which ones are on, for the day they can't be read. */
    suspend fun noteLockedScopes()

    suspend fun saveBackup(s: BackupSettings)

    /** v20: reads and writes in one step, so a backup that ends while the user types loses nothing. */
    suspend fun editBackup(change: (BackupSettings) -> BackupSettings)

    suspend fun saveWidgets(w: List<WidgetSlot>)

    suspend fun saveNews(s: NewsSettings)

    suspend fun saveHiddenApps(s: HiddenAppsSettings)

    suspend fun saveSmartControl(s: SmartControlSettings)

    suspend fun saveAdaptiveDisplay(s: AdaptiveDisplaySettings)

    suspend fun saveRepair(s: RepairSettings)

    suspend fun saveOnboarding(s: OnboardingState)

    /** Readable by anyone who gets the file, so it holds no lock codes. [quickItems] go in as they are. */
    suspend fun exportAllSettings(quickItems: QuickItems = QuickItems()): String

    /**
     * Never opens, removes or replaces a lock that is set on this phone. The notes and tasks are
     * handed to [restoreQuickItems]; if that fails, nothing is restored.
     */
    suspend fun importAllSettings(
        jsonStr: String,
        restoreQuickItems: suspend (QuickItems) -> Unit = {},
    ): ImportResult

    /** The same with the lock codes, wrapped in password-derived AES-256-GCM (see PortableBackupCrypto). */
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
        restoreQuickItems: suspend (QuickItems) -> Unit = {},
    ): ImportResult

    suspend fun resetAll()

    suspend fun recordCrash()

    suspend fun repairApp()
}
