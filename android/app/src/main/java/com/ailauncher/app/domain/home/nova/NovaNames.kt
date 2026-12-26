package com.ailauncher.app.domain.home.nova

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppLooks
import com.ailauncher.app.domain.models.AppProfile

/**
 * v20: with the [names] chosen in Nova, for those of [apps] that the user hasn't named here. An icon
 * chosen here stays. Never for a Private Space app, whose looks would be readable while it is locked.
 */
fun AppLooks.withNamesFromNova(
    names: Map<AppRef, String>,
    apps: List<AppInfo>,
    profileSerials: Set<Long>,
): AppLooks {
    val open = apps.filter { it.profile != AppProfile.PRIVATE }
    val present = byApp(open, profileSerials)
    return open.filter { it.ref in names }.fold(this) { looks, app ->
        val old = present[app.key]
        if (!old?.name.isNullOrEmpty()) return@fold looks
        val look = (old ?: AppLook(app.ref)).copy(app = app.ref)
        looks.replace(old, look.named(names.getValue(app.ref), app.originalLabel))
    }
}

/** Without the [names] an import added. One that the user has changed since is the user's, and stays. */
fun AppLooks.withoutNames(names: Map<AppRef, String>): AppLooks =
    copy(
        looks =
            looks
                .map { if (it.name.isNotEmpty() && names[it.app] == it.name) it.copy(name = "") else it }
                .filter { it.name.isNotEmpty() || it.hasIcon },
    )
