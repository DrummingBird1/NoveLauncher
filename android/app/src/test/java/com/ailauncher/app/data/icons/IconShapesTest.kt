package com.ailauncher.app.data.icons

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import com.ailauncher.app.domain.models.IconShape
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class IconShapesTest {
    private val adaptive = AdaptiveIconDrawable(ColorDrawable(Color.GREEN), null)

    @Test fun `an adaptive icon takes the chosen shape, not the system's`() {
        val square = shapedIcon(adaptive, IconShape.SQUARE, 100)
        val circle = shapedIcon(adaptive, IconShape.CIRCLE, 100)

        assertEquals("a square reaches its corner", Color.GREEN, square.getPixel(2, 2))
        assertEquals(Color.TRANSPARENT, circle.getPixel(2, 2))
        assertEquals(Color.GREEN, circle.getPixel(50, 50))
    }

    @Test fun `every shape keeps the middle and can be drawn`() {
        IconShape.entries.forEach {
            assertEquals(it.name, Color.GREEN, shapedIcon(adaptive, it, 100).getPixel(50, 50))
        }
    }
}
