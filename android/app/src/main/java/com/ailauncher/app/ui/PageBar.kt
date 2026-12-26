package com.ailauncher.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ailauncher.app.domain.models.LauncherPage

/** Below this a page is hard to hit and its name doesn't fit. */
private val MIN_PAGE_WIDTH = 64.dp

/** The bar with a button for every page. v20: it scrolls once they don't all fit, since an import can add many. */
@Composable
fun PageBar(
    pages: List<LauncherPage>,
    selected: Int,
    fontFamily: FontFamily,
    onSelect: (Int) -> Unit,
) {
    val context = LocalContext.current
    BoxWithConstraints(Modifier.navigationBarsPadding()) {
        val needed = MIN_PAGE_WIDTH * pages.size
        val scrolls = needed > maxWidth
        val scroll = rememberScrollState()
        val density = LocalDensity.current
        val middle = with(density) { (MIN_PAGE_WIDTH * selected - (maxWidth - MIN_PAGE_WIDTH) / 2).roundToPx() }
        LaunchedEffect(middle, scrolls) { if (scrolls) scroll.scrollTo(middle.coerceAtLeast(0)) }
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = if (scrolls) Modifier.horizontalScroll(scroll).width(needed) else Modifier,
        ) {
            pages.forEachIndexed { index, page ->
                val pageName = page.localizedName(context)
                NavigationBarItem(
                    selected = selected == index,
                    onClick = { onSelect(index) },
                    icon = {
                        Icon(
                            when (page.iconName) {
                                "home" -> Icons.Rounded.Home
                                "apps" -> Icons.Rounded.Apps
                                "newspaper" -> Icons.Rounded.Newspaper
                                "shield" -> Icons.Rounded.Shield
                                else -> Icons.Rounded.Tab
                            },
                            pageName,
                        )
                    },
                    label = { Text(pageName, fontSize = 11.sp, fontFamily = fontFamily) },
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                )
            }
        }
    }
}
