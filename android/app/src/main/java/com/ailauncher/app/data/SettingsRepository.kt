package com.ailauncher.app.data

import android.app.KeyguardManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ailauncher.app.data.backup.BackupManager
import com.ailauncher.app.data.icons.IconPictures
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.sanitized
import com.ailauncher.app.domain.models.AdaptiveDisplaySettings
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupDestination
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
import com.ailauncher.app.domain.notes.QuickItems
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.security.CredentialHash
import com.ailauncher.app.security.KeystoreUnavailableException
import com.ailauncher.app.security.SecureCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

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
    private val dataStore: DataStore<Preferences> = context.settingsDataStore,
    // v8: SecuritySettings (PBKDF2 hashes + locked-package list) is encrypted before
    // landing in DataStore so it's useless if exfiltrated via Android auto-backup.
    // Legacy plain JSON values are still readable and get migrated on next save.
    private val secureCrypto: SecureCrypto = SecureCrypto(),
) : com.ailauncher.app.domain.repository.SettingsRepository {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }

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

        // v20: names of the LockScopes that are locked, in the clear, for the day K_SECURITY can't be read.
        private val K_LOCKED_SCOPES = stringSetPreferencesKey("locked_scopes")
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
        private val K_LOOKS = stringPreferencesKey("app_looks")

        private val USER_INFO = Regex("^([a-zA-Z]+://)?.*@")

        private fun withoutUserInfo(address: String) = address.replace(USER_INFO, "$1")

        private val KEYSTORE_RETRY_MS = listOf(50L, 200L)

        /** In every backup any version has written. */
        private val EVERY_BACKUP_HAS = listOf("appearance", "pages")
    }

    private val iconPictures by lazy { IconPictures(context) }

    private inline fun <reified T> flow(
        key: Preferences.Key<String>,
        default: T,
    ): Flow<T> where T : Any =
        dataStore.data
            .map { it[key] }
            // The store emits all of it on every write, whichever group changed.
            .distinctUntilChanged()
            .map { raw -> raw?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: default }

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
    override val securityFlow: Flow<SecuritySettings> = dataStore.data.map(::securityIn)

    private suspend fun securityIn(prefs: Preferences): SecuritySettings =
        prefs[K_SECURITY]?.let { readSecurity(it) ?: locksWithoutCodes(prefs) } ?: SecuritySettings()

    /** Null when [raw] can't be read. That isn't cached: the keystore may answer the next time. */
    private suspend fun readSecurity(raw: String): SecuritySettings? {
        securityCache?.takeIf { it.first == raw }?.second?.let { return it }
        val plain =
            try {
                decrypted(raw)
            } catch (_: KeystoreUnavailableException) {
                null
            }
        return plain
            ?.let { runCatching { json.decodeFromString<SecuritySettings>(it) }.getOrNull() }
            ?.also { securityCache = raw to it }
    }

    /**
     * v20: what stays when the stored locks can't be read. They used to count as "no locks", so
     * a keystore fault opened everything. Now each one that was set is opened by the phone's own
     * lock, and the user can set a new code. On a phone without a lock nothing could open them,
     * so there they are gone.
     */
    private fun locksWithoutCodes(prefs: Preferences): SecuritySettings {
        val phoneHasLock = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
        val locked = if (phoneHasLock) prefs[K_LOCKED_SCOPES].orEmpty() else emptySet()
        return SecuritySettings(
            appLockMethod = if (LockScope.APPS.name in locked) LockMethod.FINGERPRINT else LockMethod.NONE,
            launcherLockEnabled = LockScope.LAUNCHER.name in locked,
            launcherLockMethod = if (LockScope.LAUNCHER.name in locked) LockMethod.FINGERPRINT else LockMethod.NONE,
            personalZonePin = if (LockScope.PERSONAL_ZONE.name in locked) CredentialHash.UNREADABLE else "",
        )
    }

    /** The JSON in a value that is stored encrypted; null if this phone can't ever read it. */
    private suspend fun decrypted(raw: String): String? {
        if (raw.startsWith("{")) return raw // from before 8, or saved while the keystore was down
        KEYSTORE_RETRY_MS.forEach { wait ->
            try {
                return secureCrypto.decrypt(raw)
            } catch (_: KeystoreUnavailableException) {
                delay(wait)
            }
        }
        return secureCrypto.decrypt(raw)
    }

    private fun MutablePreferences.putSecurity(s: SecuritySettings) {
        this[K_SECURITY] = encrypted(json.encodeToString(SecuritySettings.serializer(), s))
        this[K_LOCKED_SCOPES] = lockedScopes(s)
    }

    private fun lockedScopes(s: SecuritySettings) =
        LockScope.entries.filter { s.methodOf(it) != LockMethod.NONE }.mapTo(mutableSetOf()) { it.name }

    override suspend fun noteLockedScopes() {
        dataStore.edit { prefs ->
            if (K_LOCKED_SCOPES !in prefs) prefs[K_SECURITY]?.let { readSecurity(it) }?.let { prefs[K_LOCKED_SCOPES] = lockedScopes(it) }
        }
    }

    // v9: BackupSettings is encrypted at rest, same as SecuritySettings — it carries
    // the NAS password (nasPassword), which must not sit in plaintext in DataStore
    // (and therefore in the auto-backup feed to Drive). Legacy plain-JSON values are
    // still readable and get re-encrypted on the next saveBackup. Decrypt is memoised
    // per ciphertext to avoid re-running AES-GCM on every collector emission.
    @Volatile private var backupCache: Pair<String, BackupSettings>? = null
    override val backupFlow: Flow<BackupSettings> = dataStore.data.map(::backupIn)

    private suspend fun backupIn(prefs: Preferences): BackupSettings =
        try {
            storedBackup(prefs)
        } catch (_: KeystoreUnavailableException) {
            null
        } ?: BackupSettings()

    /** Null when nothing is stored. Throws when it can't be read just now, so that it isn't replaced by defaults. */
    private suspend fun storedBackup(prefs: Preferences): BackupSettings? {
        val raw = prefs[K_BACKUP] ?: return null
        backupCache?.takeIf { it.first == raw }?.second?.let { return it }
        val decoded = decrypted(raw)?.let { runCatching { json.decodeFromString<BackupSettings>(it) }.getOrNull() } ?: BackupSettings()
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

    /**
     * v11: null until a layout has ever been saved (the launcher then builds one from the
     * old settings). A stored value that can't be decoded falls back to the previous one,
     * then to an empty grid — never back to null, which would rebuild over it.
     */
    override val homeLayoutFlow: Flow<HomeLayout?> =
        dataStore.data
            .map { it[K_HOME] to it[K_HOME_PREVIOUS] }
            .distinctUntilChanged()
            .map { (current, previous) ->
                if (current == null) null else decodeHome(current) ?: decodeHome(previous) ?: HomeLayout()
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

    override suspend fun editHomeLayout(change: (HomeLayout) -> HomeLayout?) {
        dataStore.edit { prefs ->
            val stored = prefs[K_HOME] ?: return@edit
            // The same fallbacks as homeLayoutFlow, so an edit starts from what is shown.
            val current = decodeHome(stored) ?: decodeHome(prefs[K_HOME_PREVIOUS]) ?: HomeLayout()
            val next = change(current)
            if (next != null && next != current) prefs.putHome(next)
        }
    }

    override val appLooksFlow: Flow<AppLooks> = flow(K_LOOKS, AppLooks())

    override suspend fun editAppLooks(change: (AppLooks) -> AppLooks) {
        val saved =
            dataStore.edit { prefs ->
                val current = decodeLooks(prefs)
                val next = change(current)
                if (next != current) prefs[K_LOOKS] = json.encodeToString(AppLooks.serializer(), next)
            }
        withContext(Dispatchers.IO) { iconPictures.keepOnly(decodeLooks(saved).pictures) }
    }

    private suspend fun dropUnusedPictures() = editAppLooks { it }

    private fun decodeLooks(prefs: Preferences): AppLooks =
        prefs[K_LOOKS]?.let { runCatching { json.decodeFromString(AppLooks.serializer(), it) }.getOrNull() } ?: AppLooks()

    override suspend fun saveAppearance(s: AppearanceSettings) = save(K_APPEARANCE, s)

    override suspend fun savePages(s: PagesSettings) = save(K_PAGES, s)

    override suspend fun saveSecurity(s: SecuritySettings) {
        dataStore.edit { it.putSecurity(s) }
    }

    override suspend fun saveBackup(s: BackupSettings) = editBackup { s }

    override suspend fun editBackup(change: (BackupSettings) -> BackupSettings) {
        dataStore.edit { prefs ->
            val current =
                try {
                    storedBackup(prefs)
                } catch (_: KeystoreUnavailableException) {
                    return@edit
                }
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
    override suspend fun exportAllSettings(quickItems: QuickItems): String {
        val all = buildExportSnapshot()
        val locked = LockScope.entries.filter { all.security.methodOf(it) != LockMethod.NONE }
        val readable =
            all.copy(
                security = LockScope.entries.fold(all.security) { s, scope -> s.withoutLock(scope) },
                locksLeftOut = locked.mapTo(linkedSetOf()) { it.name },
                quickItems = quickItems,
            )
        return json.encodeToString(LauncherSettings.serializer(), readable)
    }

    override suspend fun exportAllSettingsEncrypted(
        password: String,
        quickItems: QuickItems,
    ): String {
        val plain = json.encodeToString(LauncherSettings.serializer(), buildExportSnapshot().copy(quickItems = quickItems))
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
        val security = securityIn(prefs)
        // A portable backup file (local .json or Drive) must never carry the NAS
        // password, not even one typed into the address. Address/path/username are not
        // secrets and stay so a restore only needs the password re-entered.
        val backup = backupIn(prefs).let { it.copy(nasPassword = "", nasAddress = withoutUserInfo(it.nasAddress)) }
        val looks = decodeLooks(prefs)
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
                appLooks = looks,
                iconPictures = withContext(Dispatchers.IO) { iconPictures.export(looks.pictures) },
            )
        return full
    }

    /**
     * v8 FIX: Decode first, then write everything in a single `edit { }` block so an
     * import either fully succeeds or leaves the previous settings untouched. Previously
     * 11 sequential save() calls left users in a half-imported state on any mid-flight
     * failure.
     */
    override suspend fun importAllSettings(
        jsonStr: String,
        restoreQuickItems: suspend (QuickItems) -> Unit,
    ): ImportResult {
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
            withContext(Dispatchers.IO) { iconPictures.restore(s.iconPictures) }
            dataStore.edit { prefs ->
                fun <T> putJson(
                    key: Preferences.Key<String>,
                    value: T,
                    serializer: kotlinx.serialization.KSerializer<T>,
                ) {
                    prefs[key] = json.encodeToString(serializer, value)
                }
                val home = s.homeLayout?.sanitized()
                val grid = prefs[K_HOME]?.let { decodeHome(it) ?: decodeHome(prefs[K_HOME_PREVIOUS]) ?: HomeLayout() }
                // A backup from before 11 has no home grid. A grid the user arranged stays, with its
                // pages; one holding only the built-in blocks is rebuilt from the restored dock and widgets.
                val keepsGrid = home == null && grid != null && !grid.isUntouched()
                val pages = if (keepsGrid) s.pages.withPagesUsedBy(grid, storedPages(prefs)) else s.pages
                val onPhone = securityIn(prefs)
                val security = restoredSecurity(s, onPhone)
                setLocksAgain = security.second

                putJson(K_APPEARANCE, s.appearance, AppearanceSettings.serializer())
                putJson(K_PAGES, pages, PagesSettings.serializer())
                // SecuritySettings + BackupSettings must go through the encrypted path.
                prefs.putSecurity(security.first)
                val backup = restoredBackup(s.backup, backupIn(prefs))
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
                    prefs[K_HOME]?.let { if (decodeHome(it) == null) prefs[K_HOME_UNREADABLE] = it }
                    prefs.remove(K_HOME)
                    prefs.remove(K_HOME_PREVIOUS)
                }
                // A backup from before 20 says nothing about names and icons, so those here stay.
                s.appLooks?.let { putJson(K_LOOKS, it, AppLooks.serializer()) }
                // Last and inside this edit: if the notes fail, the settings stay as they were. The other way
                // round (the store can't be written after this) leaves notes added, which a retry doesn't double.
                restoreQuickItems(s.quickItems)
            }
            dropUnusedPictures()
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

    /** These pages, and those of [current] that hold something in [grid]: a page that is gone takes its items along. */
    private fun PagesSettings.withPagesUsedBy(
        grid: HomeLayout,
        current: PagesSettings,
    ): PagesSettings {
        val here = (enabledPages + customPages).mapTo(hashSetOf()) { it.id }
        val used = grid.pages.filterValues { it.isNotEmpty() }.keys - here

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
     * user, so that a file can't name another server and be sent it. Nor can it start sending
     * backups there by itself: automatic backup then waits for the user to turn it on.
     */
    private fun restoredBackup(
        theirs: BackupSettings,
        onPhone: BackupSettings,
    ): BackupSettings {
        val sameServer = theirs.nasAddress == onPhone.nasAddress && theirs.nasUsername == onPhone.nasUsername
        val canRun =
            when (theirs.autoBackupDestination) {
                BackupDestination.NAS -> sameServer
                BackupDestination.LOCAL -> BackupManager.canUseDownloads
                BackupDestination.GOOGLE_DRIVE, BackupDestination.ONEDRIVE, BackupDestination.BOX -> true
            }
        return theirs.copy(
            autoBackupEnabled = theirs.autoBackupEnabled && canRun,
            nasPassword = if (sameServer) onPhone.nasPassword else "",
            lastBackupTimestamp = onPhone.lastBackupTimestamp,
            lastBackupSuccess = onPhone.lastBackupSuccess,
        )
    }

    override suspend fun importAllSettingsEncrypted(
        content: String,
        password: String,
        restoreQuickItems: suspend (QuickItems) -> Unit,
    ): ImportResult {
        val plain =
            if (com.ailauncher.app.security.PortableBackupCrypto
                    .isEncrypted(content)
            ) {
                portableBackupCrypto.decryptOrNull(content, password) ?: return ImportResult.WRONG_PASSWORD
            } else {
                content
            }
        return importAllSettings(plain, restoreQuickItems)
    }

    /** Reset everything to defaults */
    override suspend fun resetAll() {
        dataStore.edit { it.clear() }
        dropUnusedPictures()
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
