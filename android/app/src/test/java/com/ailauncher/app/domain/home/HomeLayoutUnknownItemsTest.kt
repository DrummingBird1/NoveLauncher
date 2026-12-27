package com.ailauncher.app.domain.home

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** v20: a layout written by a later version must not cost the user the rest of the screen. */
class HomeLayoutUnknownItemsTest {
    private val layout =
        HomeLayout()
            .add("home", HomeContent.Block(HomeBlock.WEATHER), 5, 2)!!
            .add("home", HomeContent.App(AppRef("com.example.a")))!!
            .add(HomeLayout.DOCK, HomeContent.App(AppRef("com.example.b")))!!

    @Test fun `an unknown block is left out and the rest stays, in pages and in the dock`() {
        val json = Json.encodeToString(HomeLayout.serializer(), layout)
        val unknown = """{"id":50,"x":4,"y":0,"content":{"type":"block","block":"LATER"}}"""
        val changed = json.replace("\"home\":[", "\"home\":[$unknown,").replace("\"dock\":[", "\"dock\":[$unknown,")
        assertEquals(2, changed.split("LATER").size - 1)
        assertEquals(layout, Json.decodeFromString(HomeLayout.serializer(), changed))
    }

    private val clock = HomeContent.Block(HomeBlock.CLOCK)
    private val widget = HomeContent.Widget(5, "p/w")
    private val unknown = """{"type":"block","block":"LATER"}"""

    private fun read(item: String) =
        Json
            .decodeFromString(HomeLayout.serializer(), """{"pages":{"home":[$item]}}""")
            .sanitized()
            .items("home")

    @Test fun `an unknown card in a stack costs only itself, also as the first`() {
        val known = """{"type":"widget","widgetId":5,"provider":"p/w"},{"type":"block","block":"CLOCK"}"""
        val whole = HomeItem(1, 0, 0, 2, 2, widget, listOf(clock))
        val place = """"id":1,"x":0,"y":0,"spanX":2,"spanY":2"""
        val first = """{"type":"widget","widgetId":5,"provider":"p/w"}"""
        assertEquals(listOf(whole), read("""{$place,"content":$first,"stacked":[$unknown,{"type":"block","block":"CLOCK"}]}"""))
        assertEquals(listOf(whole), read("""{$place,"content":$unknown,"stacked":[$known]}"""))
        assertEquals(listOf(whole), read("""{$place,"content":$unknown,"stacked":[{"type":"new"},$known]}"""))
        assertEquals(emptyList<Any>(), read("""{$place,"content":$unknown,"stacked":[$unknown]}"""))
        assertEquals(
            "one left",
            listOf(HomeItem(1, 0, 0, 2, 2, widget)),
            read("""{$place,"content":$first,"stacked":[$unknown],"autoChange":true}"""),
        )
    }

    @Test fun `only a stack writes the fields of one`() {
        val json = Json { encodeDefaults = true }
        val plain = json.encodeToString(HomeLayout.serializer(), layout)
        assertEquals(false, "stacked" in plain || "autoChange" in plain)
        val stacked = layout.addToStack(1, clock)!!.setAutoChange(1, true)!!
        assertEquals(stacked, json.decodeFromString(HomeLayout.serializer(), json.encodeToString(HomeLayout.serializer(), stacked)))
    }

    @Test fun `a new block survives a round trip`() {
        val json = Json.encodeToString(HomeLayout.serializer(), layout)
        assertEquals(layout, Json.decodeFromString(HomeLayout.serializer(), json))
    }
}
