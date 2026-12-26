package com.ailauncher.app.data.nova

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.nova.NovaBackup
import com.ailauncher.app.domain.home.nova.NovaGrid
import com.ailauncher.app.domain.home.nova.NovaPhone
import com.ailauncher.app.domain.home.nova.NovaRow
import com.ailauncher.app.domain.home.nova.NovaSkip
import com.ailauncher.app.domain.home.nova.NovaTarget
import com.ailauncher.app.domain.home.nova.planNovaImport
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream

/** The file comes from anywhere, so most of these are about files that no Nova ever wrote. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NovaBackupReaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val reader = NovaBackupReader(context)
    private val xml = "nova.xml" to NOVA_XML.toByteArray()

    @After fun `nothing is left behind`() {
        assertEquals(emptyList<File>(), File(context.cacheDir, "nova_import").listFiles().orEmpty().toList())
    }

    private fun read(file: ByteArray): NovaBackup = runBlocking { reader.read(Uri.fromFile(tmp.newFile().apply { writeBytes(file) })) }

    private fun database(vararg statements: String) = "nova.db" to databaseOf(tmp.root, *statements)

    private fun refused(
        why: String,
        vararg entries: Pair<String, ByteArray>,
    ) = refused(why, zipOf(*entries))

    private fun refused(
        why: String,
        file: ByteArray,
    ) {
        val error = assertThrows(why, NovaFileException::class.java) { read(file) }
        assertFalse("$why: ${error.message}", error.message.orEmpty().contains("secret", ignoreCase = true))
        // Coroutines wrap an exception in a copy of itself. Any other cause could quote the file.
        assertTrue(why, generateSequence(error.cause) { it.cause }.all { it is NovaFileException })
    }

    @Test fun `a backup becomes plain rows and a grid size`() {
        val insert = "INSERT INTO favorites (_id, title, intent, container, screen, cellX, cellY, spanX, spanY, itemType"
        val backup =
            read(
                zipOf(
                    "supportDetails.txt" to "Nova 8".toByteArray(),
                    database(
                        NOVA_TABLE,
                        "$insert) VALUES (7, 'Mail', '${intentOf("com.mail", ".Inbox")}', -100, 3, 1.5, 2, 1, 1, 0)",
                        "$insert, appWidgetProvider, appWidgetId, profileId, rank) " +
                            "VALUES (8, NULL, NULL, -100, 3, 0, 0, 2.5, 2, 4, 'com.mail/.Widget', 55, 10, 4)",
                    ),
                    "nova.xml" to
                        (
                            "<map><int name='desktop_grid_rows' value='4'/><int name='desktop_grid_cols' value='4'/>" +
                                "<string name='desktop_grid'>6x5 subgrid</string><int name='dock_grid_cols' value='7'/>" +
                                "<string name='other'>secret</string></map>"
                        ).toByteArray(),
                    "consent.xml" to "<map><boolean name='ads' value='true'/></map>".toByteArray(),
                ),
            )
        assertEquals(NovaGrid(columns = 5, rows = 6, dockColumns = 7), backup.grid)
        val mail = NovaRow(7, -100, 0, 1.5, 2.0, 3, title = "Mail", target = NovaTarget("com.mail", "com.mail.Inbox", isPlain = true))
        val widget = NovaRow(8, -100, 4, 0.0, 0.0, 3, 2.5, 2.0, provider = "com.mail/.Widget", profile = 10, rank = 4)
        assertEquals(listOf(mail, widget), backup.rows)
    }

    @Test fun `the old file names, few columns and the old grid numbers do too`() {
        val backup =
            read(
                zipOf(
                    "databases/launcher.db" to
                        databaseOf(
                            tmp.root,
                            "CREATE TABLE favorites (itemType INTEGER, container INTEGER, cellX INTEGER, cellY INTEGER, intent TEXT)",
                            "INSERT INTO favorites VALUES (0, -101, 2, 0, '${intentOf("a.b")}')",
                            "CREATE TABLE workspaceScreens (_id INTEGER, screenRank INTEGER)",
                            "INSERT INTO workspaceScreens VALUES (5, 1), (9, 0)",
                        ),
                    "shared_prefs/com.teslacoilsw.launcher_preferences.xml" to
                        "\uFEFF<map><int name='desktop_grid_rows' value='7'/><int name='desktop_grid_cols' value='0'/></map>".toByteArray(),
                ),
            )
        assertEquals(NovaGrid(columns = null, rows = 7), backup.grid)
        assertEquals(listOf(9L, 5L), backup.screenOrder)
        val row = backup.rows.single()
        assertEquals("a.b", row.target.packageName)
        assertEquals(listOf(-101L, 1L, -1L), listOf(row.container, row.id, row.profile))
    }

    @Test fun `without its settings a backup still opens, and the newest database wins`() {
        val old = databaseOf(tmp.root, NOVA_TABLE, homeRow(1, "old", 0, 0))
        val new = databaseOf(tmp.root, NOVA_TABLE, homeRow(1, "new", 0, 0))
        for (file in listOf(zipOf("backup.db" to old, "nova.db" to new), zipOf("nova.db" to new, "backup.db" to old))) {
            val backup = read(file)
            assertEquals(
                "new",
                backup.rows
                    .single()
                    .target.packageName,
            )
            assertEquals(NovaGrid(), backup.grid)
        }
    }

    @Test fun `a database in write-ahead mode opens without its side file`() {
        val database = databaseOf(tmp.root, NOVA_TABLE, homeRow(1, "a.b", 0, 0))
        // Where the file format says which mode it is in.
        database[18] = 2
        database[19] = 2
        assertEquals(
            "a.b",
            read(zipOf("nova.db" to database))
                .rows
                .single()
                .target.packageName,
        )
    }

    @Test fun `the extra rows of Nova 9 are neither placed nor counted as lost`() {
        val insert = "INSERT INTO favorites (_id, title, intent, container, screen, cellX, cellY, itemType, rank)"
        val file =
            zipOf(
                database(
                    NOVA_TABLE,
                    "$insert VALUES (-1, NULL, NULL, NULL, 5, NULL, NULL, -1, 38)",
                    "$insert VALUES (20, 'In the drawer', '${intentOf("d.d")}', -205, 0, 0, 0, 0, 0)",
                    "$insert VALUES (21, NULL, NULL, -100, 0, 0, 2, 2, 0)",
                    "$insert VALUES (22, 'Third', '${intentOf("c.c")}', 21, 0, 0, 1, 0, 2)",
                    "$insert VALUES (23, 'First', '${intentOf("a.a")}', 21, 0, 0, 0, 0, 0)",
                    "$insert VALUES (24, 'Second', '${intentOf("b.b")}', 21, 0, 1, 0, 0, 1)",
                ),
                "nova.xml" to NOVA_XML.replace("6x5", "6x5 subgrid").toByteArray(),
            )
        val apps = listOf("a.a", "b.b", "c.c", "d.d").map { AppInfo(it, it, null, AppCategory.UNCATEGORIZED, false, 0, 0, "$it.Main") }
        val plan = planNovaImport(read(file), NovaPhone(apps), mirror = true)
        assertEquals(emptyMap<NovaSkip, Int>(), plan.report.leftOut)
        val folder = plan.layout.items("home").single { it.content is HomeContent.Folder }
        assertEquals(4 to 2, folder.x to folder.y)
        // The order in a folder starts at its start edge in every language, so it is never turned around.
        assertEquals(listOf("a.a", "b.b", "c.c"), (folder.content as HomeContent.Folder).apps.map { it.packageName })
    }

    @Test fun `the smaller file with only the layout is read too, but no version that isn't known`() {
        val backup = read("\uFEFF {\"kind\":\"home\",\"version\":1,\"columns\":4,\"items\":[]}".toByteArray())
        assertEquals(NovaBackup(emptyList(), NovaGrid(columns = 4)), backup)
        val newer = "{\"kind\":\"home\",\"version\":2,\"items\":\"secret\"}".toByteArray()
        assertThrows(NovaVersionException::class.java) { read(newer) }
        refused("another version", newer)
        refused("another kind", "{\"kind\":\"secret\",\"version\":1}".toByteArray())
        refused("not JSON", "{secret".toByteArray())
        refused("a wrong type", "{\"kind\":\"home\",\"version\":1,\"items\":\"secret\"}".toByteArray())
        refused("very deep", ("{\"kind\":\"home\",\"version\":1,\"x\":" + "[".repeat(200_000)).toByteArray())
        refused("too big", ("{\"kind\":\"home\"" + " ".repeat(1024 * 1024)).toByteArray())
        val item = "{\"placement\":{},\"content\":{}}"
        refused("too many", "{\"kind\":\"home\",\"version\":1,\"items\":[${List(5_001) { item }.joinToString()}]}".toByteArray())
    }

    @Test fun `only a flagged title is a name the user chose`() {
        val rows = (0..3).map { homeRow(it + 1, "a.b", it, 0) }.toTypedArray()
        val file = zipOf(database(NOVA_TABLE, *rows, "UPDATE favorites SET novaFlags = _id - 1 WHERE _id > 1"))
        assertEquals(listOf(false, false, true, true), read(file).rows.map { it.isRenamed })
    }

    @Test fun `a generated column never runs, not even one named rowid`() {
        // A value that shows if it was read.
        val trap = "GENERATED ALWAYS AS (abs(-777)) VIRTUAL"
        for ((id, value) in listOf("" to "", "_id INTEGER, " to "4, ")) {
            val database =
                database(
                    "CREATE TABLE favorites (${id}itemType, container, cellX, cellY, intent, rowid $trap, title $trap)",
                    "INSERT INTO favorites VALUES (${value}0, -100, 0, 0, '${intentOf("a.b")}')",
                )
            val row = read(zipOf(database)).rows.single()
            assertEquals(if (id.isEmpty()) 1L else 4L, row.id)
            assertEquals("", row.title)
        }
    }

    @Test fun `values of the wrong type cost only themselves`() {
        val columns = "(_id, title, intent, container, screen, cellX, cellY, itemType, profileId)"
        val backup =
            read(
                zipOf(
                    database(
                        // Without types, so that anything can be put in.
                        "CREATE TABLE favorites (_id, title, intent, container, screen, cellX, cellY, itemType, profileId)",
                        "INSERT INTO favorites $columns VALUES (1, x'00ff', 5, -100, 'x', 'far', x'01', 'app', 'me')",
                        "INSERT INTO favorites $columns VALUES (2, 'no container', '', NULL, 0, 0, 0, 0, 0)",
                        "INSERT INTO favorites $columns VALUES (3, 'text container', '', '-100', 0, 0, 0, 0, 0)",
                        "INSERT INTO favorites $columns VALUES (4, '${"t".repeat(500)}', '${"i".repeat(9_000)}', -100, 0, 9e999, 0, 0, 0)",
                        "INSERT INTO favorites $columns VALUES (5, '', CAST(x'00' || zeroblob(9000) AS TEXT), -100, 0, 0, 0, 0, 0)",
                    ),
                ),
            )
        assertEquals(listOf(1L, 4L, 5L), backup.rows.map { it.id })
        val (wrong, long) = backup.rows
        assertEquals(listOf("", null, 0L, -1L), listOf(wrong.title, wrong.type, wrong.screen, wrong.profile))
        assertTrue(wrong.x.isNaN() && wrong.y.isNaN())
        assertEquals(200, long.title.length)
        assertEquals(NovaTarget(), long.target)
    }

    @Test fun `what isn't a zip with a sound database is refused`() {
        refused("no bytes", ByteArray(0))
        refused("not a zip", "secret".toByteArray())
        refused("no database", xml)
        refused("only its first bytes", "nova.db" to "SQLite format 3\u0000secret".toByteArray())
        val database = database(NOVA_TABLE, *Array(200) { homeRow(it, "secret", 0, 0) }).second
        refused("a database cut short", "nova.db" to database.copyOf(database.size / 2))
        val scrambled = database.copyOf().also { bytes -> (4_096 until bytes.size).forEach { bytes[it] = (it * 31).toByte() } }
        refused("a scrambled database", "nova.db" to scrambled)
        val whole = zipOf("nova.db" to database)
        refused("a zip cut short", whole.copyOf(whole.size / 2))
    }

    @Test fun `a zip with tricks in it is refused`() {
        val good = database(NOVA_TABLE)
        for (name in listOf("../secret", "a/../../secret", "/secret", "C:/secret", "a\\secret", " ", "nul\u0000secret")) {
            refused(name, good, name to ByteArray(1))
        }
        refused("the same name twice", good, "NOVA.db" to good.second)
        refused("too many entries", good, *Array(64) { "secret$it" to ByteArray(0) })
        val locked = zipOf(good).also { it[6] = (it[6].toInt() or 1).toByte() }
        refused("a password", locked)
    }

    @Test fun `what unpacks to too much is refused`() {
        val good = database(NOVA_TABLE)
        refused("a huge xml", good, "nova.xml" to ("<map>" + " ".repeat(5 * 1024 * 1024) + "</map>").toByteArray())
        val huge = ByteArray(65 * 1024 * 1024)
        "SQLite format 3\u0000".toByteArray().copyInto(huge)
        refused("a huge database", "nova.db" to huge)
        refused("too much in all", "a" to huge, "b" to huge)
        refused("a huge file", zipOf("a" to huge, level = 0))
    }

    @Test fun `a favorites that isn't a plain table is refused`() {
        refused("no such table", database("CREATE TABLE other (a)"))
        refused(
            "a view",
            database(
                "CREATE TABLE secret (itemType, container, cellX, cellY, intent)",
                "CREATE VIEW favorites AS SELECT * FROM secret",
            ),
        )
        refused("a virtual table", database("CREATE VIRTUAL TABLE favorites USING fts4(itemType, container, cellX, cellY, intent)"))
        refused("a column missing", database("CREATE TABLE favorites (itemType, container, cellX, cellY)"))
        val numbers = "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 5001)"
        val many = "$numbers INSERT INTO favorites (_id) SELECT i FROM n"
        refused("too many rows", database(NOVA_TABLE, many))
    }

    @Test fun `settings that aren't plain xml are refused`() {
        val good = database(NOVA_TABLE)
        for (
        bad in
        listOf(
            "<?xml version='1.0'?><!DOCTYPE map [<!ENTITY a 'secret'>]><map><string name='desktop_grid'>&a;</string></map>",
            "<!DOCTYPE map SYSTEM 'file:///secret'><map/>",
            "<map><string name='desktop_grid'>secret</int></map>",
            "<a>".repeat(50) + "</a>".repeat(50),
        )
        ) {
            refused(bad, good, "nova.xml" to bad.toByteArray())
        }
    }

    @Test fun `cancelling stops the reading`() {
        val uri = Uri.parse("content://test/backup")
        runBlocking {
            lateinit var cancel: () -> Unit
            val whole = zipOf(database(NOVA_TABLE), "more" to ByteArray(1024) { it.toByte() }).inputStream()
            val stream =
                object : InputStream() {
                    override fun read(): Int = whole.read()

                    override fun read(
                        buffer: ByteArray,
                        offset: Int,
                        length: Int,
                    ): Int = whole.read(buffer, offset, minOf(length, 100)).also { cancel() }
                }
            shadowOf(context.contentResolver).registerInputStream(uri, stream)
            val reading = async(Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) { reader.read(uri) }
            cancel = { reading.cancel() }
            assertThrows(CancellationException::class.java) { runBlocking { reading.await() } }
            reading.join()
            assertTrue(whole.available() > 0)
        }
    }
}
