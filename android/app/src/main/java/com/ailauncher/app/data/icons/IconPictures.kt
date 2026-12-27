package com.ailauncher.app.data.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * v20: the pictures the user chose as app icons. Each is a small square copy in the app's own
 * files, so it outlives the original and needs no storage permission. A file is named after its
 * content: the same picture is stored once, and a changed one never meets a cached icon.
 */
class IconPictures
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val dir get() = File(context.filesDir, "app_icons")

        /** Copies the middle square of [source]; returns the picture's name, or null if it can't be read. */
        suspend fun import(source: Uri): String? =
            withContext(Dispatchers.IO) {
                try {
                    val square = decodeSquare(source) ?: return@withContext null
                    val file = ByteArrayOutputStream()
                    @Suppress("DEPRECATION") // WEBP_LOSSY is the same below quality 100, but needs API 30.
                    square.compress(Bitmap.CompressFormat.WEBP, 90, file)
                    store(file.toByteArray())
                } catch (e: Exception) {
                    Timber.w(e, "Icon picture import failed")
                    null
                }
            }

        /** Null when the file is gone: the app then gets its normal icon. */
        fun load(name: String): Bitmap? = file(name)?.let { BitmapFactory.decodeFile(it.path) }

        /**
         * Deletes the pictures that [names] doesn't hold. One that came in lately stays: it may be the
         * choice in a dialog that is still open, which no saved look names yet.
         */
        fun keepOnly(names: Set<String>) {
            val now = System.currentTimeMillis()
            dir.listFiles()?.filterNot { it.name in names || abs(now - it.lastModified()) < NEW_MS }?.forEach { it.delete() }
        }

        /** The dialog that brought [names] in is done with them: from now on only a saved look keeps them. */
        fun release(names: Set<String>) = names.forEach { file(it)?.setLastModified(0) }

        fun deleteAll() {
            dir.listFiles()?.forEach { it.delete() }
        }

        /** [names] for a backup, as Base64. Stops at [MAX_BACKUP_BYTES], so that pictures never make a backup too big to restore. */
        fun export(names: Set<String>): List<String> {
            var left = MAX_BACKUP_BYTES
            return names.mapNotNull { name ->
                val bytes = file(name)?.readBytes() ?: return@mapNotNull null
                if (bytes.size > MAX_PICTURE_BYTES || bytes.size > left) return@mapNotNull null
                left -= bytes.size
                Base64.getEncoder().encodeToString(bytes)
            }
        }

        /** Pictures from a backup, which anyone may have written: only small images get in. */
        fun restore(pictures: List<String>) {
            pictures.forEach { text ->
                try {
                    if (text.length > MAX_PICTURE_BYTES * 2) return@forEach
                    val bytes = Base64.getDecoder().decode(text)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth in 1..MAX_SIDE_PX && bounds.outHeight in 1..MAX_SIDE_PX) store(bytes)
                } catch (e: Exception) {
                    Timber.w(e, "Icon picture in the backup is unreadable")
                }
            }
        }

        private fun file(name: String): File? = if (NAME.matches(name)) File(dir, name).takeIf { it.isFile } else null

        private fun store(bytes: ByteArray): String {
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            val name = hash.take(16).joinToString("") { "%02x".format(it) } + ".webp"
            val target = File(dir.apply { mkdirs() }, name)
            if (target.isFile) {
                target.setLastModified(System.currentTimeMillis()) // chosen again, so new again
            } else {
                val partial = File(dir, "$name.part")
                partial.writeBytes(bytes)
                partial.renameTo(target)
            }
            return name
        }

        private fun decodeSquare(uri: Uri): Bitmap? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val short = min(info.size.width, info.size.height)
                    val side = min(SIDE_PX, short)
                    val width = max(side, (info.size.width.toLong() * side / short).toInt())
                    val height = max(side, (info.size.height.toLong() * side / short).toInt())
                    val left = (width - side) / 2
                    val top = (height - side) / 2
                    decoder.setTargetSize(width, height)
                    decoder.crop = Rect(left, top, left + side, top + side)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }
            return decodeSquareBeforeApi28(uri)
        }

        internal fun decodeSquareBeforeApi28(uri: Uri): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val short = min(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (short / (sample * 2) >= SIDE_PX) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val picture = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
            val side = minOf(SIDE_PX, picture.width, picture.height)
            return ThumbnailUtils.extractThumbnail(picture, side, side).upright(uri)
        }

        /** A camera held sideways saves the photo lying down, with a note that ImageDecoder follows and BitmapFactory doesn't. */
        private fun Bitmap.upright(uri: Uri): Bitmap {
            val turned =
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                    }
                }.getOrNull()
            val degrees =
                when (turned) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> return this
                }
            return Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { setRotate(degrees) }, true)
        }

        private companion object {
            const val SIDE_PX = 192
            const val MAX_SIDE_PX = 512
            const val MAX_PICTURE_BYTES = 100 * 1024
            const val MAX_BACKUP_BYTES = 2 * 1024 * 1024
            const val NEW_MS = 60 * 60 * 1000L
            val NAME = Regex("[0-9a-f]{32}\\.webp")
        }
    }
