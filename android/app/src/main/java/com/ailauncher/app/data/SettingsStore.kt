package com.ailauncher.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import timber.log.Timber
import java.io.File

private const val SETTINGS_STORE = "launcher_settings"

/** Copies of corrupt settings files, in a folder of their own that the auto-backup rules leave out. */
internal const val CORRUPT_COPIES_DIR = "corrupt"
internal const val MAX_CORRUPT_COPIES = 3

@Volatile private var processStore: DataStore<Preferences>? = null
private val storeLock = Any()

/** The settings store. One for the whole process: a second one on the same file throws. */
internal val Context.settingsDataStore: DataStore<Preferences>
    get() =
        processStore ?: synchronized(storeLock) {
            processStore ?: run {
                val app = applicationContext
                settingsStore { app.preferencesDataStoreFile(SETTINGS_STORE) }.also { processStore = it }
            }
        }

/**
 * v20: a store that starts over from the defaults when its file can't be read. Without that the
 * first read of the settings threw, and the home app crashed again at every start. The
 * unreadable file is kept, so that what was in it is not lost for good.
 */
internal fun settingsStore(
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    produceFile: () -> File,
): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler =
            ReplaceFileCorruptionHandler { e ->
                Timber.e(e, "The settings file is corrupt; starting from the defaults")
                keepCorruptCopy(produceFile())
                emptyPreferences()
            },
        scope = scope,
        produceFile = produceFile,
    )

/** Copies [file] into the folder next to it and drops the oldest copies. A failed copy (no space) must not stop the recovery. */
private fun keepCorruptCopy(file: File) {
    try {
        val copies = File(file.parentFile, CORRUPT_COPIES_DIR)
        file.copyTo(File(copies, "${file.name}.${System.currentTimeMillis()}"), overwrite = true)
        copies
            .listFiles()
            .orEmpty()
            .sortedByDescending { it.name }
            .drop(MAX_CORRUPT_COPIES)
            .forEach { it.delete() }
    } catch (e: Exception) {
        Timber.w(e, "The corrupt settings file could not be copied")
    }
}
