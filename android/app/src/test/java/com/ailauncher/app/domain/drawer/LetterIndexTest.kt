package com.ailauncher.app.domain.drawer

import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.RankedApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.Character.UnicodeScript

class LetterIndexTest {
    private fun app(
        label: String,
        installed: Long = 0,
    ) = RankedApp(
        app = AppInfo(label, label, null, AppCategory.UTILITIES, isSystemApp = false, installTime = installed, lastUpdateTime = 0),
        weightScore = 0f,
        usageMinutesToday = 0,
        launchCountToday = 0,
        lastUsedTimestamp = 0,
        smartFolder = AppCategory.UTILITIES,
    )

    private fun byName(
        vararg labels: String,
        first: UnicodeScript = UnicodeScript.LATIN,
    ) = drawerList(labels.map { app(it) }, DrawerSort.NAME, first)

    private fun DrawerList.labels() = apps.map { it.app.label }

    private fun DrawerList.letters() = sections.joinToString("") { it.letter }

    @Test fun `by use keeps the launcher's order and has no letters`() {
        val apps = listOf(app("Zoom"), app("Any"), app("בנק"))

        assertEquals(DrawerList(apps), drawerList(apps, DrawerSort.USE, UnicodeScript.LATIN))
    }

    @Test fun `by install date the newest is first and the rest keep their order`() {
        val apps = listOf(app("Factory", 1), app("Old", 5), app("Other factory", 1), app("New", 9))

        val list = drawerList(apps, DrawerSort.INSTALLED, UnicodeScript.LATIN)

        assertEquals(listOf("New", "Old", "Factory", "Other factory"), list.labels())
        assertTrue(list.sections.isEmpty())
    }

    @Test fun `Hebrew and Latin names share one list, the launcher's language first`() {
        val labels = arrayOf("Waze", "וואלה", "Bit", "אגד", "bank", "בנק", "1Password")

        val hebrew = byName(*labels, first = scriptOf("he"))
        assertEquals(listOf("אגד", "בנק", "וואלה", "bank", "Bit", "Waze", "1Password"), hebrew.labels())
        assertEquals("אבוBW#", hebrew.letters())

        val english = byName(*labels, first = scriptOf("en"))
        assertEquals(listOf("bank", "Bit", "Waze", "אגד", "בנק", "וואלה", "1Password"), english.labels())
        assertEquals("BWאבו#", english.letters())
    }

    @Test fun `Russian and Arabic names get their own letters`() {
        assertEquals("ЯBא", byName("Bit", "Яндекс", "אגד", first = scriptOf("ru")).letters())
        assertEquals("امB", byName("مصر", "Bit", "أخبار", "إذاعة", first = scriptOf("ar")).letters())
    }

    @Test fun `every section starts at the first app with its letter`() {
        val list = byName("Maps", "Bit", "Bank", "Mail", "אגד", "Music")

        assertEquals(listOf(LetterSection("B", 0), LetterSection("M", 2), LetterSection("א", 5)), list.sections)
        list.sections.forEach { assertEquals(it.letter, list.labels()[it.start].take(1)) }
    }

    @Test fun `accents, case, vowel points and direction marks do not split a letter`() {
        val list = byName("Étoile", "echo", "Edge", "\u200Fבית", "בַּנק", "\u202Bביט")

        assertEquals("Eב", list.letters())
        assertEquals(listOf("echo", "Edge", "Étoile"), list.labels().take(3))
    }

    @Test fun `digits, symbols, emoji and empty names all go under one sign at the end`() {
        val list = byName("7-Zip", "", "🎵", "Any", "+972")

        assertEquals("A#", list.letters())
        assertEquals("Any", list.labels().first())
    }

    @Test fun `no letter ever appears twice`() {
        val list = byName("Iz", "ızgara", "ß", "ss", "Ω", "ω", "微信", "카카오", "微博")

        assertEquals(list.sections.size, list.sections.distinctBy { it.letter }.size)
        assertEquals(list.sections.sortedBy { it.start }, list.sections)
        list.apps.indices.forEach { i -> assertTrue(list.sections[list.sections.sectionAt(i)].start <= i) }
    }

    @Test fun `the section of a place in the list`() {
        val sections = listOf(LetterSection("A", 0), LetterSection("B", 4), LetterSection("C", 5))

        assertEquals(listOf(0, 0, 1, 2, 2), listOf(-1, 3, 4, 5, 40).map { sections.sectionAt(it) })
    }

    @Test fun `a finger past the ends of the strip stays on the last letter there`() {
        assertEquals(listOf(0, 0, 1, 2, 2, 2), listOf(-50f, 99f, 100f, 299f, 300f, 900f).map { letterAt(it, 300f, 3) })
    }

    @Test fun `letters that do not fit are grouped, however many there are`() {
        assertEquals(1, lettersPerLabel(count = 20, height = 600f, least = 14f))
        assertEquals(2, lettersPerLabel(count = 49, height = 600f, least = 14f))
        assertEquals(4, lettersPerLabel(count = 49, height = 180f, least = 14f))
        assertEquals(49, lettersPerLabel(count = 49, height = 1f, least = 14f))
    }
}
