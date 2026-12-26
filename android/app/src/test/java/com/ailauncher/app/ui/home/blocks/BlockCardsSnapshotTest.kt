package com.ailauncher.app.ui.home.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.ailauncher.app.data.battery.BatteryState
import com.ailauncher.app.data.media.NowPlaying
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.ThemeMode
import com.ailauncher.app.ui.theme.AILauncherTheme
import com.android.resources.LayoutDirection
import org.junit.Rule
import org.junit.Test

/**
 * v20: the look the information blocks share, at several sizes over a wallpaper. Only the blocks
 * that don't depend on the time of day. Regenerate with `recordPaparazziDebug`.
 */
class BlockCardsSnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(supportsRtl = true)

    @Composable
    private fun Cell(
        columns: Int,
        rows: Int,
        content: @Composable () -> Unit,
    ) = Box(Modifier.size((68 * columns).dp, (80 * rows).dp)) { content() }

    private fun show(
        mode: ThemeMode,
        rtl: Boolean,
        fontScale: Float,
        content: @Composable () -> Unit,
    ) {
        paparazzi.unsafeUpdateConfig(
            DeviceConfig.PIXEL_5.copy(
                screenHeight = 960,
                softButtons = false,
                locale = if (rtl) "iw" else "en",
                layoutDirection = if (rtl) LayoutDirection.RTL else LayoutDirection.LTR,
                fontScale = fontScale,
            ),
        )
        paparazzi.snapshot {
            AILauncherTheme(AppearanceSettings(themeMode = mode)) {
                val wallpaper = Brush.linearGradient(listOf(Color(0xFF0D3B66), Color(0xFFF4D35E), Color(0xFFEE964B)))
                Column(Modifier.fillMaxSize().background(wallpaper).padding(8.dp)) { content() }
            }
        }
    }

    @Test fun `battery, dark, right to left, large font`() =
        show(ThemeMode.DARK, rtl = true, fontScale = 1.8f) {
            Row {
                Cell(1, 1) { BatteryCard(BatteryState(64, charging = true, full = false, minutesToFull = null), {}, null) }
                Cell(4, 1) { BatteryCard(BatteryState(9, charging = false, full = false, minutesToFull = null), {}, null) }
            }
            Cell(5, 1) { BatteryCard(BatteryState(64, charging = true, full = false, minutesToFull = 47), {}, null) }
            Cell(2, 2) { BatteryCard(BatteryState(100, charging = true, full = true, minutesToFull = null), {}, null) }
        }

    private val track =
        NowPlaying.Track("p", "A song with a long name", "Band", null, playing = true, hasPrevious = true, hasNext = false)

    @Test fun `music, dark, right to left, large font`() =
        show(ThemeMode.DARK, rtl = true, fontScale = 1.8f) {
            Cell(5, 1) { MusicCard(track, MusicActions(), {}, null) }
            Row {
                Cell(3, 2) { MusicCard(track, MusicActions(), {}, null) }
                Cell(2, 2) { MusicCard(track, MusicActions(), {}, null) }
            }
            Cell(5, 1) { MusicCard(NowPlaying.NoAccess, MusicActions(), {}, null) }
        }

    @Test fun `music, light, left to right`() =
        show(ThemeMode.LIGHT, rtl = false, fontScale = 1f) {
            Row {
                Cell(1, 1) { MusicCard(track, MusicActions(), {}, null) }
                Cell(4, 1) { MusicCard(track, MusicActions(), {}, null) }
            }
            Cell(5, 2) { MusicCard(track, MusicActions(), {}, null) }
            Cell(3, 1) { MusicCard(NowPlaying.NoAccess, MusicActions(), {}, null) }
        }
}
