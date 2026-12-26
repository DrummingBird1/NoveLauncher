package com.ailauncher.app.ui.apps

import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ailauncher.app.data.iconpack.IconPackInfo
import com.ailauncher.app.data.iconpack.IconPackManager
import com.ailauncher.app.data.icons.IconPictures
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.repository.InstalledAppsRepository
import com.ailauncher.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** v20: behind [EditAppDialog]. Nothing changes for the app until [save]. */
@HiltViewModel
class EditAppViewModel
    @Inject
    constructor(
        private val settingsRepo: SettingsRepository,
        private val installedApps: InstalledAppsRepository,
        private val iconPacks: IconPackManager,
        private val pictures: IconPictures,
    ) : ViewModel() {
        private var tried = emptySet<String>()

        /** [app]'s icon as [look] would make it. */
        suspend fun preview(
            app: AppInfo,
            look: AppLook,
        ): ImageBitmap? = withContext(Dispatchers.Default) { installedApps.preview(app, look).icon?.asIcon() }

        /** Copies [picture] into the app; returns its name for [AppLook.withPicture], or null if it can't be read. */
        suspend fun import(picture: Uri): String? = pictures.import(picture)?.also { tried += it }

        suspend fun packs(): List<IconPackInfo> = withContext(Dispatchers.IO) { iconPacks.getAvailableIconPacks() }

        suspend fun icons(pack: String): List<String> = withContext(Dispatchers.IO) { iconPacks.iconNames(pack) }

        suspend fun icon(
            pack: String,
            name: String,
        ): ImageBitmap? = withContext(Dispatchers.IO) { iconPacks.drawable(pack, name)?.asIcon() }

        fun save(
            app: AppInfo,
            look: AppLook,
        ) {
            viewModelScope.launch {
                settingsRepo.editAppLooks { it.replace(app.look, look) }
                app.look?.let { tried += it.picture }
                dropTried()
            }
        }

        /** Changes nothing, but lets go of a picture that was tried out. */
        fun cancel() {
            viewModelScope.launch { dropTried() }
        }

        /** Without this they would stay until the first change after an hour, see [IconPictures.keepOnly]. */
        private suspend fun dropTried() {
            val names = tried
            tried = emptySet()
            withContext(Dispatchers.IO) { pictures.release(names) }
            settingsRepo.editAppLooks { it }
        }

        private fun Drawable.asIcon(): ImageBitmap? = runCatching { toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()

        private companion object {
            const val ICON_PX = 144
        }
    }
