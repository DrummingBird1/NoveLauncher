package com.ailauncher.app.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * v20: runs [onChange] when another layout is opened, by hand or by the time of day. What is open
 * over the grid has to close then: a copied layout has the same item ids, so a dialog would go on
 * and change the wrong one. The first layout is no change, also not after the screen was recreated.
 */
@Composable
fun LayoutChangeEffect(
    layoutId: String?,
    onChange: () -> Unit,
) {
    var seen by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(layoutId) {
        if (layoutId == null) return@LaunchedEffect
        if (seen != null && seen != layoutId) onChange()
        seen = layoutId
    }
}
