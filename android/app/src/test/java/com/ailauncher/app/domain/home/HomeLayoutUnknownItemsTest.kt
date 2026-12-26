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

    @Test fun `a new block survives a round trip`() {
        val json = Json.encodeToString(HomeLayout.serializer(), layout)
        assertEquals(layout, Json.decodeFromString(HomeLayout.serializer(), json))
    }
}
