package com.ailauncher.app.domain.home

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenCopyTest {
    private fun app(n: Int) = HomeContent.App(AppRef("app$n"))

    private fun HomeLayout.apps(
        zone: String,
        count: Int,
    ) = (0 until count).fold(this) { layout, n -> layout.add(zone, app(n))!! }

    private val default =
        HomeLayout()
            .add("home", HomeContent.Block(HomeBlock.CLOCK), 5, 2)!!
            .add("home", HomeContent.Block(HomeBlock.SEARCH), 5, 1)!!
            .add("home", HomeContent.Block(HomeBlock.SUGGESTIONS), 5, 2)!!
            .apps("home", 10)

    /** A letter for each cell: blocks C, S and R, widgets W and the apps a, b, c. */
    private fun HomeLayout.drawn(zone: String = "home"): String =
        List(rowsIn(zone)) { y ->
            List(columns) { x ->
                val item = items(zone).firstOrNull { x in it.x until it.x + it.spanX && y in it.y until it.y + it.spanY }
                when (val content = item?.content) {
                    null -> {
                        '.'
                    }

                    is HomeContent.App -> {
                        'a' +
                            content.app.packageName
                                .removePrefix("app")
                                .toInt()
                    }

                    is HomeContent.Block -> {
                        mapOf(HomeBlock.CLOCK to 'C', HomeBlock.SEARCH to 'S').getOrDefault(content.block, 'R')
                    }

                    else -> {
                        'W'
                    }
                }
            }.joinToString("")
        }.joinToString("\n")

    @Test fun `the rows that fit follow the shorter side`() =
        assertEquals(
            listOf(4, 5, 6, 8, 10, 12, 12, 4),
            listOf(360, 411, 480, 600, 701, 800, 2000, 100).map(::rowsThatFit),
        )

    @Test fun `the default home fits a phone on its side`() {
        assertEquals("CCCCCRRR\nCCCCCRRR\nSSSSSabc\ndefghij.", default.copyForScreen(4).drawn())
        assertEquals("CCCCCabc\nCCCCCdef\nSSSSSghi\nRRRRRj..\nRRRRR...", default.copyForScreen(5).drawn())
    }

    @Test fun `an unfolded screen stretches full-width blocks and moves the rest to the middle`() {
        val copy = default.copyForScreen(10)
        assertEquals("CCCCCCCC\nCCCCCCCC\nSSSSSSSS\nRRRRRRRR\nRRRRRRRR\n.abcde..\n.fghij..", copy.drawn())
        assertEquals("as wide already", copy, copy.copyForScreen(10))
    }

    @Test fun `a full page keeps all its icons in fewer rows`() {
        val copy = HomeLayout().apps("home", 35).copyForScreen(4)
        assertEquals(8 to 5, copy.columns to copy.rows)
        assertEquals(35, copy.items("home").size)
    }

    @Test fun `what fits in no fewer rows keeps its rows`() {
        val tall = HomeLayout().add("home", HomeContent.Widget(1), 5, 7)!!
        assertEquals(List(7) { ".WWWWW.." }.joinToString("\n"), tall.copyForScreen(4).drawn())
    }

    @Test fun `widgets keep their size, also at the front or the back of a stack`() {
        for (stack in listOf(
            HomeLayout().add("home", HomeContent.Widget(1), 5, 2)!!.addToStack(1, HomeContent.Block(HomeBlock.MUSIC))!!,
            HomeLayout().add("home", HomeContent.Block(HomeBlock.MUSIC), 5, 2)!!.addToStack(1, HomeContent.Widget(1))!!,
        )) {
            listOf(4, 10).forEach {
                assertEquals(
                    5 to 2,
                    stack
                        .copyForScreen(it)
                        .items("home")
                        .single()
                        .let { i -> i.spanX to i.spanY },
                )
            }
        }
        val cards =
            HomeLayout()
                .add(
                    "home",
                    HomeContent.Block(HomeBlock.MUSIC),
                    5,
                    2,
                )!!
                .addToStack(1, HomeContent.Block(HomeBlock.WEATHER))!!
        assertEquals(
            8,
            cards
                .copyForScreen(10)
                .items("home")
                .single()
                .spanX,
        )
    }

    @Test fun `every page of the dock becomes a centred row of its own`() {
        val layout =
            HomeLayout()
                .apps(HomeLayout.DOCK, 7)
                .add(dockZone(1), HomeContent.Widget(1), 2, 2)!!
                .apps(dockZone(1), 3)
                .apps(dockZone(2), 9)
        val copy = layout.copyForScreen(5)
        assertEquals("abcdefg.\n........", copy.drawn(HomeLayout.DOCK))
        assertEquals(".WWabc..\n.WW.....", copy.drawn(dockZone(1)))
        assertEquals("abcdefgh\n...i....", copy.drawn(dockZone(2)))
    }

    @Test fun `a dock page too wide for one row stays as it was arranged`() {
        val layout = HomeLayout().add(HomeLayout.DOCK, HomeContent.Block(HomeBlock.SEARCH), 5, 1)!!.apps(HomeLayout.DOCK, 5)
        assertEquals(".SSSSS..\n.abcde..", layout.copyForScreen(5).drawn(HomeLayout.DOCK))
    }
}
