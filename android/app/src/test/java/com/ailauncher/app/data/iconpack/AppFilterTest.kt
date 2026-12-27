package com.ailauncher.app.data.iconpack

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParserFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AppFilterTest {
    private val calendar = "ComponentInfo{cal/cal.Main}"

    private fun parser(xml: String) = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(xml.reader()) }

    @Test fun `a calendar gets the icon of the day, then the pack's ordinary one`() {
        val filter =
            parseAppFilter(
                parser(
                    """<resources>
                        <item component="$calendar" drawable="calendar"/>
                        <item component="ComponentInfo{mail/mail.Main}" drawable="mail"/>
                        <calendar component="$calendar" prefix="calendar_"/>
                        <item component="no drawable"/>
                    </resources>""",
                ),
            )
        assertEquals(listOf("calendar_7", "calendar"), filter.namesFor(calendar, 7))
        assertEquals(listOf("calendar_31", "calendar"), filter.namesFor(calendar, 31))
        assertEquals("without the date switched on", listOf("calendar"), filter.namesFor(calendar, null))
        assertEquals(listOf("mail"), filter.namesFor("ComponentInfo{mail/mail.Main}", 7))
        assertEquals(emptyList<String>(), filter.namesFor("ComponentInfo{other/Main}", 7))
    }

    @Test fun `a file that breaks halfway keeps what came before`() {
        val filter = parseAppFilter(parser("""<resources><item component="a" drawable="b"/><item compon"""))
        assertEquals(mapOf("a" to "b"), filter.icons)
    }

    @Test fun `the icons to choose from are listed once each, in the pack's order`() {
        val xml = """<resources><category title="All"/><item drawable="z"/><item drawable="a"/><item drawable="z"/></resources>"""
        assertEquals(listOf("z", "a"), parseIconNames(parser(xml)))
    }
}
