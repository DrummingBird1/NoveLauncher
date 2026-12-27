package com.ailauncher.app.data

import android.app.KeyguardManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ailauncher.app.data.backup.AppsLeftOut
import com.ailauncher.app.data.backup.BackupManager
import com.ailauncher.app.data.icons.IconPictures
import com.ailauncher.app.domain.backup.names
import com.ailauncher.app.domain.backup.withZoneOf
import com.ailauncher.app.domain.backup.withoutZone
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.ShownByMoment
import com.ailauncher.app.domain.home.editActive
import com.ailauncher.app.domain.home.inUse
import com.ailauncher.app.domain.home.rememberingPagesOf
import com.ailauncher.app.domain.home.sanitized
import com.ailauncher.app.domain.home.withPagesOf
import com.ailauncher.app.domain.home.withRemovedPagesFor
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
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.domain.moments.sanitized
import com.ailauncher.app.domain.moments.withoutPagesOf
import com.ailauncher.app.domain.notes.QuickItems
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.domain.repository.LocksUnreadableException
import com.ailauncher.app.security.CredentialHash
import com.ailauncher.app.security.SecureCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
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

        // v20: names of the LockScopes that are locked, in the clear, for the day the group itself can't be read.
        private val K_LOCKED_SCOPES = stringSetPreferencesKey("locked_scopes")

        private val K_WIDGETS = stringPreferencesKey("widgets")
        private val K_NEWS = stringPreferencesKey("news")
        private val K_HIDDEN = stringPreferencesKey("hidden_apps")
        private val K_SMART = stringPreferencesKey("smart_control")
        private val K_MOMENTS = stringPreferencesKey("home_moments")
        private val K_ADAPTIVE = stringPreferencesKey("adaptive_display")
        private val K_REPAIR = stringPreferencesKey("repair")
        private val K_ONBOARDING = stringPreferencesKey("onboarding")

        // v20: the home grid. PREVIOUS is the last readable value before the latest write;
        // UNREADABLE keeps a value this version couldn't decode, so nothing is thrown away.
        private val K_HOME = stringPreferencesKey("home_layout")
        private val K_HOME_PREVIOUS = stringPreferencesKey("home_layout_previous")
        private val K_HOME_UNREADABLE = stringPreferencesKey("home_layout_unreadable")
        private val HOME_KEYS = listOf(K_HOME, K_HOME_PREVIOUS, SavedLayoutsStore.KEY)
        private val WIDGET_ID = Regex("\"widgetId\"\\s*:\\s*(\\d+)")
        private val K_DRAWER = stringPreferencesKey("drawer")
        private val K_LOOKS = stringPreferencesKey("app_looks")

        private val USER_INFO = Regex("^([a-zA-Z]+://)?.*@")

        /** An address that works holds no user name; an "@" in its path belongs there. */
        private fun withoutUserInfo(address: String) =
            if (BackupManager.nasUrl(address, "") != null) address else address.replace(USER_INFO, "$1")

        /** In every backup any version has written. */
        private val EVERY_BACKUP_HAS = listOf("appearance", "pages")
    }

    private val iconPictures by lazy { IconPictures(context) }
    private val appsLeftOut = AppsLeftOut(context)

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

    private val security = EncryptedGroup("security", SecuritySettings.serializer(), json, secureCrypto)
    private val backup = EncryptedGroup("backup", BackupSettings.serializer(), json, secureCrypto)

    override val securityFlow: Flow<SecuritySettings> = security.follow(dataStore.data, ::securityInUse)

    private fun securityInUse(
        stored: SecuritySettings?,
        prefs: Preferences,
    ) = (stored ?: locksWithoutCodes(prefs)).withoutLostLocks()

    /**
     * v20: what stays when the stored locks can't be read. They used to count as "no locks", so
     * a keystore fault opened everything. Now each one that was set is opened by the phone's own
     * lock, and the user can set a new code.
     */
    private fun locksWithoutCodes(prefs: Preferences): SecuritySettings =
        LockScope.entries
            .filter { it.name in prefs[K_LOCKED_SCOPES].orEmpty() }
            .fold(SecuritySettings()) { s, scope -> s.withLostCode(scope) }

    /** On a phone without a lock of its own nothing could open a lock whose code is lost, so there it is gone. */
    private fun SecuritySettings.withoutLostLocks(): SecuritySettings =
        if (context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true) {
            this
        } else {
            LockScope.entries.filter { isCodeLost(it) }.fold(this) { s, scope -> s.withoutLock(scope) }
        }

    private fun MutablePreferences.noteLockedScopes(s: SecuritySettings) {
        this[K_LOCKED_SCOPES] = LockScope.entries.filter { s.methodOf(it) != LockMethod.NONE }.mapTo(mutableSetOf()) { it.name }
    }

    override suspend fun editSecurity(
        evenIfUnreadable: Boolean,
        change: (SecuritySettings) -> SecuritySettings,
    ): Boolean {
        var done = false
        dataStore.edit { prefs -> done = prefs.editLocks(evenIfUnreadable, change) }
        return done
    }

    private suspend fun MutablePreferences.editLocks(
        evenIfUnreadable: Boolean,
        change: (SecuritySettings) -> SecuritySettings,
    ) = security.edit(this, locksWithoutCodes(this), evenIfUnreadable) { change(it).also { next -> noteLockedScopes(next) } }

    override suspend fun recoverStored() {
        dataStore.edit { prefs ->
            security.recover(prefs) { now, before ->
                LockScope.entries
                    .filter(now::isCodeLost)
                    .fold(now) { s, scope -> s.withLockOf(scope, before) }
                    .copy(
                        lockedAppPackages = now.lockedAppPackages + before.lockedAppPackages,
                        isLayoutLocked = now.isLayoutLocked || before.isLayoutLocked,
                    ).also { prefs.noteLockedScopes(it) }
            }
            backup.recover(prefs) { now, before ->
                when {
                    now.nasAddress.isEmpty() -> now.withNasOf(before)
                    now.nasPassword.isEmpty() && now.hasNasOf(before) -> now.copy(nasPassword = before.nasPassword)
                    else -> now
                }
            }
            if (K_LOCKED_SCOPES !in prefs) security.storedOrNull(prefs)?.let { prefs.noteLockedScopes(it) }
        }
    }

    override val backupFlow: Flow<BackupSettings> = backup.follow(dataStore.data) { stored, _ -> stored ?: BackupSettings() }

    override suspend fun backupOrNull(): BackupSettings? {
        val prefs = dataStore.data.first()
        return if (backup.key in prefs) backup.storedOrNull(prefs) else BackupSettings()
    }

    override val widgetsFlow: Flow<List<WidgetSlot>> = flow(K_WIDGETS, emptyList<WidgetSlot>())
    override val newsFlow: Flow<NewsSettings> = flow(K_NEWS, NewsSettings())
    override val hiddenAppsFlow: Flow<HiddenAppsSettings> = flow(K_HIDDEN, HiddenAppsSettings())
    override val smartControlFlow: Flow<SmartControlSettings> = flow(K_SMART, SmartControlSettings())
    override val momentsFlow: Flow<MomentSettings> = flow(K_MOMENTS, MomentSettings()).map { it.sanitized() }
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
     * v20: null until a layout has ever been saved (the launcher then builds one from the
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
            if (next.copy(main = current.main) != current) savedLayouts.save(prefs, next)
            if (next.activeId != current.activeId || next.byMoment != current.byMoment) {
                prefs.openPages(current.byMoment, next)
            } else if (next.screens != current.screens) {
                prefs.bringBackPages()
            }
        }
    }

    /**
     * v20: the pages for the layout that was opened. Those that come back only for a moment's layout
     * are noted, and go away when it is over, or a deleted page would return every day and stay.
     */
    private fun MutablePreferences.openPages(
        before: ShownByMoment?,
        now: HomeLayouts,
    ) {
        val moment = now.byMoment
        if (before != null && (before.momentId != moment?.momentId || before.layoutId != moment.layoutId)) {
            val pages = storedPages(this)
            val next = pages.withoutPagesOf(before, now.inUse)
            if (next != pages) this[K_PAGES] = json.encodeToString(PagesSettings.serializer(), next)
        }
        val here = storedPages(this).enabledPages.mapTo(hashSetOf()) { it.id }
        bringBackPages()
        if (moment == null) return
        val back = if (now.activeId == moment.layoutId) storedPages(this).enabledPages.map { it.id } - here else emptyList()
        val noted = before?.pages.orEmpty().intersect(here) + back
        if (noted != moment.pages) savedLayouts.save(this, now.copy(byMoment = moment.copy(pages = noted)))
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

    override suspend fun hasUnreadableLayouts(): Boolean {
        val prefs = dataStore.data.first()
        return K_HOME_UNREADABLE in prefs || (K_HOME in prefs && decodeHome(prefs[K_HOME]) == null) || savedLayouts.hasUnreadable(prefs)
    }

    /** A layout that is used now may have things on a page that was deleted while it wasn't. */
    private fun MutablePreferences.bringBackPages() {
        val layouts = homeLayouts(this) ?: return
        val raw = this[K_PAGES]
        val pages = if (raw == null) PagesSettings() else runCatching { json.decodeFromString<PagesSettings>(raw) }.getOrNull() ?: return
        val next = layouts.inUse.fold(pages) { all, layout -> all.withPagesOf(layout) }.withRemovedPagesFor(layouts)
        if (next != pages) this[K_PAGES] = json.encodeToString(PagesSettings.serializer(), next)
    }

    override val drawerFlow: Flow<DrawerSettings> = flow(K_DRAWER, DrawerSettings())

    override suspend fun editDrawer(change: (DrawerSettings) -> DrawerSettings) {
        dataStore.edit { prefs ->
            val current = storedDrawer(prefs)
            val next = change(current)
            if (next != current) prefs[K_DRAWER] = json.encodeToString(DrawerSettings.serializer(), next)
        }
    }

    private fun storedDrawer(prefs: Preferences): DrawerSettings =
        prefs[K_DRAWER]?.let { runCatching { json.decodeFromString<DrawerSettings>(it) }.getOrNull() } ?: DrawerSettings()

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

    override suspend fun savePages(s: PagesSettings) {
        dataStore.edit { prefs ->
            val next = if (s.removedPages.isEmpty()) s else homeLayouts(prefs)?.let(s::withRemovedPagesFor) ?: s
            prefs[K_PAGES] = json.encodeToString(PagesSettings.serializer(), next)
        }
    }

    override suspend fun saveSecurity(s: SecuritySettings) {
        editSecurity(evenIfUnreadable = true) { s }
    }

    override suspend fun saveBackup(s: BackupSettings) {
        editBackup(evenIfUnreadable = true) { s }
    }

    override suspend fun editBackup(
        evenIfUnreadable: Boolean,
        change: (BackupSettings) -> BackupSettings,
    ): Boolean {
        var done = false
        dataStore.edit { prefs -> done = backup.edit(prefs, BackupSettings(), evenIfUnreadable, change) }
        return done
    }

    override suspend fun saveWidgets(w: List<WidgetSlot>) = save(K_WIDGETS, w)

    override suspend fun saveNews(s: NewsSettings) = save(K_NEWS, s)

    override suspend fun saveHiddenApps(s: HiddenAppsSettings) = save(K_HIDDEN, s)

    override suspend fun saveSmartControl(s: SmartControlSettings) = save(K_SMART, s)

    override suspend fun editMoments(change: (MomentSettings) -> MomentSettings) {
        dataStore.edit { prefs ->
            val stored = prefs[K_MOMENTS]?.let { runCatching { json.decodeFromString<MomentSettings>(it) }.getOrNull() }
            prefs[K_MOMENTS] = json.encodeToString(MomentSettings.serializer(), change(stored?.sanitized() ?: MomentSettings()))
        }
    }

    override suspend fun editSmartControl(change: (SmartControlSettings) -> SmartControlSettings) {
        dataStore.edit { prefs ->
            val current = prefs[K_SMART]?.let { runCatching { json.decodeFromString(SmartControlSettings.serializer(), it) }.getOrNull() }
            prefs[K_SMART] = json.encodeToString(SmartControlSettings.serializer(), change(current ?: SmartControlSettings()))
        }
    }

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
        val prefs = dataStore.data.first()
        val all = snapshot(prefs)
        val locked = lockedForBackup(prefs)
        val behindPin = if (LockScope.PERSONAL_ZONE in locked) all.hiddenApps.privateFolderPackages else emptySet()
        withContext(Dispatchers.IO) { appsLeftOut.add(behindPin) }
        val readable =
            all
                .copy(
                    security = LockScope.entries.fold(all.security) { s, scope -> s.withoutLock(scope) },
                    locksLeftOut = locked.mapTo(linkedSetOf()) { it.name },
                    zoneAppsLeftOut = behindPin.isNotEmpty(),
                    savedLayouts = all.savedLayouts?.let { savedLayouts.withoutZone(it, behindPin) },
                    quickItems = quickItems,
                ).withoutZone(behindPin)
        return encodeWithPictures(readable)
    }

    override suspend fun isZoneLockedForBackup(): Boolean = LockScope.PERSONAL_ZONE in lockedForBackup(dataStore.data.first())

    /**
     * v20: while the keystore gives no answer, a lock may look gone (see [withoutLostLocks]) that is
     * back a moment later. A backup is for good, so then every lock that was noted counts, or all of them.
     */
    private suspend fun lockedForBackup(prefs: Preferences): List<LockScope> {
        if (security.answers(prefs)) {
            val now = securityInUse(security.storedOrNull(prefs), prefs)
            return LockScope.entries.filter { now.methodOf(it) != LockMethod.NONE }
        }
        val noted = prefs[K_LOCKED_SCOPES] ?: return LockScope.entries
        return LockScope.entries.filter { it.name in noted }
    }

    override suspend fun exportAllSettingsEncrypted(
        password: String,
        quickItems: QuickItems,
    ): String {
        val prefs = dataStore.data.first()
        // On a phone without a lock of its own they would be missing from the file, without a word.
        if (!security.answers(prefs)) throw LocksUnreadableException()
        val all = snapshot(prefs)
        // The user was asked for each code that is in use. Any other would leave without a word.
        val wanted = all.copy(security = all.security.withoutUnusedCodes(), quickItems = quickItems)
        return portableBackupCrypto.encrypt(encodeWithPictures(wanted), password)
    }

    /** With the pictures of the names and icons in [settings], and no others. */
    private suspend fun encodeWithPictures(settings: LauncherSettings): String {
        val pictures = withContext(Dispatchers.IO) { iconPictures.export(settings.appLooks?.pictures.orEmpty()) }
        return json.encodeToString(LauncherSettings.serializer(), settings.copy(iconPictures = pictures))
    }

    private suspend fun snapshot(prefs: Preferences): LauncherSettings {
        fun <T> decode(
            key: Preferences.Key<String>,
            default: T,
            serializer: kotlinx.serialization.KSerializer<T>,
        ): T {
            val raw = prefs[key] ?: return default
            return runCatching { json.decodeFromString(serializer, raw) }.getOrNull() ?: default
        }
        // A portable backup file (local .json or Drive) must never carry the NAS
        // password, not even one typed into the address. Address/path/username are not
        // secrets and stay so a restore only needs the password re-entered.
        val portableBackup =
            (backup.storedOrNull(prefs) ?: BackupSettings()).let {
                it.copy(nasPassword = "", nasAddress = withoutUserInfo(it.nasAddress))
            }
        val full =
            LauncherSettings(
                appearance = decode(K_APPEARANCE, AppearanceSettings(), AppearanceSettings.serializer()),
                pages = decode(K_PAGES, PagesSettings(), PagesSettings.serializer()),
                security = securityInUse(security.storedOrNull(prefs), prefs),
                backup = portableBackup,
                widgets = decode(K_WIDGETS, emptyList(), ListSerializer(WidgetSlot.serializer())),
                news = decode(K_NEWS, NewsSettings(), NewsSettings.serializer()),
                hiddenApps = decode(K_HIDDEN, HiddenAppsSettings(), HiddenAppsSettings.serializer()),
                smartControl = decode(K_SMART, SmartControlSettings(), SmartControlSettings.serializer()),
                adaptiveDisplay = decode(K_ADAPTIVE, AdaptiveDisplaySettings(), AdaptiveDisplaySettings.serializer()),
                repair = decode(K_REPAIR, RepairSettings(), RepairSettings.serializer()),
                onboarding = decode(K_ONBOARDING, OnboardingState(), OnboardingState.serializer()),
                homeLayout = decodeHome(prefs[K_HOME]) ?: decodeHome(prefs[K_HOME_PREVIOUS]),
                savedLayouts = savedLayouts.stored(prefs),
                moments = decode(K_MOMENTS, MomentSettings(), MomentSettings.serializer()),
                drawer = decode(K_DRAWER, DrawerSettings(), DrawerSettings.serializer()),
                appLooks = decodeLooks(prefs),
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
        restoreRest: suspend (LauncherSettings) -> Unit,
    ): ImportResult {
        val file =
            try {
                val content = json.parseToJsonElement(jsonStr).jsonObject
                // Every field has a default, so any JSON object would decode, into a full reset.
                if (EVERY_BACKUP_HAS.any { it !in content }) return ImportResult.INVALID
                json.decodeFromJsonElement(LauncherSettings.serializer(), content)
            } catch (_: Exception) {
                return ImportResult.INVALID
            }
        return try {
            var result = ImportResult.OK
            withContext(Dispatchers.IO) { iconPictures.restore(file.iconPictures) }
            dataStore.edit { prefs ->
                fun <T> putJson(
                    key: Preferences.Key<String>,
                    value: T,
                    serializer: kotlinx.serialization.KSerializer<T>,
                ) {
                    prefs[key] = json.encodeToString(serializer, value)
                }
                val hiddenHere = storedHidden(prefs)
                val s = if (LockScope.PERSONAL_ZONE.name in file.locksLeftOut) file.keepingZone(prefs, hiddenHere) else file
                val home = s.homeLayout?.sanitized()
                val here = homeLayouts(prefs)
                // A backup from before 11 has no home grid. A grid the user arranged stays, with its
                // pages; one holding only the built-in blocks is rebuilt from the restored dock and widgets.
                val keepsGrid = home == null && here != null && !here.main.isUntouched()
                val pagesHere = storedPages(prefs)
                val pages = (if (keepsGrid) s.pages.withPagesUsedBy(here.all, pagesHere) else s.pages).rememberingPagesOf(pagesHere)
                val keystoreAnswers = security.answers(prefs)
                var zoneLocked = false

                putJson(K_APPEARANCE, s.appearance, AppearanceSettings.serializer())
                putJson(K_PAGES, pages, PagesSettings.serializer())
                prefs.editLocks(evenIfUnreadable = true) { stored ->
                    // Without an answer the locks may still be fine, even if nothing can open them just now.
                    val onPhone = if (keystoreAnswers) stored.withoutLostLocks() else stored
                    zoneLocked = onPhone.methodOf(LockScope.PERSONAL_ZONE) != LockMethod.NONE
                    val (locks, lost) = restoredSecurity(s, onPhone)
                    result =
                        when {
                            LockScope.entries.any(locks::isCodeLost) -> ImportResult.OK_LOCKS_UNREADABLE
                            lost -> ImportResult.OK_SET_LOCKS_AGAIN
                            else -> ImportResult.OK
                        }
                    locks
                }
                backup.edit(prefs, BackupSettings(), evenIfUnreadable = true) { onPhone -> restoredBackup(s.backup, onPhone) }
                putJson(K_WIDGETS, s.widgets, ListSerializer(WidgetSlot.serializer()))
                putJson(K_NEWS, s.news, NewsSettings.serializer())
                putJson(K_HIDDEN, if (zoneLocked) s.hiddenApps + hiddenHere else s.hiddenApps, HiddenAppsSettings.serializer())
                putJson(K_SMART, s.smartControl, SmartControlSettings.serializer())
                putJson(K_ADAPTIVE, s.adaptiveDisplay, AdaptiveDisplaySettings.serializer())
                s.moments?.let { putJson(K_MOMENTS, it.sanitized(), MomentSettings.serializer()) }
                putJson(K_REPAIR, s.repair, RepairSettings.serializer())
                putJson(K_ONBOARDING, s.onboarding, OnboardingState.serializer())
                s.drawer?.let { theirs ->
                    // Lists of folders are keyed by id, and two of the same would crash them.
                    val drawer = theirs.copy(folders = theirs.folders.distinctBy { it.id })
                    putJson(K_DRAWER, drawer, DrawerSettings.serializer())
                }
                if (home != null) {
                    prefs.putHome(home)
                } else if (!keepsGrid) {
                    prefs[K_HOME]?.let { if (decodeHome(it) == null) prefs[K_HOME_UNREADABLE] = it }
                    prefs.remove(K_HOME)
                    prefs.remove(K_HOME_PREVIOUS)
                }
                // v20: a backup from before saved layouts leaves the ones on this phone, and opens the main one it brought.
                val saved =
                    s.savedLayouts
                        ?: savedLayouts.stored(prefs)?.let { onPhone ->
                            if (keepsGrid) {
                                // A page that the backup has isn't there only for the moment any more.
                                val theirs = s.pages.enabledPages.mapTo(hashSetOf()) { it.id }
                                onPhone.copy(byMoment = onPhone.byMoment?.let { it.copy(pages = it.pages - theirs) })
                            } else {
                                onPhone.copy(activeId = HomeLayouts.MAIN, byMoment = null)
                            }
                        }
                if (saved != null) savedLayouts.replace(prefs, saved)
                prefs.bringBackPages()
                // A backup from before 20 says nothing about names and icons, so those here stay.
                s.appLooks?.let { putJson(K_LOOKS, it.sanitized(), AppLooks.serializer()) }
                // Last and inside this edit: if the notes fail, the settings stay as they were. The other way
                // round (the store can't be written after this) leaves notes added, which a retry doesn't double.
                restoreRest(s)
            }
            dropUnusedPictures()
            result
        } catch (_: Exception) {
            ImportResult.INVALID
        }
    }

    /** v20: this backup had to leave the Personal Zone's apps out, so all that this phone knows about them stays. */
    private suspend fun LauncherSettings.keepingZone(
        prefs: Preferences,
        hiddenHere: HiddenAppsSettings,
    ): LauncherSettings {
        val store = this@SettingsRepository.savedLayouts
        // An app may have left the zone since. A file that names it was made after that, and is followed. One
        // that doesn't may have left it out or had nothing to say: then what is here stays, so that nothing is lost.
        val leftOut =
            withContext(Dispatchers.IO) { appsLeftOut.read() }
                .filterNot { app -> names(app) || savedLayouts?.let { store.names(it, app) } == true }
        // An older backup still lists the zone, though it left the names and icons of its apps out.
        val zone = hiddenHere.privateFolderPackages + hiddenApps.privateFolderPackages + leftOut
        val here = snapshot(prefs)
        return withZoneOf(here, zone).copy(savedLayouts = savedLayouts?.let { store.withZoneOf(it, here.savedLayouts, zone) })
    }

    private fun HomeLayout.isUntouched(): Boolean =
        zones.all { zone ->
            items(zone).all {
                it.content is HomeContent.Block &&
                    it.stacked.isEmpty()
            }
        }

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
     * user, so that a file can't name another server and be sent it. Nor can it start sending
     * backups there by itself: automatic backup then waits for the user to turn it on.
     */
    private fun restoredBackup(
        theirs: BackupSettings,
        onPhone: BackupSettings,
    ): BackupSettings {
        val sameServer = theirs.hasNasOf(onPhone)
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
        restoreRest: suspend (LauncherSettings) -> Unit,
    ): ImportResult {
        val plain =
            if (com.ailauncher.app.security.PortableBackupCrypto
                    .isEncrypted(content)
            ) {
                portableBackupCrypto.decryptOrNull(content, password) ?: return ImportResult.WRONG_PASSWORD
            } else {
                content
            }
        return importAllSettings(plain, restoreRest)
    }

    /** Reset everything to defaults */
    override suspend fun resetAll() {
        dataStore.edit { it.clear() }
        withContext(Dispatchers.IO) {
            iconPictures.deleteAll()
            appsLeftOut.clear()
        }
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
