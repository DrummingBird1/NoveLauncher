package com.ailauncher.app.data.icons

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class IconPicturesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val pictures = IconPictures(context)
    private val folder = File(context.filesDir, "app_icons")

    /** A wide picture, red with a blue middle square. */
    private fun wide(): Uri {
        val bitmap = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        for (x in 300 until 600) for (y in 0 until 300) bitmap.setPixel(x, y, Color.BLUE)
        return save(bitmap)
    }

    private fun save(bitmap: Bitmap): Uri {
        val file = tmp.newFile()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    private fun png(side: Int): ByteArray =
        ByteArrayOutputStream()
            .also { Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
            .toByteArray()

    @Test fun `a picture becomes a small square of its middle`() =
        runBlocking {
            val name = pictures.import(wide())!!
            val icon = pictures.load(name)!!

            assertEquals(192, icon.width)
            assertEquals(192, icon.height)
            listOf(4 to 96, 96 to 96, 187 to 96).forEach { (x, y) ->
                val pixel = icon.getPixel(x, y)
                assertTrue("blue at $x,$y", Color.blue(pixel) > 200 && Color.red(pixel) < 60)
            }
            assertTrue("small enough for a backup", File(folder, name).length() < 100 * 1024)
        }

    @Test fun `a picture smaller than an icon stays as it is`() =
        runBlocking {
            val name = pictures.import(save(Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)))!!
            assertEquals(40, pictures.load(name)!!.width)
        }

    @Test fun `what is no picture is refused`() =
        runBlocking {
            val text = tmp.newFile().apply { writeText("not a picture") }
            assertNull(pictures.import(Uri.fromFile(text)))
            assertNull(pictures.import(Uri.fromFile(File(tmp.root, "gone.png"))))
        }

    @Test fun `a lost picture and a name from outside the folder give nothing`() {
        folder.mkdirs()
        File(context.filesDir, "secret").writeBytes(png(8))
        assertNull(pictures.load("0123456789abcdef0123456789abcdef.webp"))
        assertNull(pictures.load("../secret"))
    }

    @Test fun `pictures travel in a backup, and unused ones are deleted`() =
        runBlocking {
            val name = pictures.import(wide())!!
            val backup = pictures.export(setOf(name))

            pictures.keepOnly(emptySet())
            assertNull(pictures.load(name))
            assertEquals(emptyList<String>(), pictures.export(setOf(name)))

            pictures.restore(backup)
            assertNotNull("restored under the same name", pictures.load(name))
            pictures.keepOnly(setOf(name))
            assertNotNull(pictures.load(name))
        }

    @Test fun `a backup cannot bring in anything but small pictures`() {
        val encoder = Base64.getEncoder()
        pictures.restore(
            listOf("%%%", encoder.encodeToString("text".toByteArray()), encoder.encodeToString(png(1024)), "A".repeat(300_000)),
        )
        assertEquals(emptyList<File>(), folder.listFiles().orEmpty().toList())
    }
}
