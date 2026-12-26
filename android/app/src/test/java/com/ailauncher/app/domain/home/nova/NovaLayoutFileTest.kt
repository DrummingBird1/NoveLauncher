package com.ailauncher.app.domain.home.nova

import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** The layout file of Nova 9, made up here in the shape of a real one. */
class NovaLayoutFileTest {
    private fun app(
        name: String,
        profile: String = "personal",
    ) = """{"component":"$name/$name.Main","profile":"$profile"}"""

    private fun item(
        placement: String,
        content: String,
    ) = """{"placement":{$placement},"content":{$content}}"""

    private fun desktop(
        page: Int,
        x: Int,
        y: Int,
    ) = """"kind":"desktop","page":$page,"x":$x,"y":$y"""

    @Test fun `apps, folders, pages and the dock land where they were`() {
        val items =
            listOf(
                item(desktop(0, 8, 0), """"kind":"app","app":${app("a")}"""),
                item(desktop(0, 4, 4), """"kind":"folder","title":"","apps":[${app("b")},${app("c")}]"""),
                item(desktop(1, 6, 2), """"kind":"app","app":${app("d")}"""),
                item(desktop(1, 0, 2), """"kind":"app","app":${app("d", "work")}"""),
                item(desktop(1, 0, 0), """"kind":"something new""""),
                item(""""kind":"dock","page":0,"column":4""", """"kind":"app","app":${app("e")}"""),
            )
        val text =
            """{"kind":"home","version":1,"columns":5,"rows":6,"subgrid":true,"pageCount":2,"dockColumns":5,""" +
                """"items":${items.joinToString(",", "[", "]")}}"""
        val phone =
            NovaPhone(
                ('a'..'e').map { AppInfo("$it", "$it", null, AppCategory.UNCATEGORIZED, false, 0, 0, "$it.Main") },
                folderName = "Folder",
            )
        val plan = planNovaImport((readNovaLayoutFile(text) as NovaLayoutFile.Read).backup, phone, mirror = true)

        fun places(zone: String) =
            plan.layout
                .items(zone)
                .filter { it.content !is HomeContent.Block }
                .associate { item ->
                    val name =
                        when (val content = item.content) {
                            is HomeContent.App -> content.app.packageName
                            is HomeContent.Folder -> content.name + content.apps.joinToString("") { it.packageName }
                            else -> "?"
                        }
                    name to (item.x to item.y)
                }
        assertEquals(5 to 6, plan.layout.columns to plan.layout.rows)
        assertEquals(mapOf("a" to (0 to 0), "Folderbc" to (2 to 2)), places("home"))
        assertEquals(mapOf("d" to (1 to 1)), places("home-2"))
        assertEquals(
            "e",
            (
                plan.layout.dock
                    .single()
                    .content as HomeContent.App
            ).app.packageName,
        )
        assertEquals(
            0,
            plan.layout.dock
                .single()
                .x,
        )
        assertEquals(mapOf(NovaSkip.OTHER_PROFILE to 1, NovaSkip.UNKNOWN to 1), plan.report.leftOut)
        assertEquals(0, plan.report.moved)
    }
}
