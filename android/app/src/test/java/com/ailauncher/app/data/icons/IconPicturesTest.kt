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
import kotlin.random.Random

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

    /** As if every picture had come in two hours ago. */
    private fun twoHoursLater() = folder.listFiles().orEmpty().forEach { it.setLastModified(System.currentTimeMillis() - 7_200_000) }

    /** A photo, red on the left and blue on the right, with the note a camera adds about how it was held. */
    private fun photo(orientation: Int): Uri {
        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        for (x in 100 until 200) for (y in 0 until 200) bitmap.setPixel(x, y, Color.BLUE)
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }.toByteArray()
        val tiff = byteArrayOf(0x4d, 0x4d, 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0)
        val exif = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val segment = byteArrayOf(0xff.toByte(), 0xe1.toByte(), 0, (exif.size + 2).toByte()) + exif
        val file = tmp.newFile()
        file.writeBytes(jpeg.copyOf(2) + segment + jpeg.drop(2))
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

            twoHoursLater()
            pictures.keepOnly(emptySet())
            assertNull(pictures.load(name))
            assertEquals(emptyList<String>(), pictures.export(setOf(name)))

            pictures.restore(backup)
            assertNotNull("restored under the same name", pictures.load(name))
            twoHoursLater()
            pictures.keepOnly(setOf(name))
            assertNotNull(pictures.load(name))
        }

    @Test fun `a picture that was just chosen stays until the dialog is done with it`() =
        runBlocking {
            val source = wide()
            val name = pictures.import(source)!!
            twoHoursLater()
            assertEquals("the same picture again", name, pictures.import(source))
            pictures.keepOnly(emptySet())
            assertNotNull(pictures.load(name))

            pictures.release(setOf(name, "", "0123456789abcdef0123456789abcdef.webp"))
            pictures.keepOnly(setOf(name))
            assertNotNull("saved for an app", pictures.load(name))
            pictures.keepOnly(emptySet())
            assertNull(pictures.load(name))
        }

    @Test fun `on Android 8 a photo taken with the phone on its side stands upright`() {
        // Where red is afterwards: the left of the photo as it was stored, turned the way the note says.
        val red = mapOf(1 to (10 to 96), 3 to (180 to 96), 6 to (96 to 10), 8 to (96 to 180))
        red.forEach { (orientation, place) ->
            val icon = pictures.decodeSquareBeforeApi28(photo(orientation))!!
            assertEquals(192, icon.width)
            assertEquals(192, icon.height)
            val (x, y) = place
            val left = icon.getPixel(x, y)
            assertTrue("red for note $orientation", Color.red(left) > 200 && Color.blue(left) < 60)
            val right = icon.getPixel(191 - x, 191 - y)
            assertTrue("blue for note $orientation", Color.blue(right) > 200 && Color.red(right) < 60)
        }
    }

    @Test fun `a backup cannot bring in anything but small pictures`() {
        val encoder = Base64.getEncoder()
        pictures.restore(
            listOf("%%%", encoder.encodeToString("text".toByteArray()), encoder.encodeToString(png(1024)), "A".repeat(300_000)),
        )
        assertEquals(emptyList<File>(), folder.listFiles().orEmpty().toList())
    }

    @Test fun `a real picture that is too heavy is not restored either`() {
        val noise = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val random = Random(1)
        noise.setPixels(IntArray(512 * 512) { random.nextInt() or (0xff shl 24) }, 0, 512, 0, 0, 512, 512)
        val heavy = ByteArrayOutputStream().also { noise.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        assertTrue("${heavy.size} bytes", heavy.size > 150 * 1024)

        pictures.restore(listOf(Base64.getEncoder().encodeToString(heavy)))
        assertEquals(emptyList<File>(), folder.listFiles().orEmpty().toList())
    }

    @Test fun `pictures never fill a backup`() {
        folder.mkdirs()

        fun file(
            number: Int,
            bytes: Int,
        ) = "%032x.webp".format(number).also { File(folder, it).writeBytes(ByteArray(bytes) { number.toByte() }) }
        val tooBig = file(99, 100 * 1024 + 1)
        val many = (1..30).map { file(it, 99 * 1024) }

        val exported = pictures.export(linkedSetOf(tooBig) + many).map { Base64.getDecoder().decode(it) }
        assertEquals("2 MB in all", 20, exported.size)
        assertTrue("the big one is left out", exported.all { it.size == 99 * 1024 })
    }
}
