package com.ailauncher.app.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Shows [content] in [activity] as if that were [launcher], a mock: the real one needs all of Hilt. */
@Composable
fun InLauncher(
    activity: ComponentActivity,
    launcher: LauncherActivity,
    content: @Composable () -> Unit,
) {
    val context =
        remember {
            object : ContextWrapper(activity) {
                override fun getBaseContext(): Context = launcher
            }
        }
    CompositionLocalProvider(LocalContext provides context, LocalActivity provides activity, content = content)
}
