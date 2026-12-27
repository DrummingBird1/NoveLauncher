package com.ailauncher.app.data.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import com.ailauncher.app.AppLocales
import com.ailauncher.app.R
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.db.QuickItemsDao
import com.ailauncher.app.domain.models.BackupDestination
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.models.LauncherSettings
import com.ailauncher.app.domain.notes.QuickItems
import com.ailauncher.app.domain.repository.ImportResult
import com.ailauncher.app.domain.repository.LocksUnreadableException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BackupManager(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val quickItems: QuickItemsDao,
    private val drive: DriveClient = DriveClient(),
    private val connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    sealed class BackupResult {
        /** [notesLeftOut]: there are notes or tasks behind the Personal Zone's PIN, and the file doesn't hold them. */
        data class Success(
            val path: String,
            val notesLeftOut: Boolean = false,
        ) : BackupResult()

        data class Error(
            val message: String,
        ) : BackupResult()
    }

    /**
     * [notesLeftOut]: the backup says that it was made without the notes and tasks, see [BackupResult.Success].
     * [zoneAppsLeftOut]: and without the apps of the Personal Zone.
     * [autoBackupOff]: it has a schedule, but the user has to turn automatic backup on here.
     */
    data class RestoreResult(
        val settings: ImportResult,
        val notesLeftOut: Boolean = false,
        val zoneAppsLeftOut: Boolean = false,
        val autoBackupOff: Boolean = false,
    )

    /** One of the app's own files in Downloads. A file saved anywhere else is picked by the user. */
    data class BackupFile(
        val displayName: String,
        val timestamp: Long,
        val uri: Uri,
        /** False for a file left in the folder of the old name. */
        val inCurrentFolder: Boolean = true,
    )

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)

    /** Error text in the in-app language — below Android 13 the Application context doesn't carry it. */
    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ): String = AppLocales.wrap(context).getString(id, *args)

    fun newFileName(): String = "habayta_backup_${dateFormat.format(Date())}.json"

    /** [password] blank = plain-JSON export (default), which leaves out the lock codes, and the notes
     *  and tasks if they are behind a PIN; non-blank = AES-256-GCM envelope with everything, which
     *  only that password can open (see PortableBackupCrypto). */
    suspend fun backup(
        destination: BackupDestination,
        password: String = "",
    ): BackupResult =
        save(password) { data ->
            val fileName = newFileName()
            val settings = settingsRepo.backupOrNull()
            when (destination) {
                BackupDestination.LOCAL -> {
                    backupToDownloads(fileName, data).also {
                        // Unread settings don't say how many files the user wants to keep.
                        if (it is BackupResult.Success && settings != null) pruneLocalBackups(settings.maxLocalBackupsToKeep)
                    }
                }

                BackupDestination.GOOGLE_DRIVE -> {
                    backupToGoogleDrive(fileName, data)
                }

                // OneDrive: graph.microsoft.com path-upload requires a Microsoft OAuth flow
                // we haven't wired up yet. Returns a clear error rather than silently
                // failing on whatever happens to be in the legacy oauth_token slot.
                BackupDestination.ONEDRIVE -> {
                    BackupResult.Error(text(R.string.backup_error_onedrive))
                }

                // Box: upload.box.com/api/2.0/files/content requires a multipart upload
                // with a parent_id and a Box OAuth flow. Disabled until properly implemented.
                BackupDestination.BOX -> {
                    BackupResult.Error(text(R.string.backup_error_box))
                }

                BackupDestination.NAS -> {
                    backupToNas(fileName, data, settings ?: BackupSettings())
                }
            }
        }

    /** v20: into a file the user has just created with the system's file picker. */
    suspend fun backupTo(
        file: Uri,
        password: String = "",
    ): BackupResult =
        save(password) { data ->
            // "wt": the user may have picked an existing, longer file.
            val out = context.contentResolver.openOutputStream(file, "wt")
            if (out == null) {
                BackupResult.Error(text(R.string.backup_error_save))
            } else {
                out.use { it.write(data.toByteArray()) }
                BackupResult.Success(nameOf(file))
            }
        }

    /** Not cancelled half way: closing Settings must not leave half a file, or a backup nobody recorded. */
    private suspend fun save(
        password: String,
        store: suspend (String) -> BackupResult,
    ): BackupResult =
        withContext(Dispatchers.IO + NonCancellable) {
            val result =
                try {
                    val items = quickItemsFor(password)
                    val data =
                        if (password.isEmpty()) {
                            settingsRepo.exportAllSettings(items)
                        } else {
                            settingsRepo.exportAllSettingsEncrypted(password, items)
                        }
                    val stored = store(data)
                    if (stored is BackupResult.Success) stored.copy(notesLeftOut = items.leftOut) else stored
                } catch (e: LocksUnreadableException) {
                    BackupResult.Error(text(R.string.backup_error_locks_unreadable))
                } catch (e: Exception) {
                    Timber.w(e, "Backup failed")
                    BackupResult.Error(text(R.string.backup_error_save))
                }
            try {
                settingsRepo.editBackup {
                    it.copy(lastBackupTimestamp = System.currentTimeMillis(), lastBackupSuccess = result is BackupResult.Success)
                }
            } catch (e: Exception) {
                Timber.w(e, "Could not record the backup")
            }
            result
        }

    /** A file that anyone can read may not hold what the Personal Zone asks a PIN for. */
    private suspend fun quickItemsFor(password: String): QuickItems {
        val all = quickItems.forBackup()
        return if (password.isEmpty() && settingsRepo.isZoneLockedForBackup()) all.withoutContent() else all
    }

    private fun nameOf(file: Uri): String =
        try {
            context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: Exception) {
            null
        } ?: file.lastPathSegment.orEmpty()

    /** Deletes the oldest local backups beyond [keep] (0 = unlimited, no-op).
     *  Only LOCAL is pruned — Drive/NAS pruning would need a list+delete API
     *  round-trip per destination, out of scope for now. */
    private fun pruneLocalBackups(keep: Int) {
        if (keep <= 0) return
        // Only this folder: backups made under the old name are never removed.
        val files = listLocalBackups().filter { it.inCurrentFolder }
        if (files.size <= keep) return
        files.drop(keep).forEach { old ->
            try {
                context.contentResolver.delete(old.uri, null, null)
            } catch (_: Exception) {
            }
        }
    }

    /** The content of a backup file, to hand to [restoreFromJson]; null if it can't be read or can't be a backup. */
    suspend fun read(file: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(file)?.use { it.readTextUpTo(MAX_BACKUP_BYTES) }
            } catch (e: Exception) {
                Timber.w(e, "Could not read the backup")
                null
            }
        }

    private fun InputStream.readTextUpTo(limit: Int): String? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = read(buffer)
            if (count < 0) return out.toString("UTF-8")
            out.write(buffer, 0, count)
            if (out.size() > limit) return null
        }
    }

    /** [password] is only used if [content] turns out to be a [com.ailauncher.app.security.PortableBackupCrypto]
     *  envelope — a plain-JSON backup restores fine with an empty password. */
    suspend fun restoreFromJson(
        content: String,
        password: String = "",
    ): RestoreResult =
        withContext(Dispatchers.IO + NonCancellable) {
            var file = LauncherSettings()
            val settings =
                settingsRepo.importAllSettingsEncrypted(content, password) { restored ->
                    quickItems.restore(restored.quickItems)
                    file = restored
                }
            val backup = settingsRepo.backupFlow.first()
            RestoreResult(
                settings,
                notesLeftOut = file.quickItems.leftOut,
                zoneAppsLeftOut = file.zoneAppsLeftOut,
                autoBackupOff = settings.isRestored && backup.schedule != backup.activeSchedule,
            )
        }

    private fun backupToDownloads(
        fileName: String,
        data: String,
    ): BackupResult =
        if (canUseDownloads) {
            backupToMediaStore(fileName, data)
        } else {
            // Android 8 and 9 would need a storage permission. Settings offers "Save to a file" there.
            BackupResult.Error(text(R.string.backup_error_save))
        }

    /**
     * v8 FIX: Write via MediaStore.Downloads on API 29+ so the backup respects
     * scoped storage. The legacy Environment.getExternalStoragePublicDirectory
     * path silently fails on most Android 11+ devices.
     *
     * v9: @RequiresApi documents the API-29 contract that [backupToDownloads] already
     * enforces with its SDK_INT >= Q guard. Lint's interprocedural analysis
     * doesn't follow that guard across the method boundary, so without this
     * annotation it flags MediaStore.Downloads.EXTERNAL_CONTENT_URI as a NewApi
     * error and (with abortOnError) fails the build.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun backupToMediaStore(
        fileName: String,
        data: String,
    ): BackupResult {
        val values =
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Habayta")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        val resolver = context.contentResolver
        val uri =
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return BackupResult.Error(text(R.string.backup_error_save))
        return try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("No output stream")
            out.use { it.write(data.toByteArray()) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            BackupResult.Success("Downloads/Habayta/$fileName")
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            Timber.w(e, "Backup to Downloads failed")
            BackupResult.Error(text(R.string.backup_error_save))
        }
    }

    /**
     * Uploads with a real OAuth2 *access token*. v10: the token now comes from
     * [DriveAuth] (Google Identity Services AuthorizationClient) — the account is
     * connected from Settings → Backup. Fetched fresh each call; Google access
     * tokens are short-lived and AuthorizationClient caches/refreshes them itself.
     * The file goes into the app's "Habayta" folder under its real name.
     */
    private fun backupToGoogleDrive(
        fileName: String,
        data: String,
    ): BackupResult =
        withDriveToken({ BackupResult.Error(it) }) { token ->
            val folderId = drive.findOrCreateFolder(token)
            val file = drive.upload(token, fileName, data, folderId)
            BackupResult.Success("Google Drive: ${DriveClient.FOLDER_NAME}/${file.name}")
        }

    /** Result of a Drive call made outside [backup] (listing / downloading for restore). */
    sealed class DriveResult<out T> {
        data class Success<T>(
            val value: T,
        ) : DriveResult<T>()

        data class Error(
            val message: String,
        ) : DriveResult<Nothing>()
    }

    /** The app's backups in Google Drive, newest first. */
    suspend fun listDriveBackups(): DriveResult<List<DriveClient.DriveFile>> =
        withContext(Dispatchers.IO) {
            withDriveToken({ DriveResult.Error(it) }) { token -> DriveResult.Success(drive.listBackups(token)) }
        }

    /** Raw content of a Drive backup — plain JSON or a PortableBackupCrypto
     *  envelope — to hand to [restoreFromJson]. */
    suspend fun downloadDriveBackup(file: DriveClient.DriveFile): DriveResult<String> =
        withContext(Dispatchers.IO) {
            withDriveToken({ DriveResult.Error(it) }) { token -> DriveResult.Success(drive.download(token, file.id)) }
        }

    /**
     * Runs [block] with a fresh Drive access token. No token (never connected, or
     * consent revoked), a rejected token (401 — dropped from AuthorizationClient's
     * cache so the next attempt re-fetches) and any other failure become [onError]
     * with a message for the UI. Without Google Play services nothing is tried —
     * a Drive destination saved on another phone can still reach here after a
     * restore, even though Settings no longer offers it.
     */
    private inline fun <T> withDriveToken(
        onError: (String) -> T,
        block: (token: String) -> T,
    ): T {
        if (!com.ailauncher.app.BuildConfig.DRIVE_BACKUP_ENABLED) {
            return onError(text(R.string.backup_error_drive_disabled))
        }
        if (!isDriveAvailable()) {
            return onError(text(R.string.backup_error_play_services_missing))
        }
        val token =
            DriveAuth.accessTokenBlocking(context)
                ?: return onError(text(R.string.backup_error_not_connected))
        return try {
            block(token)
        } catch (e: DriveClient.HttpException) {
            if (e.code == 401) {
                try {
                    DriveAuth.client(context).clearToken(
                        com.google.android.gms.auth.api.identity.ClearTokenRequest
                            .builder()
                            .setToken(token)
                            .build(),
                    )
                } catch (_: Exception) {
                }
                onError(text(R.string.backup_error_token_expired))
            } else {
                onError("Google Drive error: ${e.message}")
            }
        } catch (e: Exception) {
            onError("Google Drive: ${e.message}")
        }
    }

    /**
     * v9: NAS now reads its settings (address/path/credentials) from the same
     * BackupSettings instance the UI writes to. Previously the UI saved to
     * DataStore while this method read from a separate SharedPreferences file
     * called "nas_config" that nothing populated — so NAS backups silently
     * always failed with "NAS not configured".
     *
     * Also: HTTPS-only. The backup lists every locked app, and the request carries
     * the NAS password; sending that to a plaintext NAS over LAN is the same as
     * publishing it. Self-signed certs on a private network still work via the
     * user's trust store (Network Security Config).
     */
    private fun nasAuthHeader(backup: BackupSettings): String? {
        if (backup.nasUsername.isEmpty()) return null
        val creds = "${backup.nasUsername}:${backup.nasPassword}"
        return "Basic " + android.util.Base64.encodeToString(creds.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
    }

    private fun putNasFile(
        file: URL,
        data: String,
        backup: BackupSettings,
    ): Int {
        val conn = connect(file)
        return try {
            conn.requestMethod = "PUT"
            // A followed redirect repeats a PUT as a GET, whose 200 would pass for a saved backup.
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Content-Type", "application/json")
            nasAuthHeader(backup)?.let { conn.setRequestProperty("Authorization", it) }
            conn.doOutput = true
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.outputStream.use { it.write(data.toByteArray()) }
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }

    private fun backupToNas(
        fileName: String,
        data: String,
        backup: BackupSettings,
    ): BackupResult {
        val address = backup.nasAddress.trim()
        if (address.isEmpty()) return BackupResult.Error(text(R.string.backup_error_nas_not_configured))
        if (!address.startsWith("https://", ignoreCase = true)) {
            return BackupResult.Error(text(R.string.backup_error_nas_http_refused))
        }
        val folder = backup.nasPath.ifBlank { DEFAULT_NAS_PATH }
        val file = nasUrl(address, "$folder/$fileName") ?: return BackupResult.Error(text(R.string.backup_error_nas_address))
        return try {
            when (val code = putNasFile(file, data, backup)) {
                in 200..299 -> BackupResult.Success("NAS: ${file.host}")

                // What WebDAV servers answer to a PUT into a folder that isn't there. Creating it takes
                // a MKCOL request, which HttpURLConnection can't send.
                404, 409 -> BackupResult.Error(text(R.string.backup_error_nas_folder, folder))

                else -> BackupResult.Error(text(R.string.backup_error_nas_http_code, code))
            }
        } catch (e: Exception) {
            BackupResult.Error(text(R.string.backup_error_nas_io, e.message ?: ""))
        }
    }

    /** The app's backups in Downloads, newest first. After a reinstall Android no longer shows them to the app. */
    fun listLocalBackups(): List<BackupFile> = if (canUseDownloads) listMediaStoreBackups() else emptyList()

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun listMediaStoreBackups(): List<BackupFile> {
        val results = mutableListOf<BackupFile>()
        val projection =
            arrayOf(
                MediaStore.Downloads._ID,
                MediaStore.Downloads.DISPLAY_NAME,
                MediaStore.Downloads.DATE_MODIFIED,
                MediaStore.Downloads.RELATIVE_PATH,
            )
        val path = MediaStore.Downloads.RELATIVE_PATH
        val selection = "($path LIKE ? OR $path LIKE ?) AND ${MediaStore.Downloads.MIME_TYPE} = ?"
        val current = "${Environment.DIRECTORY_DOWNLOADS}/Habayta/"
        val args = arrayOf("$current%", "${Environment.DIRECTORY_DOWNLOADS}/NoveLauncher/%", "application/json")
        try {
            context.contentResolver
                .query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    "${MediaStore.Downloads.DATE_MODIFIED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol)
                        val date = cursor.getLong(dateCol) * 1000L
                        val uri =
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI
                                .buildUpon()
                                .appendPath(id.toString())
                                .build()
                        val folder = cursor.getString(cursor.getColumnIndexOrThrow(path))
                        results.add(BackupFile(name, date, uri, inCurrentFolder = folder == current))
                    }
                }
        } catch (_: Exception) {
        }
        return results
    }

    /**
     * Whether Settings offers Google Drive at all. False while the build switch
     * BuildConfig.DRIVE_BACKUP_ENABLED is off (no Google Cloud OAuth client yet),
     * and on phones without Google Play services (Huawei).
     */
    fun isDriveAvailable(): Boolean = com.ailauncher.app.BuildConfig.DRIVE_BACKUP_ENABLED && DriveAuth.isPlayServicesAvailable(context)

    fun isGoogleConnected(): Boolean = getConnectedEmail() != null

    fun getConnectedEmail(): String? = DriveAuth.connectedEmail(context)

    companion object {
        /** Writing to Downloads without a storage permission starts with Android 10. */
        @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.Q)
        val canUseDownloads: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        private const val DEFAULT_NAS_PATH = "/backup/habayta"
        private const val MAX_BACKUP_BYTES = 10 * 1024 * 1024

        /**
         * [path] below the server [address] the user typed; null if that isn't an https server address.
         * The parts are joined, never glued: "https://nas.local" + "evil.com" has to stay on nas.local.
         */
        internal fun nasUrl(
            address: String,
            path: String,
        ): URL? {
            val server =
                try {
                    URL(address.trim())
                } catch (_: MalformedURLException) {
                    return null
                }
            val plainAddress = server.userInfo == null && server.query == null && server.ref == null
            if (!server.protocol.equals("https", ignoreCase = true) || server.host.isNullOrBlank() || !plainAddress) return null
            val parts = "${server.path}/$path".split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." }
            if (".." in parts) return null
            // "%" stays: whoever typed an encoded path meant it.
            return URL("https", server.host, server.port, parts.joinToString("/", prefix = "/") { Uri.encode(it, "%") })
        }
    }
}
