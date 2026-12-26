package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.RankedApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTemplatesTest {
    private val home = LauncherPage.HOME.id

    // Rows that suit a 360 x 640, a 360 x 800 and a 412 x 915 dp phone (see homeRowsFor).
    private val phones = listOf(5, 7, 8)

    private fun app(
        name: String,
        category: AppCategory,
        profile: AppProfile = AppProfile.PERSONAL,
    ) = RankedApp(
        AppInfo(name, name, null, category, false, 0, 0, "$name.Main", profile, if (profile == AppProfile.PERSONAL) 0 else 10),
        0f,
        0,
        0,
        0,
        category,
    )

    /** Two to four apps of every kind, as on a phone in use. */
    private val fullPhone =
        listOf("dialer", "sms", "browser", "camera", "mail", "calendar", "gallery").map { app("role.$it", AppCategory.SYSTEM) } +
            AppCategory.entries.flatMap { category -> (1..4).map { app("$category.$it".lowercase(), category) } }

    private val roles =
        mapOf(
            AppRole.PHONE to setOf("role.dialer"),
            AppRole.MESSAGES to setOf("role.sms"),
            AppRole.BROWSER to setOf("role.browser"),
            AppRole.CAMERA to setOf("role.camera"),
            AppRole.MAIL to setOf("role.mail"),
            AppRole.CALENDAR to setOf("role.calendar"),
            AppRole.PHOTOS to setOf("role.gallery"),
        )

    private fun build(
        template: HomeTemplate,
        rows: Int,
        apps: List<RankedApp> = fullPhone,
        excluded: Set<String> = emptySet(),
        from: HomeLayout = HomeLayout(rows = rows),
    ) = from.withTemplate(template, templateApps(apps, roles, excluded)) { it.name }

    private fun HomeLayout.apps() = appsOnHome().map { it.packageName }

    private fun HomeLayout.blocks() = items(home).mapNotNull { (it.content as? HomeContent.Block)?.block }

    /** Cells of [zone] that hold something, by row. */
    private fun HomeLayout.filled(zone: String): Map<Int, Int> =
        items(zone)
            .flatMap { item -> (item.y until item.y + item.spanY).map { it to item.spanX } }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.sum() }

    @Test fun `every row in use is full, on every phone, whatever is installed`() {
        val amounts = listOf(0, 1, 2, 3, 5, 8, 13, fullPhone.size)
        for (template in HomeTemplate.entries) {
            for (rows in 4..12) {
                for (amount in amounts) {
                    val layout = build(template, rows, fullPhone.take(amount))
                    val name = "$template rows=$rows apps=$amount"
                    assertEquals(name, layout, layout.sanitized())
                    val iconRows =
                        layout
                            .items(home)
                            .filter { it.content !is HomeContent.Block }
                            .map { it.y }
                            .distinct()
                    layout.filled(home).filterValues { it < layout.columns }.keys.forEach { row ->
                        // Only when the phone has nothing left to put there.
                        assertEquals("$name row=$row", listOf(row), iconRows)
                        assertEquals("$name row=$row", amount, layout.apps().size)
                    }
                    assertEquals("$name dock", minOf(amount, layout.columns), layout.dock.size)
                    assertEquals("$name twice", layout.apps().distinct(), layout.apps())
                }
            }
        }
    }

    @Test fun `at most one gap, just above the last band`() {
        for (template in HomeTemplate.entries) {
            for (rows in 4..12) {
                val used = build(template, rows).filled(home).keys.sorted()
                assertEquals("$template rows=$rows starts at the top", 0, used.first())
                assertEquals("$template rows=$rows ends at the bottom", rows - 1, used.last())
                assertTrue("$template rows=$rows $used", used.zipWithNext().count { (a, b) -> b != a + 1 } <= 1)
            }
        }
    }

    @Test fun `no gap at all on a common phone except in the calm one`() {
        for (template in HomeTemplate.entries - HomeTemplate.CALM) {
            for (rows in phones) {
                assertEquals("$template rows=$rows", (0 until rows).toSet(), build(template, rows).filled(home).keys)
            }
        }
    }

    @Test fun `each one has its own character`() {
        assertEquals(listOf(HomeBlock.CLOCK, HomeBlock.SEARCH), build(HomeTemplate.CALM, 7).blocks())
        assertTrue(build(HomeTemplate.CALM, 7).items(home).all { it.content is HomeContent.Block })
        assertTrue(HomeBlock.AGENDA in build(HomeTemplate.WORK, 7).blocks())
        assertTrue(build(HomeTemplate.WORK, 7).apps().contains("work.1"))
        assertTrue(build(HomeTemplate.FAMILY, 7).blocks().containsAll(listOf(HomeBlock.WEATHER, HomeBlock.AGENDA)))
        assertTrue(
            build(HomeTemplate.EVERYTHING, 8)
                .blocks()
                .containsAll(listOf(HomeBlock.WEATHER, HomeBlock.BATTERY, HomeBlock.MUSIC, HomeBlock.SUGGESTIONS)),
        )
        assertTrue(build(HomeTemplate.EVERYTHING, 7).items(home).count { it.content is HomeContent.Folder } >= 3)
    }

    @Test fun `there is always a way to the menu`() {
        // The search block's button, which every template keeps even on the shortest grid.
        for (template in HomeTemplate.entries) {
            for (rows in 4..12) {
                assertTrue("$template rows=$rows", HomeBlock.SEARCH in build(template, rows).blocks())
            }
        }
    }

    @Test fun `the dock holds the everyday apps, and others take the place of missing ones`() {
        assertEquals(
            listOf("role.dialer", "role.sms", "role.browser", "role.camera"),
            build(HomeTemplate.CALM, 7).dock.map { (it.content as HomeContent.App).app.packageName },
        )
        val noCamera = fullPhone.filter { it.app.packageName != "role.camera" }
        val dock = build(HomeTemplate.CALM, 7, noCamera).dock.map { (it.content as HomeContent.App).app.packageName }
        assertEquals(4, dock.size)
        assertEquals(listOf("role.dialer", "role.sms", "role.browser"), dock.take(3))
    }

    @Test fun `with no default app the most used of the candidates gets the job`() {
        val two = mapOf(AppRole.BROWSER to setOf("tools.b", "tools.a"))
        val apps = listOf(app("tools.a", AppCategory.UTILITIES), app("tools.b", AppCategory.UTILITIES))
        assertEquals("tools.a", templateApps(apps, two, emptySet()).roles[AppRole.BROWSER]?.packageName)
    }

    @Test fun `hidden, locked and private apps and other profiles never appear`() {
        val excluded = setOf("role.dialer", "work.1", "social.2", "games.3")
        val others =
            listOf(app("space.secret", AppCategory.SOCIAL, AppProfile.PRIVATE), app("office.mail", AppCategory.WORK, AppProfile.WORK))
        for (template in HomeTemplate.entries) {
            for (rows in phones) {
                val apps = build(template, rows, others + fullPhone, excluded).apps()
                assertTrue(apps.isNotEmpty())
                assertFalse("$template", apps.any { it in excluded || it == "space.secret" || it == "office.mail" })
            }
        }
    }

    @Test fun `the user's other pages stay as they are`() {
        val widget = HomeContent.Widget(7, "p/w")
        val before =
            HomeLayout(columns = 5, rows = 7)
                .add(home, HomeContent.App(AppRef("old")))!!
                .add("custom_1", widget, 4, 2)!!
        val after = build(HomeTemplate.FAMILY, 7, from = before)
        assertEquals(4, after.columns)
        assertEquals(listOf(widget), after.items("custom_1").map { it.content })
        assertFalse("old" in after.apps())
    }

    @Test fun `a page that needs the wider grid keeps it`() {
        val full = (0 until 35).fold(HomeLayout(columns = 5, rows = 7)) { l, i -> l.add("custom_1", HomeContent.App(AppRef("a$i")))!! }
        val after = build(HomeTemplate.CALM, 7, from = full)
        assertEquals(5, after.columns)
        assertEquals(35, after.items("custom_1").size)
        assertEquals(5, after.dock.size)
    }

    @Test fun `a full row on another page keeps its last icon in place`() {
        val row =
            (0 until 5).fold(HomeLayout(columns = 5, rows = 7)) { l, i ->
                l.add(
                    "custom_1",
                    HomeContent.App(AppRef("a$i")),
                    at =
                        i to 6,
                )!!
            }
        for (template in HomeTemplate.entries) {
            val after = build(template, 7, from = row)
            assertEquals("$template", row.items("custom_1"), after.items("custom_1"))
            assertEquals("$template", after, after.sanitized())
        }
    }

    @Test fun `bands give way by importance and grow by it`() {
        val bands = listOf(Band(1, 2..3, HomeBlock.CLOCK), Band(3, 1..2, HomeBlock.WEATHER), Band(2, 1..1, HomeBlock.SEARCH))
        assertEquals(listOf(2, 0, 0), fitBands(bands, 2))
        assertEquals(listOf(2, 0, 1), fitBands(bands, 3))
        assertEquals(listOf(2, 1, 1), fitBands(bands, 4))
        assertEquals(listOf(3, 1, 1), fitBands(bands, 5))
        assertEquals(listOf(3, 2, 1), fitBands(bands, 9))
    }

    @Test fun `kept screens are newest first, without repeats, and not without end`() {
        val screens = (0 until 12).map { HomeLayout(nextId = it.toLong()) }
        val kept = screens.foldIndexed(emptyList<KeptHome>()) { i, list, layout -> list.keeping(layout, i.toLong()) }
        assertEquals(10, kept.size)
        assertEquals(screens.last(), kept.first().layout)
        val again = kept.keeping(screens[5], 99)
        assertEquals(10, again.size)
        assertEquals(KeptHome(99, screens[5]), again.first())
        assertNotNull(again.singleOrNull { it.layout == screens[5] })
    }
}
