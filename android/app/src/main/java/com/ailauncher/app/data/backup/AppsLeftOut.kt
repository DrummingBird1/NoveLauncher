package com.ailauncher.app.data.backup

import android.content.Context
import android.util.AtomicFile
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * v20: the apps that backups without a password didn't name, for the day one is restored. The list
 * also holds apps that have left the Personal Zone since, so it is in a file that Android's own
 * backup and its copy to a new phone skip. Losing it only means that a restore keeps less.
 */
internal class AppsLeftOut(
    private val context: Context,
) {
    private val file get() = AtomicFile(File(context.noBackupFilesDir, "apps_left_out_of_backups"))

    /** Empty also when the file can't be read. */
    @Synchronized fun read(): Set<String> {
        val file = file
        if (!file.baseFile.exists()) return emptySet()
        return try {
            file
                .readFully()
                .decodeToString()
                .lines()
                .filterTo(linkedSetOf()) { it.isNotEmpty() }
        } catch (e: IOException) {
            Timber.w(e, "Could not read which apps backups left out")
            emptySet()
        }
    }

    @Synchronized fun add(apps: Set<String>) {
        val before = read()
        if (before.containsAll(apps)) return
        val file = file
        try {
            val out = file.startWrite()
            try {
                out.write((before + apps).joinToString("\n").toByteArray())
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            Timber.w(e, "Could not note which apps this backup leaves out")
        }
    }

    @Synchronized fun clear() = file.delete()
}
