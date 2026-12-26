package com.ailauncher.app.data.nova

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.CancellationSignal
import android.util.Xml
import com.ailauncher.app.domain.home.nova.MAX_NOVA_GRID
import com.ailauncher.app.domain.home.nova.NovaBackup
import com.ailauncher.app.domain.home.nova.NovaGrid
import com.ailauncher.app.domain.home.nova.NovaLayoutFile
import com.ailauncher.app.domain.home.nova.NovaRow
import com.ailauncher.app.domain.home.nova.novaTarget
import com.ailauncher.app.domain.home.nova.readNovaLayoutFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** The file can't be read as a Nova backup. The message never has anything from the file in it. */
open class NovaFileException(
    message: String,
) : Exception(message)

/** It is a home screen layout from Nova, in a newer form than this app knows. */
class NovaVersionException(
    message: String,
) : NovaFileException(message)

/**
 * v20: turns a Nova Launcher backup into plain rows. The file can come from anywhere, so
 * everything in it is counted, cut and checked here, and no more than [NovaBackup] gets out.
 *
 * It is a zip with a database (what is on the screens) and an XML file (the grid size). Their
 * names changed between versions, so they are recognised by what is in them. The smaller file of
 * Nova 9, with the layout alone, is one JSON text and is read too.
 */
@Singleton
class NovaBackupReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val inUse = ConcurrentHashMap.newKeySet<String>()

        /** @throws NovaFileException for anything that isn't a sound Nova backup. */
        suspend fun read(uri: Uri): NovaBackup =
            withContext(Dispatchers.IO) {
                val checkCancelled = { ensureActive() }
                val folder = newFolder()
                try {
                    val database = File(folder, "import.db")
                    val input = context.contentResolver.openInputStream(uri) ?: refuse("no content")
                    input.use { raw ->
                        val file = CountedInput(raw, MAX_FILE_BYTES, checkCancelled).buffered()
                        file.mark(DATABASE_HEAD.size)
                        val head = file.readHead()
                        file.reset()
                        if (startsWith('{', head)) {
                            readLayoutFile(file)
                        } else {
                            val grid = unpack(file, database)
                            stoppable { stop -> readDatabase(database, checkCancelled, stop) }.copy(grid = grid)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NovaFileException) {
                    throw e
                } catch (e: Exception) {
                    ensureActive()
                    // Not the cause and not its message: both can quote the file.
                    throw NovaFileException(e.javaClass.simpleName)
                } finally {
                    folder.deleteRecursively()
                    inUse -= folder.name
                }
            }

        private fun readLayoutFile(file: InputStream): NovaBackup {
            val text = ByteArrayOutputStream().also { file.copyAfter(ByteArray(0), it, MAX_LAYOUT_BYTES) }
            return when (val layout = readNovaLayoutFile(text.toByteArray().decodeToString().trimStart('\uFEFF'))) {
                is NovaLayoutFile.Read -> layout.backup.also { if (it.rows.size > MAX_ROWS) refuse("too many rows") }
                NovaLayoutFile.UnknownVersion -> throw NovaVersionException("layout version")
                NovaLayoutFile.NotHome -> refuse("not a home layout")
            }
        }

        /** A query runs inside SQLite, where only its signal can stop it, so that is watched from the side. */
        private suspend fun <T> CoroutineScope.stoppable(work: (CancellationSignal) -> T): T {
            val stop = CancellationSignal()
            val watcher =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        stop.cancel()
                    }
                }
            return try {
                work(stop)
            } finally {
                watcher.cancel()
            }
        }

        private fun newFolder(): File {
            val parent = File(context.cacheDir, FOLDER)
            // Left behind if the app was stopped in the middle.
            parent
                .listFiles()
                .orEmpty()
                .filter { it.name !in inUse }
                .forEach { it.deleteRecursively() }
            return File(parent, UUID.randomUUID().toString()).also {
                inUse += it.name
                it.mkdirs()
            }
        }

        /** Writes the database to [database], the only file that is ever written, and returns the grid size. */
        private fun unpack(
            input: InputStream,
            database: File,
        ): NovaGrid {
            val names = hashSetOf<String>()
            var databaseRank = Int.MAX_VALUE
            var grid = NovaGrid()
            var gridRank = Int.MAX_VALUE
            // ZipInputStream itself refuses an entry with a password.
            ZipInputStream(input).use { zip ->
                val unpacked = CountedInput(zip, MAX_UNPACKED_BYTES)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!isSafeName(entry.name) || !names.add(entry.name.lowercase())) refuse("entry name")
                    if (names.size > MAX_ENTRIES) refuse("too many entries")
                    val name = entry.name.substringAfterLast('/').lowercase()
                    val head = unpacked.readHead()
                    if (head.contentEquals(DATABASE_HEAD) && rankOf(name, DATABASE_NAMES) < databaseRank) {
                        databaseRank = rankOf(name, DATABASE_NAMES)
                        database.outputStream().use { unpacked.copyAfter(head, it, MAX_DATABASE_BYTES) }
                    } else if (startsWith('<', head)) {
                        val xml = ByteArrayOutputStream().also { unpacked.copyAfter(head, it, MAX_XML_BYTES) }
                        val found = readGrid(xml.toByteArray())
                        if (found != null && rankOf(name, SETTINGS_NAMES) < gridRank) {
                            gridRank = rankOf(name, SETTINGS_NAMES)
                            grid = found
                        }
                    } else {
                        // Skipping it unpacks it too, so it counts.
                        unpacked.copyAfter(head, null, MAX_UNPACKED_BYTES)
                    }
                }
            }
            if (databaseRank == Int.MAX_VALUE) refuse("no database")
            return grid
        }

        /** Null for an XML file that doesn't have the grid size, like the one with only consent flags. */
        private fun readGrid(xml: ByteArray): NovaGrid? {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            parser.setInput(xml.inputStream(), null)
            val values = mutableMapOf<String, String>()
            var key: String? = null
            while (true) {
                when (parser.nextToken()) {
                    XmlPullParser.DOCDECL -> {
                        refuse("doctype")
                    }

                    XmlPullParser.START_TAG -> {
                        if (parser.depth > MAX_XML_DEPTH) refuse("xml depth")
                        key = parser.getAttributeValue(null, "name")?.takeIf { it in GRID_KEYS }
                        key?.let { values[it] = parser.getAttributeValue(null, "value").orEmpty() }
                    }

                    XmlPullParser.TEXT -> {
                        key?.let { if (values.getValue(it).length < MAX_GRID_TEXT) values[it] = values.getValue(it) + parser.text }
                    }

                    XmlPullParser.END_TAG -> {
                        key = null
                    }

                    XmlPullParser.END_DOCUMENT -> {
                        break
                    }
                }
            }
            if (values.isEmpty()) return null

            fun size(text: String?) = text?.toIntOrNull()?.takeIf { it in 1..MAX_NOVA_GRID }
            // "6x5" is six rows of five. The newer versions write this one, and keep the old numbers beside it.
            val both = GRID_TEXT.matchEntire(values[KEY_GRID].orEmpty().trim())?.groupValues
            return NovaGrid(
                columns = size(both?.get(2)) ?: size(values[KEY_COLUMNS]),
                rows = size(both?.get(1)) ?: size(values[KEY_ROWS]),
                dockColumns = size(values[KEY_DOCK_COLUMNS]),
            )
        }

        private fun readDatabase(
            file: File,
            checkCancelled: () -> Unit,
            stop: CancellationSignal,
        ): NovaBackup {
            // For writing, although nothing is written: a database in write-ahead mode can't be opened
            // read-only without the side file, which isn't in the backup. This is our own copy anyway.
            val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            // Our own handler, since the default one is made for the app's own databases.
            return SQLiteDatabase.openDatabase(file.path, null, flags) { }.use { db ->
                db.execSQL("PRAGMA trusted_schema=OFF")
                db.execSQL("PRAGMA cell_size_check=ON")
                val columns = db.columnsOf(TABLE, stop)
                if (!columns.containsAll(REQUIRED_COLUMNS)) refuse("no table")
                NovaBackup(rows = db.readRows(columns, checkCancelled, stop), screenOrder = db.readScreenOrder(stop))
            }
        }

        private fun SQLiteDatabase.readRows(
            columns: Set<String>,
            checkCancelled: () -> Unit,
            stop: CancellationSignal,
        ): List<NovaRow> {
            fun number(name: String) = if (name.lowercase() in columns) numberIn(name) else "NULL"

            // The bytes and not the letters: length() of a text stops at a zero, and what is after it could be huge.
            fun text(
                name: String,
                maxBytes: Int,
            ) = if (name.lowercase() in columns) {
                "CASE WHEN typeof(\"$name\")='text' AND length(CAST(\"$name\" AS BLOB))<=$maxBytes THEN \"$name\" END"
            } else {
                "NULL"
            }
            val title = if ("title" in columns) "CASE WHEN typeof(title)='text' THEN substr(title,1,$MAX_NAME) END" else "NULL"
            val wanted =
                listOf(number("_id"), number("container"), number("itemType"), number("cellX"), number("cellY"), number("screen")) +
                    listOf(number("spanX"), number("spanY"), title, text("intent", MAX_INTENT_BYTES)) +
                    listOf(text("appWidgetProvider", MAX_PROVIDER_BYTES), number("profileId"), number("rank"), number("novaFlags"))
            val rows = mutableListOf<NovaRow>()
            rawQuery("SELECT ${wanted.joinToString()} FROM $TABLE LIMIT ${MAX_ROWS + 1}", null, stop).use { cursor ->
                while (cursor.moveToNext()) {
                    checkCancelled()
                    if (cursor.position == MAX_ROWS) refuse("too many rows")
                    cursor.readRow(hasId = "_id" in columns)?.let { rows += it }
                }
            }
            return rows
        }

        /** Null for a row that doesn't say what it is on, which Nova can't show either. */
        private fun Cursor.readRow(hasId: Boolean): NovaRow? =
            NovaRow(
                // Never SQLite's own rowid: the file can have a column of that name, with code in it.
                id = if (hasId) longAt(0) ?: 0 else position + 1L,
                container = longAt(1) ?: return null,
                type = longAt(2)?.toInt(),
                x = doubleAt(3) ?: Double.NaN,
                y = doubleAt(4) ?: Double.NaN,
                screen = longAt(5) ?: 0,
                spanX = doubleAt(6) ?: 1.0,
                spanY = doubleAt(7) ?: 1.0,
                title = getString(8).orEmpty(),
                target = novaTarget(getString(9).orEmpty()),
                provider = getString(10).orEmpty(),
                profile = longAt(11) ?: -1,
                rank = longAt(12) ?: 0,
                isRenamed = (longAt(13) ?: 0) and FLAG_RENAMED != 0L,
            )

        /** Older versions keep the order of the screens in a table of its own. */
        private fun SQLiteDatabase.readScreenOrder(stop: CancellationSignal): List<Long> {
            if (!columnsOf(SCREENS_TABLE, stop).containsAll(listOf("_id", "screenrank"))) return emptyList()
            val query = "SELECT ${numberIn("_id")} FROM $SCREENS_TABLE ORDER BY ${numberIn("screenRank")} LIMIT $MAX_SCREENS"
            return rawQuery(query, null, stop).use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.longAt(0) ?: -1 else null }.toList()
            }
        }

        /**
         * The columns of a real table, in lower case. None for a view or a virtual table, which can
         * run code of the file's choosing, and without the generated ones, for the same reason.
         */
        private fun SQLiteDatabase.columnsOf(
            table: String,
            stop: CancellationSignal,
        ): Set<String> {
            val real =
                rawQuery("SELECT substr(sql,1,13) FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table), stop).use {
                    it.moveToFirst() && it.getString(0).orEmpty().startsWith("CREATE TABLE ", ignoreCase = true)
                }
            if (!real) return emptySet()
            return rawQuery("PRAGMA table_info($table)", null, stop).use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(name).lowercase() else null }.toSet()
            }
        }

        private fun numberIn(name: String) = "CASE WHEN typeof(\"$name\") IN ('integer','real') THEN \"$name\" END"

        private fun Cursor.longAt(index: Int): Long? = if (isNull(index)) null else getLong(index)

        private fun Cursor.doubleAt(index: Int): Double? = if (isNull(index)) null else getDouble(index)

        private fun InputStream.readHead(): ByteArray {
            val head = ByteArray(DATABASE_HEAD.size)
            var size = 0
            while (size < head.size) {
                val count = read(head, size, head.size - size)
                if (count < 0) break
                size += count
            }
            return head.copyOf(size)
        }

        private fun InputStream.copyAfter(
            head: ByteArray,
            to: OutputStream?,
            limit: Long,
        ) {
            to?.write(head)
            var size = head.size.toLong()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = read(buffer)
                if (count < 0) return
                size += count
                if (size > limit) refuse("entry too big")
                to?.write(buffer, 0, count)
            }
        }

        /** Counts what really comes through: the sizes written in a zip can say anything. */
        private class CountedInput(
            private val input: InputStream,
            private val limit: Long,
            private val onRead: () -> Unit = {},
        ) : InputStream() {
            private var total = 0L

            override fun read(): Int = input.read().also { count(if (it < 0) 0 else 1) }

            override fun read(
                buffer: ByteArray,
                offset: Int,
                length: Int,
            ): Int = input.read(buffer, offset, length).also { count(it.coerceAtLeast(0)) }

            private fun count(bytes: Int) {
                onRead()
                total += bytes
                if (total > limit) refuse("too big")
            }

            override fun close() = input.close()
        }

        private companion object {
            const val FOLDER = "nova_import"

            const val MAX_FILE_BYTES = 64L * 1024 * 1024
            const val MAX_ENTRIES = 64
            const val MAX_DATABASE_BYTES = 64L * 1024 * 1024
            const val MAX_XML_BYTES = 4L * 1024 * 1024
            const val MAX_LAYOUT_BYTES = 1024L * 1024
            const val MAX_UNPACKED_BYTES = 96L * 1024 * 1024
            const val BUFFER_BYTES = 16 * 1024

            const val MAX_XML_DEPTH = 10
            const val MAX_GRID_TEXT = 40

            const val MAX_ROWS = 5_000
            const val MAX_SCREENS = 100
            const val MAX_NAME = 200
            const val MAX_INTENT_BYTES = 8_192
            const val MAX_PROVIDER_BYTES = 500

            val DATABASE_HEAD = "SQLite format 3\u0000".toByteArray()

            // The newest first, for a file that has more than one.
            val DATABASE_NAMES = listOf("nova.db", "launcher.db", "backup.db")
            val SETTINGS_NAMES = listOf("nova.xml", "com.teslacoilsw.launcher_preferences.xml")

            const val TABLE = "favorites"

            /** In novaFlags. The only bit seen so far, in a file from Nova 9. */
            const val FLAG_RENAMED = 2L
            const val SCREENS_TABLE = "workspaceScreens"
            val REQUIRED_COLUMNS = setOf("itemtype", "container", "cellx", "celly", "intent")

            const val KEY_GRID = "desktop_grid"
            const val KEY_ROWS = "desktop_grid_rows"
            const val KEY_COLUMNS = "desktop_grid_cols"
            const val KEY_DOCK_COLUMNS = "dock_grid_cols"
            val GRID_KEYS = setOf(KEY_GRID, KEY_ROWS, KEY_COLUMNS, KEY_DOCK_COLUMNS)
            val GRID_TEXT = Regex("""(\d{1,2})x(\d{1,2})(\s.*)?""")

            fun refuse(why: String): Nothing = throw NovaFileException(why)

            fun rankOf(
                name: String,
                names: List<String>,
            ): Int = names.indexOf(name).let { if (it < 0) names.size else it }

            /** The names are never used as paths, but a backup with one like this wasn't made by Nova. */
            fun isSafeName(name: String): Boolean =
                name.isNotBlank() && !name.startsWith('/') && name.getOrNull(1) != ':' && name.none { it == '\\' || it.code == 0 } &&
                    ".." !in name.split('/')

            fun startsWith(
                sign: Char,
                head: ByteArray,
            ): Boolean = String(head, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\r', '\n', '\t').startsWith(sign)
        }
    }
