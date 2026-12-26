package com.ailauncher.app.data.nova

import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Nova's table as the study of its backups describes it. No real backup is used in the tests. */
const val NOVA_TABLE =
    "CREATE TABLE favorites (_id INTEGER PRIMARY KEY, title TEXT, intent TEXT, container INTEGER, screen INTEGER, " +
        "cellX REAL, cellY REAL, spanX REAL, spanY REAL, itemType INTEGER, " +
        "appWidgetId INTEGER, appWidgetProvider TEXT, profileId INTEGER, rank INTEGER, novaFlags INTEGER)"

const val NOVA_XML =
    "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"desktop_grid\">6x5</string>\n</map>"

fun intentOf(
    packageName: String,
    className: String = "$packageName.Main",
) = "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;component=$packageName/$className;end"

fun zipOf(
    vararg entries: Pair<String, ByteArray>,
    level: Int = 9,
): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        zip.setLevel(level)
        entries.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
        }
    }
    return out.toByteArray()
}

fun databaseOf(
    folder: File,
    vararg statements: String,
): ByteArray {
    val file = File.createTempFile("made", ".db", folder).also { it.delete() }
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db -> statements.forEach(db::execSQL) }
    return file.readBytes()
}

fun homeRow(
    id: Int,
    packageName: String,
    x: Int,
    y: Int,
) = "INSERT INTO favorites (_id, title, intent, container, screen, cellX, cellY, spanX, spanY, itemType) " +
    "VALUES ($id, 'Title $id', '${intentOf(packageName)}', -100, 0, $x, $y, 1, 1, 0)"
