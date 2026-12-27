package com.ailauncher.app.data

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import androidx.collection.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.ailauncher.app.domain.models.AppInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v9: process-lifetime memory cache for app launcher icons.
 *
 * Why: HomeScreen/AppsScreen/PersonalZoneScreen all called
 *      `icon.toBitmap(128, 128).asImageBitmap()` inside `remember(packageName)`.
 *      `remember` is scoped to a Composition, so navigating between pages, scrolling
 *      a row out of the LazyGrid viewport, or rotating the device discards the
 *      bitmap and forces a fresh decode + Bitmap allocation on the next show.
 *      On a 200-app drawer at 128×128 ARGB_8888 that's ~12 MB of redundant work
 *      *per page swipe*.
 *
 * Sizing: v9 hardcoded an 8 MB cap. v9.1 scales it to 1/8th of
 *         ActivityManager.getMemoryClass() instead — a low-RAM device (memoryClass
 *         ~ 96-128 MB) gets a smaller cache that won't pressure the rest of the app,
 *         while a high-RAM device (memoryClass 256-512+ MB) gets more headroom for
 *         a large app drawer. Clamped to [4 MB, 32 MB] so neither extreme is silly.
 *         Eviction is LRU, so the visible drawer + dock + recommended row stay
 *         resident; rarely-seen apps drop out.
 *
 * Keying: the package name alone isn't enough — an icon pack, a chosen picture,
 *         today's date or themed colours change the icon while the package name
 *         stays the same. v20: callers pass AppInfo.iconKey, which tells all of
 *         those apart, so a changed icon is a miss, never yesterday's picture.
 *
 * v9.3: added a disk layer under context.cacheDir (OS-reclaimable, not user
 *       data) purely to warm the in-memory cache across process restarts —
 *       [getOrLoad] itself stays 100% synchronous and never touches disk, since
 *       it's called directly from Composable bodies (HomeScreen/AppsScreen)
 *       where a disk read would block the main thread (exactly what
 *       AILauncherApp's debug-only StrictMode.detectDiskReads() exists to
 *       catch). Instead: (1) a successful decode fires an async, best-effort
 *       write to disk via [ioScope], off the hot path entirely; (2) callers
 *       that want cold-start benefit call [preloadFromDisk] from a coroutine
 *       *before* the first composition that needs those icons — see
 *       LauncherViewModel.refresh().
 */
@Singleton
class IconCache
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val maxBytes: Int =
            run {
                val memoryClassMb =
                    (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
                        ?.memoryClass ?: DEFAULT_MEMORY_CLASS_MB
                ((memoryClassMb * 1024 * 1024) / MEMORY_CLASS_FRACTION).coerceIn(MIN_BYTES, MAX_BYTES_CAP)
            }

        // Size in *bytes*; bitmap.allocationByteCount feeds sizeOf below.
        private val cache =
            object : LruCache<String, ImageBitmap>(maxBytes) {
                override fun sizeOf(
                    key: String,
                    value: ImageBitmap,
                ): Int {
                    // ImageBitmap.asAndroidBitmap is the cheap path; allocationByteCount
                    // is the actual RAM footprint (height × rowBytes).
                    return runCatching { value.asAndroidBitmap().allocationByteCount }.getOrDefault(1)
                }
            }

        /** How many icons fit in memory. */
        private val capacity = maxBytes / (ICON_PX * ICON_PX * 4)

        private val diskCacheDir = File(context.cacheDir, DISK_DIR)

        // internal + var so a Robolectric test can swap in a scope backed by a
        // TestDispatcher and deterministically await the async disk write instead
        // of racing a real background thread. v20: one thread, so that deleting the old
        // icons can't overtake, and delete, a new one that was saved after it.
        internal var ioScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

        /**
         * Returns the cached ImageBitmap for [key], or computes it via [loader] and
         * stores it. [loader] runs synchronously — pass a cheap drawable→bitmap
         * conversion. If [loader] returns null the cache is not populated.
         */
        fun getOrLoad(
            key: String,
            loader: () -> Drawable?,
        ): ImageBitmap? {
            cache.get(key)?.let { return it }
            // v20: [draw] may be at the same icon, and a Drawable can't be drawn from two threads at once.
            synchronized(drawing) {
                cache.get(key)?.let { return it }
                val drawable = loader() ?: return null
                val bitmap =
                    runCatching { drawable.toBitmap(ICON_PX, ICON_PX).asImageBitmap() }
                        .getOrNull() ?: return null
                cache.put(key, bitmap)
                persistToDiskAsync(key, bitmap)
                return bitmap
            }
        }

        private val drawing = Any()

        /**
         * v20: draws the icons of [apps] that [preloadFromDisk] didn't find (new or updated apps, or all of
         * them after another icon pack or day), so that the first screen with them doesn't do it on the main thread.
         */
        suspend fun draw(apps: List<AppInfo>) =
            withContext(Dispatchers.Default) {
                for (app in apps.take(capacity)) {
                    ensureActive()
                    getOrLoad(app.iconKey) { app.icon }
                }
            }

        /** v20: see [readAhead]. By file name, because a file doesn't tell its key. */
        @Volatile private var saved: Deferred<Map<String, ImageBitmap>>? = null

        /**
         * v20: reads the saved icons while the list of apps is still being built. [trimDisk] leaves
         * only icons in use, so nearly all of them are wanted by the [preloadFromDisk] that follows.
         */
        fun readAhead() {
            if (cache.size() > 0) return
            saved =
                ioScope.async {
                    val files = diskCacheDir.listFiles().orEmpty().take(capacity)
                    buildMap {
                        for (file in files) {
                            ensureActive()
                            read(file)?.let { put(file.name, it) }
                        }
                    }
                }
        }

        private fun forgetReadAhead() {
            saved?.cancel()
            saved = null
        }

        private fun read(file: File): ImageBitmap? =
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()

        /**
         * Warms the in-memory cache from disk for any of [keys] not already
         * resident. Must be called from a coroutine (suspend), never from a
         * Composable body — see class kdoc. A miss or decode failure for a given
         * key is silently skipped; [getOrLoad] falls back to its normal loader
         * path on the next real render regardless.
         */
        suspend fun preloadFromDisk(keys: List<String>) =
            withContext(Dispatchers.IO) {
                if (!diskCacheDir.isDirectory) return@withContext
                val early = saved?.let { reading -> runCatching { reading.await() }.getOrNull() }.orEmpty()
                ensureActive()
                saved = null
                // More than fit would only push each other out.
                for (key in keys.take(capacity)) {
                    if (cache.get(key) != null) continue
                    val file = diskFile(key)
                    val bitmap = early[file.name] ?: if (file.isFile) read(file) else null
                    if (bitmap != null) cache.put(key, bitmap)
                }
            }

        /**
         * v20: deletes every icon on disk that [keys] don't name: a calendar leaves one
         * behind each day, and themed icons a whole set with every new wallpaper.
         */
        fun trimDisk(keys: List<String>) {
            ioScope.launch {
                runCatching {
                    val current = keys.mapTo(hashSetOf()) { diskFile(it).name }
                    diskCacheDir.listFiles { f -> f.name !in current }?.forEach { it.delete() }
                }
            }
        }

        private fun persistToDiskAsync(
            key: String,
            bitmap: ImageBitmap,
        ) {
            ioScope.launch {
                runCatching {
                    if (!diskCacheDir.isDirectory) diskCacheDir.mkdirs()
                    FileOutputStream(diskFile(key)).use { out ->
                        bitmap.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }.onFailure { Timber.w(it, "Icon disk-cache write failed for %s", key) }
            }
        }

        // v10: keys are AppInfo.iconKey ("pkg/activity#userSerial|variant"). The file name
        // keeps the package as a prefix (package names are filesystem-safe) so
        // [invalidatePackage] can find every entry of one app on disk; the hash
        // makes it unique per activity/profile/variant without sanitizing "/" and "#".
        private fun diskFile(key: String): File = File(diskCacheDir, "${key.substringBefore('/')}_${key.hashCode()}.png")

        /** Drop everything. Call after an icon-pack swap or theme change that affects icons. */
        fun invalidateAll() {
            forgetReadAhead()
            cache.evictAll()
            ioScope.launch { runCatching { diskCacheDir.listFiles()?.forEach { it.delete() } } }
        }

        /** Drop one cached entry. */
        fun invalidate(key: String) {
            forgetReadAhead()
            cache.remove(key)
            ioScope.launch { runCatching { diskFile(key).delete() } }
        }

        /**
         * v10: drop every entry belonging to [packageName] — all of its launcher
         * activities, in every profile — e.g. after an app update.
         */
        fun invalidatePackage(packageName: String) {
            forgetReadAhead()
            cache
                .snapshot()
                .keys
                .filter { it.substringBefore('/') == packageName }
                .forEach { cache.remove(it) }
            ioScope.launch {
                runCatching {
                    diskCacheDir.listFiles { f -> f.name.startsWith("${packageName}_") }?.forEach { it.delete() }
                }
            }
        }

        companion object {
            private const val MEMORY_CLASS_FRACTION = 8
            private const val DEFAULT_MEMORY_CLASS_MB = 64 // conservative fallback if ActivityManager is unavailable
            private const val MIN_BYTES = 4 * 1024 * 1024
            private const val MAX_BYTES_CAP = 32 * 1024 * 1024
            private const val ICON_PX = 128

            // v20: a new name, because icons saved before are not cut to the chosen shape.
            private const val DISK_DIR = "icon_cache_shaped"
        }
    }
