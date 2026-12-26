package com.ailauncher.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.editActive
import com.ailauncher.app.domain.home.sanitized
import com.ailauncher.app.domain.home.withPagesOf
import com.ailauncher.app.domain.models.AdaptiveDisplaySettings
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.OnboardingState
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.RepairSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.models.WidgetSlot
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.security.CredentialHash
import com.ailauncher.app.security.SecureCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

private val Context.defaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_settings")

/**
 * v9: now implements [com.ailauncher.app.domain.repository.SettingsRepository] so
 * unit tests can swap in a fake. Class name and package kept stable — existing
 * call sites that import `com.ailauncher.app.data.SettingsRepository` are
 * unaffected. New code that wants the domain abstraction should import the
 * interface from `com.ailauncher.app.domain.repository` instead.
 *
 * v9: [dataStore] is injectable (defaults to the per-process "launcher_settings"
 * store) purely so Robolectric tests can pass a unique temp-file DataStore and
 * exercise the import/export/atomicity logic in isolation. Production always uses
 * the default.
 */
class SettingsRepository(
    private val context: Context,
    private val dataStore: DataStore<Preferences> = context.defaultDataStore,
) : com.ailauncher.app.domain.repository.SettingsRepository {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }

    // v8: SecuritySettings (PBKDF2 hashes + locked-package list) is encrypted before
    // landing in DataStore so it's useless if exfiltrated via Android auto-backup.
    // Legacy plain JSON values are still readable and get migrated on next save.
    private val secureCrypto by lazy { SecureCrypto() }

    // v9: password-derived (not AndroidKeyStore-bound) so an exported backup can be
    // decrypted on a different device. See PortableBackupCrypto kdoc.
    private val portableBackupCrypto by lazy {
        com.ailauncher.app.security
            .PortableBackupCrypto()
    }

    companion object {
        private val K_APPEARANCE = stringPreferencesKey("appearance")
        private val K_PAGES = stringPreferencesKey("pages")
        private val K_SECURITY = stringPreferencesKey("security")
        private val K_BACKUP = stringPreferencesKey("backup")
        private val K_WIDGETS = stringPreferencesKey("widgets")
        private val K_NEWS = stringPreferencesKey("news")
        private val K_HIDDEN = stringPreferencesKey("hidden_apps")
        private val K_SMART = stringPreferencesKey("smart_control")
        private val K_ADAPTIVE = stringPreferencesKey("adaptive_display")
        private val K_REPAIR = stringPreferencesKey("repair")
        private val K_ONBOARDING = stringPreferencesKey("onboarding")

        // v11: the home grid. PREVIOUS is the last readable value before the latest write;
        // UNREADABLE keeps a value this version couldn't decode, so nothing is thrown away.
        private val K_HOME = stringPreferencesKey("home_layout")
        private val K_HOME_PREVIOUS = stringPreferencesKey("home_layout_previous")
        private val K_HOME_UNREADABLE = stringPreferencesKey("home_layout_unreadable")
        private val HOME_KEYS = listOf(K_HOME, K_HOME_PREVIOUS, SavedLayoutsStore.KEY)
        private val WIDGET_ID = Regex("\"widgetId\"\\s*:\\s*(\\d+)")

        /** In every backup any version has written. */
        private val EVERY_BACKUP_HAS = listOf("appearance", "pages")
    }

    private inline fun <reified T> flow(
        key: Preferences.Key<String>,
        default: T,
    ): Flow<T> where T : Any =
        dataStore.data.map { prefs ->
            prefs[key]?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: default
        }

    private suspend inline fun <reified T> save(
        key: Preferences.Key<String>,
        value: T,
    ) where T : Any {
        dataStore.edit { it[key] = json.encodeToString(kotlinx.serialization.serializer<T>(), value) }
    }

    override val appearanceFlow: Flow<AppearanceSettings> = flow(K_APPEARANCE, AppearanceSettings())
    override val pagesFlow: Flow<PagesSettings> = flow(K_PAGES, PagesSettings())
    override val storedPagesFlow: Flow<PagesSettings?> =
        dataStore.data.map { prefs ->
            prefs[K_PAGES]?.let { runCatching { json.decodeFromString<PagesSettings>(it) }.getOrNull() }
        }

    /**
     * v8: tries decrypt → plain-JSON fallback for legacy values. Both paths feed the
     * same SecuritySettings type so the rest of the app doesn't need to know.
     *
     * v9: per-emission memoisation. Without it, every active collector pays the
     * AES-GCM decrypt + JSON parse on every DataStore emission — and there are
     * ~6 collectors active during normal launcher use (HomeScreen, AppsScreen,
     * PersonalZoneScreen, SettingsActivity, AppLockManager.isAppLocked, plus the
     * cached StateFlow in the ViewModel). The DataStore Flow itself replays the
     * raw String on each downstream emission, so we cache (rawCiphertext → decoded
     * SecuritySettings) and skip the work when the ciphertext hasn't changed.
     */
    @Volatile private var securityCache: Pair<String, SecuritySettings>? = null
    override val securityFlow: Flow<SecuritySettings> =
        dataStore.data.map { prefs ->
            val raw = prefs[K_SECURITY] ?: return@map SecuritySettings()
            decodeSecurity(raw)
        }

    private fun decodeSecurity(raw: String): SecuritySettings {
        securityCache?.takeIf { it.first == raw }?.second?.let { return it }
        val plain = secureCrypto.decryptOrNull(raw) ?: raw // legacy
        val decoded = runCatching { json.decodeFromString<SecuritySettings>(plain) }.getOrNull() ?: SecuritySettings()
        securityCache = raw to decoded
        return decoded
    }

    // v9: BackupSettings is encrypted at rest, same as SecuritySettings — it carries
    // the NAS password (nasPassword), which must not sit in plaintext in DataStore
    // (and therefore in the auto-backup feed to Drive). Legacy plain-JSON values are
    // still readable and get re-encrypted on the next saveBackup. Decrypt is memoised
    // per ciphertext to avoid re-running AES-GCM on every collector emission.
    @Volatile private var backupCache: Pair<String, BackupSettings>? = null
    override val backupFlow: Flow<BackupSettings> =
        dataStore.data.map { prefs ->
            val raw = prefs[K_BACKUP] ?: return@map BackupSettings()
            decodeBackup(raw)
        }

    private fun decodeBackup(raw: String): BackupSettings {
        backupCache?.takeIf { it.first == raw }?.second?.let { return it }
        val plain = secureCrypto.decryptOrNull(raw) ?: raw // legacy plain JSON
        val decoded = runCatching { json.decodeFromString<BackupSettings>(plain) }.getOrNull() ?: BackupSettings()
        backupCache = raw to decoded
        return decoded
    }

    override val widgetsFlow: Flow<List<WidgetSlot>> = flow(K_WIDGETS, emptyList<WidgetSlot>())
    override val newsFlow: Flow<NewsSettings> = flow(K_NEWS, NewsSettings())
    override val hiddenAppsFlow: Flow<HiddenAppsSettings> = flow(K_HIDDEN, HiddenAppsSettings())
    override val smartControlFlow: Flow<SmartControlSettings> = flow(K_SMART, SmartControlSettings())
    override val adaptiveDisplayFlow: Flow<AdaptiveDisplaySettings> = flow(K_ADAPTIVE, AdaptiveDisplaySettings())
    override val repairFlow: Flow<RepairSettings> = flow(K_REPAIR, RepairSettings())
    override val onboardingFlow: Flow<OnboardingState> = flow(K_ONBOARDING, OnboardingState())

    private val savedLayouts = SavedLayoutsStore(json)

    override val homeLayoutsFlow: Flow<HomeLayouts?> =
        dataStore.data
            .distinctUntilChanged { a, b -> HOME_KEYS.all { a[it] == b[it] } }
            .map(::homeLayouts)

    override val homeLayoutFlow: Flow<HomeLayout?> = homeLayoutsFlow.map { it?.active }.distinctUntilChanged()

    /**
     * v11: null until a layout has ever been saved (the launcher then builds one from the
     * old settings). A stored value that can't be decoded falls back to the previous one,
     * then to an empty grid — never back to null, which would rebuild over it.
     */
    private fun homeLayouts(prefs: Preferences): HomeLayouts? {
        val stored = prefs[K_HOME] ?: return null
        return savedLayouts.layouts(prefs, main = decodeHome(stored) ?: decodeHome(prefs[K_HOME_PREVIOUS]) ?: HomeLayout())
    }

    private fun decodeHome(raw: String?): HomeLayout? =
        raw?.let { runCatching { json.decodeFromString(HomeLayout.serializer(), it).sanitized() }.getOrNull() }

    private fun MutablePreferences.putHome(layout: HomeLayout) {
        this[K_HOME]?.let { old ->
            this[if (decodeHome(old) != null) K_HOME_PREVIOUS else K_HOME_UNREADABLE] = old
        }
        this[K_HOME] = json.encodeToString(HomeLayout.serializer(), layout)
    }

    override suspend fun saveHomeLayout(layout: HomeLayout) {
        dataStore.edit { it.putHome(layout) }
    }

    override suspend fun editHomeLayout(change: (HomeLayout) -> HomeLayout?) = editHomeLayouts { it.editActive(change) }

    override suspend fun editHomeLayouts(change: (HomeLayouts) -> HomeLayouts?) {
        dataStore.edit { prefs ->
            // The same fallbacks as homeLayoutsFlow, so an edit starts from what is shown.
            val current = homeLayouts(prefs) ?: return@edit
            val next = change(current) ?: return@edit
            if (next.main != current.main) prefs.putHome(next.main)
            if (next.saved != current.saved || next.activeId != current.activeId) savedLayouts.save(prefs, next)
            if (next.activeId != current.activeId) prefs.bringBackPages()
        }
    }

    override suspend fun storedWidgetIds(): Set<Int>? {
        val prefs = dataStore.data.first()
        val home = prefs[K_HOME] ?: return null
        // The previous main layout counts only while it stands in for one that can't be read.
        val previous = if (decodeHome(home) == null) prefs[K_HOME_PREVIOUS] else null
        val stored = listOf(home, previous, prefs[K_HOME_UNREADABLE], prefs[SavedLayoutsStore.KEY], prefs[SavedLayoutsStore.UNREADABLE])
        // Read from the text, so that a layout from a newer version keeps its widgets too.
        return stored.filterNotNull().flatMap { text -> WIDGET_ID.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() } }.toSet()
    }

    /** The active layout may have things on a page that was deleted while another one was open. */
    private fun MutablePreferences.bringBackPages() {
        val active = homeLayouts(this)?.active ?: return
        val raw = this[K_PAGES]
        val pages = if (raw == null) PagesSettings() else runCatching { json.decodeFromString<PagesSettings>(raw) }.getOrNull() ?: return
        val next = pages.withPagesOf(active)
        if (next != pages) this[K_PAGES] = json.encodeToString(PagesSettings.serializer(), next)
    }

    override suspend fun saveAppearance(s: AppearanceSettings) = save(K_APPEARANCE, s)

    override suspend fun savePages(s: PagesSettings) = save(K_PAGES, s)

    override suspend fun saveSecurity(s: SecuritySettings) {
        val stored = encrypted(json.encodeToString(SecuritySettings.serializer(), s))
        dataStore.edit { it[K_SECURITY] = stored }
    }

    override suspend fun saveBackup(s: BackupSettings) = editBackup { s }

    override suspend fun editBackup(change: (BackupSettings) -> BackupSettings) {
        dataStore.edit { prefs ->
            val current = prefs[K_BACKUP]?.let(::decodeBackup)
            val next = change(current ?: BackupSettings())
            if (next != current) prefs[K_BACKUP] = encrypted(json.encodeToString(BackupSettings.serializer(), next))
        }
    }

    private fun encrypted(plain: String): String =
        try {
            secureCrypto.encrypt(plain)
        } catch (_: Exception) {
            plain
        }

    override suspend fun saveWidgets(w: List<WidgetSlot>) = save(K_WIDGETS, w)

    override suspend fun saveNews(s: NewsSettings) = save(K_NEWS, s)

    override suspend fun saveHiddenApps(s: HiddenAppsSettings) = save(K_HIDDEN, s)

    override suspend fun saveSmartControl(s: SmartControlSettings) = save(K_SMART, s)

    override suspend fun saveAdaptiveDisplay(s: AdaptiveDisplaySettings) = save(K_ADAPTIVE, s)

    override suspend fun saveRepair(s: RepairSettings) = save(K_REPAIR, s)

    override suspend fun saveOnboarding(s: OnboardingState) = save(K_ONBOARDING, s)

    /**
     * v9: read the full DataStore Preferences object once, then decode every group
     * from that single snapshot. The previous implementation chained 11
     * `flow.first()` calls — each one could in theory race with a concurrent
     * `save*()` and pick up a half-modified state (e.g. new appearance + old
     * security). With one read, everything in the exported JSON describes
     * exactly the same on-disk moment.
     */
    override suspend fun exportAllSettings(): String {
        val all = buildExportSnapshot()
        val locked = LockScope.entries.filter { all.security.methodOf(it) != LockMethod.NONE }
        val readable =
            all.copy(
                security = LockScope.entries.fold(all.security) { s, scope -> s.withoutLock(scope) },
                locksLeftOut = locked.mapTo(linkedSetOf()) { it.name },
            )
        return json.encodeToString(LauncherSettings.serializer(), readable)
    }

    override suspend fun exportAllSettingsEncrypted(password: String): String {
        val plain = json.encodeToString(LauncherSettings.serializer(), buildExportSnapshot())
        return portableBackupCrypto.encrypt(plain, password)
    }

    private suspend fun buildExportSnapshot(): LauncherSettings {
        val prefs = dataStore.data.first()

        fun <T> decode(
            key: Preferences.Key<String>,
            default: T,
            serializer: kotlinx.serialization.KSerializer<T>,
        ): T {
            val raw = prefs[key] ?: return default
            return runCatching { json.decodeFromString(serializer, raw) }.getOrNull() ?: default
        }
        // SecuritySettings + BackupSettings both use the encrypted-or-legacy decode path.
        val security = prefs[K_SECURITY]?.let(::decodeSecurity) ?: SecuritySettings()
        // A portable backup file (local .json or Drive) must never carry the NAS
        // password. Address/path/username are not secrets and stay so a restore
        // only needs the password re-entered.
        val backup = (prefs[K_BACKUP]?.let(::decodeBackup) ?: BackupSettings()).copy(nasPassword = "")
        val full =
            LauncherSettings(
                appearance = decode(K_APPEARANCE, AppearanceSettings(), AppearanceSettings.serializer()),
                pages = decode(K_PAGES, PagesSettings(), PagesSettings.serializer()),
                security = security,
                backup = backup,
                widgets = decode(K_WIDGETS, emptyList(), kotlinx.serialization.builtins.ListSerializer(WidgetSlot.serializer())),
                news = decode(K_NEWS, NewsSettings(), NewsSettings.serializer()),
                hiddenApps = decode(K_HIDDEN, HiddenAppsSettings(), HiddenAppsSettings.serializer()),
                smartControl = decode(K_SMART, SmartControlSettings(), SmartControlSettings.serializer()),
                adaptiveDisplay = decode(K_ADAPTIVE, AdaptiveDisplaySettings(), AdaptiveDisplaySettings.serializer()),
                repair = decode(K_REPAIR, RepairSettings(), RepairSettings.serializer()),
                onboarding = decode(K_ONBOARDING, OnboardingState(), OnboardingState.serializer()),
                homeLayout = decodeHome(prefs[K_HOME]) ?: decodeHome(prefs[K_HOME_PREVIOUS]),
                savedLayouts = savedLayouts.stored(prefs),
            )
        return full
    }

    /**
     * v8 FIX: Decode first, then write everything in a single `edit { }` block so an
     * import either fully succeeds or leaves the previous settings untouched. Previously
     * 11 sequential save() calls left users in a half-imported state on any mid-flight
     * failure.
     */
    override suspend fun importAllSettings(jsonStr: String): ImportResult {
        val s =
            try {
                val content = json.parseToJsonElement(jsonStr).jsonObject
                // Every field has a default, so any JSON object would decode, into a full reset.
                if (EVERY_BACKUP_HAS.any { it !in content }) return ImportResult.INVALID
                json.decodeFromJsonElement(LauncherSettings.serializer(), content)
            } catch (_: Exception) {
                return ImportResult.INVALID
            }
        return try {
            var setLocksAgain = false
            dataStore.edit { prefs ->
                fun <T> putJson(
                    key: Preferences.Key<String>,
                    value: T,
                    serializer: kotlinx.serialization.KSerializer<T>,
                ) {
                    prefs[key] = json.encodeToString(serializer, value)
                }
                val home = s.homeLayout?.sanitized()
                val here = homeLayouts(prefs)
                // A backup from before 11 has no home grid. A grid the user arranged stays, with its
                // pages; one holding only the built-in blocks is rebuilt from the restored dock and widgets.
                val keepsGrid = home == null && here != null && !here.main.isUntouched()
                val pages = if (keepsGrid) s.pages.withPagesUsedBy(here.all, storedPages(prefs)) else s.pages
                val onPhone = prefs[K_SECURITY]?.let(::decodeSecurity) ?: SecuritySettings()
                val security = restoredSecurity(s, onPhone)
                setLocksAgain = security.second

                putJson(K_APPEARANCE, s.appearance, AppearanceSettings.serializer())
                putJson(K_PAGES, pages, PagesSettings.serializer())
                // SecuritySettings + BackupSettings must go through the encrypted path.
                prefs[K_SECURITY] = encrypted(json.encodeToString(SecuritySettings.serializer(), security.first))
                val backup = restoredBackup(s.backup, prefs[K_BACKUP]?.let(::decodeBackup) ?: BackupSettings())
                prefs[K_BACKUP] = encrypted(json.encodeToString(BackupSettings.serializer(), backup))
                putJson(K_WIDGETS, s.widgets, kotlinx.serialization.builtins.ListSerializer(WidgetSlot.serializer()))
                putJson(K_NEWS, s.news, NewsSettings.serializer())
                val zoneLocked = onPhone.methodOf(LockScope.PERSONAL_ZONE) != LockMethod.NONE
                putJson(K_HIDDEN, if (zoneLocked) s.hiddenApps + storedHidden(prefs) else s.hiddenApps, HiddenAppsSettings.serializer())
                putJson(K_SMART, s.smartControl, SmartControlSettings.serializer())
                putJson(K_ADAPTIVE, s.adaptiveDisplay, AdaptiveDisplaySettings.serializer())
                putJson(K_REPAIR, s.repair, RepairSettings.serializer())
                putJson(K_ONBOARDING, s.onboarding, OnboardingState.serializer())
                if (home != null) {
                    prefs.putHome(home)
                } else if (!keepsGrid) {
                    prefs.remove(K_HOME)
                    prefs.remove(K_HOME_PREVIOUS)
                }
                // v20: a backup from before saved layouts leaves the ones on this phone, and opens the main one it brought.
                val saved = s.savedLayouts ?: savedLayouts.stored(prefs)?.takeUnless { keepsGrid }?.copy(activeId = HomeLayouts.MAIN)
                if (saved != null) savedLayouts.replace(prefs, saved)
                prefs.bringBackPages()
            }
            if (setLocksAgain) ImportResult.OK_SET_LOCKS_AGAIN else ImportResult.OK
        } catch (_: Exception) {
            ImportResult.INVALID
        }
    }

    private fun HomeLayout.isUntouched(): Boolean = zones.all { zone -> items(zone).all { it.content is HomeContent.Block } }

    private fun storedPages(prefs: Preferences): PagesSettings =
        prefs[K_PAGES]?.let { runCatching { json.decodeFromString<PagesSettings>(it) }.getOrNull() } ?: PagesSettings()

    private fun storedHidden(prefs: Preferences): HiddenAppsSettings =
        prefs[K_HIDDEN]?.let { runCatching { json.decodeFromString<HiddenAppsSettings>(it) }.getOrNull() } ?: HiddenAppsSettings()

    private operator fun HiddenAppsSettings.plus(other: HiddenAppsSettings) =
        copy(
            hiddenPackages = hiddenPackages + other.hiddenPackages,
            privateFolderPackages = privateFolderPackages + other.privateFolderPackages,
        )

    /** These pages, and those of [current] that hold something in one of [grids]: a page that is gone takes its items along. */
    private fun PagesSettings.withPagesUsedBy(
        grids: List<HomeLayout>,
        current: PagesSettings,
    ): PagesSettings {
        val here = (enabledPages + customPages).mapTo(hashSetOf()) { it.id }
        val used = grids.flatMap { it.pages.filterValues { items -> items.isNotEmpty() }.keys } - here

        fun List<LauncherPage>.used() = filter { !it.isBuiltIn && it.id in used }
        return copy(enabledPages = enabledPages + current.enabledPages.used(), customPages = customPages + current.customPages.used())
    }

    /**
     * v20: the security settings after restoring [backup], and whether one of its locks was lost.
     * A lock set on this phone stays as it is, or a restore would be the way around it. The others
     * come from the backup, if it holds a code that can be checked here: a code from 10.x can't be
     * (its salt stayed on the old phone), and biometrics may not exist on this one.
     */
    private fun restoredSecurity(
        backup: LauncherSettings,
        onPhone: SecuritySettings,
    ): Pair<SecuritySettings, Boolean> {
        val theirs = backup.security
        val appsLocked = onPhone.methodOf(LockScope.APPS) != LockMethod.NONE
        var result =
            onPhone.copy(
                isLayoutLocked = theirs.isLayoutLocked,
                lockedAppPackages = if (appsLocked) theirs.lockedAppPackages + onPhone.lockedAppPackages else theirs.lockedAppPackages,
            )
        var lost = false
        LockScope.entries.filter { onPhone.methodOf(it) == LockMethod.NONE }.forEach { scope ->
            val usable = CredentialHash.isCurrent(theirs.codeOf(scope))
            result = if (usable) result.withLockOf(scope, theirs) else result.withoutLock(scope)
            if (!usable && (scope.name in backup.locksLeftOut || theirs.methodOf(scope) != LockMethod.NONE)) lost = true
        }
        return result to lost
    }

    /**
     * No backup holds the NAS password. The one on this phone stays only for the same server and
     * user, so that a file can't name another server and be sent it.
     */
    private fun restoredBackup(
        theirs: BackupSettings,
        onPhone: BackupSettings,
    ): BackupSettings {
        val sameServer = theirs.nasAddress == onPhone.nasAddress && theirs.nasUsername == onPhone.nasUsername
        return theirs.copy(
            nasPassword = if (sameServer) onPhone.nasPassword else "",
            lastBackupTimestamp = onPhone.lastBackupTimestamp,
            lastBackupSuccess = onPhone.lastBackupSuccess,
        )
    }

    override suspend fun importAllSettingsEncrypted(
        content: String,
        password: String,
    ): ImportResult {
        val plain =
            if (com.ailauncher.app.security.PortableBackupCrypto
                    .isEncrypted(content)
            ) {
                portableBackupCrypto.decryptOrNull(content, password) ?: return ImportResult.WRONG_PASSWORD
            } else {
                content
            }
        return importAllSettings(plain)
    }

    /** Reset everything to defaults */
    override suspend fun resetAll() {
        dataStore.edit { it.clear() }
    }

    /** Increment crash counter for repair system */
    override suspend fun recordCrash() {
        val current = repairFlow.first()
        saveRepair(current.copy(crashCount = current.crashCount + 1))
    }

    override suspend fun repairApp() {
        saveRepair(RepairSettings(lastRepairTimestamp = System.currentTimeMillis(), crashCount = 0))
    }
}
