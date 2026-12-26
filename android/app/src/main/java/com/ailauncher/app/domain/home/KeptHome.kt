package com.ailauncher.app.domain.home

import kotlinx.serialization.Serializable

/**
 * v20: a home screen as it was before a ready-made one took its place, so that nothing the user
 * arranged is ever lost.
 *
 * SAVED LAYOUTS PLUG IN HERE: once layouts can be saved by name, replacing one should add it to
 * that list instead, and SettingsRepository.replaceHomeLayout is the only place that does it.
 */
@Serializable
data class KeptHome(
    val keptAt: Long,
    val layout: HomeLayout,
)

private const val MOST_KEPT = 10

/** Adds [layout], newest first. The same screen isn't kept twice, and the oldest go after [MOST_KEPT]. */
fun List<KeptHome>.keeping(
    layout: HomeLayout,
    now: Long,
): List<KeptHome> = (listOf(KeptHome(now, layout)) + filter { it.layout != layout }).take(MOST_KEPT)
