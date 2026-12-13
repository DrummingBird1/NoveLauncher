package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.AppCategory

/*
 * v11: a first set of folders for the user to edit. A table of well-known packages decides
 * first, since Android's own categories miss banking, transport, smart home and security
 * apps; the category is the fallback.
 */

/** The folders that can be proposed, in the order they are offered. */
enum class FolderGroup {
    COMMUNICATION,
    MONEY,
    TRANSPORT,
    SECURITY,
    SMART_HOME,
    HEALTH,
    SHOPPING,
    ENTERTAINMENT,
    GAMES,
    AI_CREATIVE,
    WORK,
    TOOLS,
}

data class SuggestionCandidate(
    val app: AppRef,
    val category: AppCategory,
)

data class SuggestedFolder(
    val group: FolderGroup,
    val apps: List<AppRef>,
)

// A key ending with a dot is a package prefix, any other is a whole package or a prefix of
// its sub-packages.
private val KNOWN_PACKAGES: Map<FolderGroup, List<String>> =
    mapOf(
        FolderGroup.COMMUNICATION to
            listOf(
                "com.whatsapp",
                "org.telegram",
                "com.facebook.orca",
                "com.discord",
                "com.Slack",
                "com.google.android.gm",
                "com.google.android.apps.messaging",
                "com.google.android.dialer",
                "com.google.android.contacts",
                "com.samsung.android.messaging",
                "com.samsung.android.dialer",
                "com.microsoft.office.outlook",
                "org.thoughtcrime.securesms",
            ),
        FolderGroup.MONEY to
            listOf(
                "com.bnhp.",
                "com.payboxapp",
                "com.ideomobile.",
                "com.leumi.",
                "com.paypal.android",
                "com.google.android.apps.walletnfcrel",
                "com.samsung.android.spay",
                "com.binance.",
                "com.revolut.revolut",
            ),
        FolderGroup.TRANSPORT to
            listOf(
                "com.waze",
                "com.tranzmate",
                "com.gettaxi.android",
                "com.ubercab",
                "com.unicell.pangoandroid",
                "com.google.android.apps.maps",
            ),
        FolderGroup.SECURITY to
            listOf(
                "com.google.android.apps.authenticator2",
                "com.azure.authenticator",
                "com.authy.authy",
                "com.x8bit.bitwarden",
                "com.lastpass.",
                "com.agilebits.onepassword",
                "com.nordvpn.",
                "com.expressvpn.",
                "ch.protonvpn.",
            ),
        FolderGroup.SMART_HOME to
            listOf(
                "com.google.android.apps.chromecast.app",
                "com.samsung.android.oneconnect",
                "com.tuya.",
                "com.xiaomi.smarthome",
                "com.amazon.dee.app",
                "com.tplink.",
                "com.ewelink.",
            ),
        FolderGroup.AI_CREATIVE to
            listOf(
                "com.openai.chatgpt",
                "com.anthropic.claude",
                "com.google.android.apps.bard",
                "com.microsoft.copilot",
                "ai.perplexity.app.android",
                "com.canva.editor",
                "com.adobe.",
            ),
    )

// Looked for anywhere in the package name, after the table.
private val KEYWORDS: Map<FolderGroup, List<String>> =
    mapOf(
        FolderGroup.SECURITY to listOf("authenticator", "password", "vpn", "antivirus"),
        FolderGroup.MONEY to listOf("bank", "wallet"),
        FolderGroup.SMART_HOME to listOf("smarthome", "smartlife"),
        FolderGroup.TRANSPORT to listOf("taxi", "parking", "transit"),
    )

private fun matches(
    packageName: String,
    key: String,
): Boolean =
    if (key.endsWith(".")) {
        packageName.startsWith(key)
    } else {
        packageName == key || packageName.startsWith("$key.")
    }

/** The folder an app belongs in, or null when there is no good guess. */
fun folderGroupOf(
    packageName: String,
    category: AppCategory,
): FolderGroup? =
    KNOWN_PACKAGES.entries.firstOrNull { entry -> entry.value.any { matches(packageName, it) } }?.key
        ?: KEYWORDS.entries.firstOrNull { entry -> entry.value.any { packageName.contains(it, ignoreCase = true) } }?.key
        ?: when (category) {
            AppCategory.SOCIAL -> FolderGroup.COMMUNICATION
            AppCategory.WORK -> FolderGroup.WORK
            AppCategory.ENTERTAINMENT -> FolderGroup.ENTERTAINMENT
            AppCategory.GAMES -> FolderGroup.GAMES
            AppCategory.UTILITIES -> FolderGroup.TOOLS
            AppCategory.HEALTH -> FolderGroup.HEALTH
            AppCategory.SHOPPING -> FolderGroup.SHOPPING
            AppCategory.PHOTOGRAPHY -> FolderGroup.AI_CREATIVE
            AppCategory.EDUCATION, AppCategory.SYSTEM, AppCategory.UNCATEGORIZED -> null
        }

/** Every app that already has a place, on a page, in the dock or inside a folder. */
fun HomeLayout.appsOnHome(): Set<AppRef> =
    zones
        .flatMap { items(it) }
        .flatMap { item ->
            when (val c = item.content) {
                is HomeContent.App -> listOf(c.app)
                is HomeContent.Folder -> c.apps
                else -> emptyList()
            }
        }.toSet()

/** Folders of two apps or more, out of the apps in [candidates] that aren't in [taken]. */
fun suggestFolders(
    candidates: List<SuggestionCandidate>,
    taken: Set<AppRef>,
): List<SuggestedFolder> {
    val byGroup =
        candidates
            .filter { candidate -> taken.none { it.sameApp(candidate.app) } }
            .distinctBy { it.app }
            .groupBy { folderGroupOf(it.app.packageName, it.category) }
    return FolderGroup.entries.mapNotNull { group ->
        val apps = byGroup[group]?.map { it.app }.orEmpty()
        if (apps.size < 2) null else SuggestedFolder(group, apps)
    }
}

/** Places each folder in the next free cell; also returns how many didn't fit. */
fun HomeLayout.addFolders(
    zone: String,
    folders: List<HomeContent.Folder>,
): Pair<HomeLayout, Int> {
    var result = this
    var left = 0
    for (folder in folders) {
        val apps = folder.apps.distinct()
        if (apps.isEmpty()) continue
        val content = if (apps.size == 1) HomeContent.App(apps.single()) else folder.copy(apps = apps)
        val next = result.add(zone, content)
        if (next == null) left++ else result = next
    }
    return result to left
}
