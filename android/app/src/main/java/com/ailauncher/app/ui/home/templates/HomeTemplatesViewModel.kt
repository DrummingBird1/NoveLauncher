package com.ailauncher.app.ui.home.templates

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.domain.home.AppRole
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.HomeTemplate
import com.ailauncher.app.domain.home.TemplateApps
import com.ailauncher.app.domain.home.editKeepingCopy
import com.ailauncher.app.domain.home.shownId
import com.ailauncher.app.domain.home.templateApps
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.repository.SettingsRepository
import com.ailauncher.app.domain.usecases.GetRankedAppsUseCase
import com.ailauncher.app.ui.home.HomeApps
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import com.ailauncher.app.ui.home.ShownHome
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

/** v20: the user's apps, as the ready-made screens and their previews need them. */
class TemplateSource(
    /** For drawing: without the hidden, private and locked ones. */
    val shown: List<RankedApp>,
    val apps: TemplateApps,
) {
    // Personal profile only, so there are no other profiles to look an app up in.
    val homeApps = HomeApps(shown, emptySet())
}

/** v20: ready-made home screens, for the first run and for the settings. */
@HiltViewModel
class HomeTemplatesViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val getRankedApps: GetRankedAppsUseCase,
        private val home: HomeEditor,
        private val homeByTime: HomeByTime,
        private val shownHome: ShownHome,
        val icons: IconCache,
    ) : ViewModel() {
        /** Null while loading. Loaded again on return from another app: usage access, just granted, changes the order. */
        val source: StateFlow<TemplateSource?> =
            flow { emit(load()) }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

        val layouts: StateFlow<HomeLayouts?> = settings.homeLayoutsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /** v20: the layout on screen, which is the one a ready-made screen replaces. */
        val current: StateFlow<HomeLayout?> = shownHome.shown.map { it?.layout }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /** The first run offers a choice only to someone with nothing to lose: no layout and no widgets from before. */
        val offered: StateFlow<Boolean> =
            flow { emit(hasNothingToLose()) }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

        private suspend fun hasNothingToLose() = settings.homeLayoutFlow.first() == null && settings.widgetsFlow.first().isEmpty()

        val use24Hour: StateFlow<Boolean> =
            settings.appearanceFlow.map { it.clock.use24Hour }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

        /**
         * Ends the first run with [template] on the home screen, or with nothing so that the launcher builds its own.
         * The apps may still be loading, after Android ended the process on the last step.
         */
        fun start(
            template: HomeTemplate?,
            build: (HomeTemplate, TemplateSource) -> HomeLayout,
            then: () -> Unit,
        ) {
            viewModelScope.launch {
                if (template != null && hasNothingToLose()) {
                    settings.saveHomeLayout(build(template, source.filterNotNull().first()))
                }
                then()
            }
        }

        /** Changes the layout on screen, after saving it as it is now under [name]. In one edit, so there is never one without the other. */
        fun replace(
            name: String,
            change: (HomeLayout) -> HomeLayout,
        ): Job =
            viewModelScope.launch {
                withContext(NonCancellable) {
                    homeByTime.updateForPin()
                    home.addMade { all, _ ->
                        all.editKeepingCopy(all.shownId(shownHome.now), UUID.randomUUID().toString(), name, change)
                    }
                }
            }

        private suspend fun load(): TemplateSource {
            val hidden = settings.hiddenAppsFlow.first()
            val excluded = hidden.hiddenPackages + hidden.privateFolderPackages + settings.securityFlow.first().lockedAppPackages
            val shown = getRankedApps.execute().rankedApps.filter { it.app.packageName !in excluded }
            return TemplateSource(shown, templateApps(shown, roles(), excluded))
        }

        private fun roles(): Map<AppRole, Set<String>> =
            mapOf(
                AppRole.PHONE to setOfNotNull(context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage),
                AppRole.MESSAGES to setOfNotNull(Telephony.Sms.getDefaultSmsPackage(context)),
                AppRole.BROWSER to
                    handlersOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)),
                AppRole.CAMERA to handlersOf(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
                AppRole.MAIL to handlersOf(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))),
                AppRole.CALENDAR to handlersOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)),
                AppRole.PHOTOS to handlersOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)),
            )

        /** The user's default for [intent], or all that can handle it when there is none. */
        private fun handlersOf(intent: Intent): Set<String> {
            val all =
                context.packageManager
                    .queryIntentActivities(intent, 0)
                    .map { it.activityInfo.packageName }
                    .toSet()
            // With no default the system answers with its own chooser, which isn't one of them.
            val default = intent.resolveActivity(context.packageManager)?.packageName
            return if (default in all) setOfNotNull(default) else all
        }
    }
