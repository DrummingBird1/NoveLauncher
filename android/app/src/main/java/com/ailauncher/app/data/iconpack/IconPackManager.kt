package com.ailauncher.app.data.iconpack

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * v6 feature #4: Icon pack support (Nova/Lawnchair/ADW compatible).
 * Reads appfilter.xml from installed icon packs and maps component names to icon resources.
 */
data class IconPackInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
)

@javax.inject.Singleton
class IconPackManager
    @javax.inject.Inject
    constructor(
        @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
    ) {
        private val filters = ConcurrentHashMap<String, AppFilter>()
        private val drawnFrom = ConcurrentHashMap.newKeySet<String>()

        /**
         * Find all installed launcher icon packs via common intent filters.
         */
        fun getAvailableIconPacks(): List<IconPackInfo> {
            val pm = context.packageManager
            val intents =
                listOf(
                    "org.adw.launcher.THEMES",
                    "com.gau.go.launcherex.theme",
                    "com.anddoes.launcher.THEME",
                    "com.novalauncher.THEME",
                    "ch.deletescape.lawnchair.ICONPACK",
                )
            val found = mutableMapOf<String, IconPackInfo>()
            intents.forEach { action ->
                try {
                    val intent = Intent(action)
                    pm.queryIntentActivities(intent, PackageManager.GET_META_DATA).forEach { ri ->
                        val pkg = ri.activityInfo?.packageName ?: return@forEach
                        if (pkg !in found) {
                            val label = ri.loadLabel(pm).toString()
                            val icon = ri.loadIcon(pm)
                            found[pkg] = IconPackInfo(pkg, label, icon)
                        }
                    }
                } catch (_: Exception) {
                }
            }
            return found.values.sortedBy { it.label }
        }

        /** The pack's appfilter.xml, read once; empty when the pack is missing or has none. */
        private fun filterOf(pack: String): AppFilter =
            filters.computeIfAbsent(pack) { readXml(pack, "appfilter", ::parseAppFilter) ?: AppFilter() }

        /**
         * The icon [pack] has for [component], with its name, or null if it has none. With a [day]
         * (v20), a calendar the pack drew for every day of the month gets that day's icon.
         */
        fun iconFor(
            pack: String,
            component: ComponentName,
            day: Int? = null,
        ): Pair<String, Drawable>? =
            filterOf(pack)
                .namesFor("ComponentInfo{${component.packageName}/${component.className}}", day)
                .firstNotNullOfOrNull { name -> drawable(pack, name)?.let { name to it } }

        /** v20: one icon of a pack by its name; null once the pack is uninstalled or no longer has it. */
        fun drawable(
            pack: String,
            name: String,
        ): Drawable? =
            try {
                drawnFrom += pack
                val packContext = context.createPackageContext(pack, Context.CONTEXT_IGNORE_SECURITY)
                val id = packContext.resources.getIdentifier(name, "drawable", pack)
                if (id != 0) packContext.resources.getDrawable(id, packContext.theme) else null
            } catch (_: Exception) {
                null
            }

        /** v20: every icon of [pack] that can be chosen by hand: its own list, or else whatever it has for apps. */
        fun iconNames(pack: String): List<String> =
            readXml(pack, "drawable", ::parseIconNames).orEmpty().ifEmpty {
                filterOf(pack)
                    .icons.values
                    .distinct()
                    .sorted()
            }

        private fun <T> readXml(
            pack: String,
            name: String,
            parse: (XmlPullParser) -> T,
        ): T? =
            try {
                val packContext = context.createPackageContext(pack, Context.CONTEXT_IGNORE_SECURITY)
                val id = packContext.resources.getIdentifier(name, "xml", pack)
                if (id != 0) {
                    packContext.resources.getXml(id).use(parse)
                } else {
                    packContext.assets.open("$name.xml").use { file ->
                        parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(file, "UTF-8") })
                    }
                }
            } catch (_: Exception) {
                null
            }

        /** v20: [pack] was installed, updated or removed. True if any icon was looked for in it. */
        fun forget(pack: String): Boolean {
            filters.remove(pack)
            return drawnFrom.remove(pack)
        }

        fun clearCache() {
            filters.clear()
        }
    }
