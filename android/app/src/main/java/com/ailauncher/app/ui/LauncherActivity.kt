package com.ailauncher.app.ui

import android.animation.ValueAnimator
import android.appwidget.AppWidgetHost
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ShortcutInfo
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ailauncher.app.AppLocales
import com.ailauncher.app.BuildConfig
import com.ailauncher.app.R
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.KEEP_UPRIGHT
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.screenShape
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.security.BiometricHelper
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.ownerOf
import com.ailauncher.app.ui.home.templates.FirstRun
import com.ailauncher.app.ui.lock.CredentialPrompter
import com.ailauncher.app.ui.lock.LauncherLockGate
import com.ailauncher.app.ui.motion.LaunchOrigin
import com.ailauncher.app.ui.motion.LocalFullMotion
import com.ailauncher.app.ui.screens.WhatsNewDialog
import com.ailauncher.app.ui.theme.AILauncherTheme
import com.ailauncher.app.ui.widgets.WidgetHostController
import com.ailauncher.app.ui.widgets.WidgetOption
import com.ailauncher.app.ui.widgets.WidgetTarget
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * The home-screen Activity (singleTask + category.HOME).
 *
 * v10: split up. This file now only owns the Activity lifecycle and the
 * lock-checked launch entry points; the UI tree is [LauncherRoot], the unlock
 * prompts are [CredentialPrompter] and [LauncherLockGate], the add-widget flow is [WidgetHostController], and
 * CompositionLocals live in LauncherLocals.kt.
 */
private const val ICON_DP = 56

@AndroidEntryPoint
class LauncherActivity : FragmentActivity() {
    @Inject lateinit var biometricHelper: BiometricHelper

    @Inject lateinit var widgetHost: AppWidgetHost

    @Inject lateinit var homeByTime: HomeByTime

    @Inject lateinit var iconCache: IconCache

    @Inject lateinit var appLauncher: AppLauncher

    @Inject lateinit var appLockManager: AppLockManager

    /** Asks for the PIN, password, pattern or biometric before anything locked. */
    val prompter by lazy { CredentialPrompter(this, appLockManager, biometricHelper) }

    /** v10: the latest Home press — LauncherRoot returns to the default page on each one. */
    val homeRequest = mutableStateOf<HomeRequest?>(null)

    private val widgets =
        WidgetHostController(this, { widgetHost }) { id, spanX, spanY, provider, target ->
            // Not the field: after process death the result arrives before the UI is composed.
            ViewModelProvider(this)[LauncherViewModel::class.java].addWidget(id, spanX, spanY, provider, target)
        }

    private var viewModel: LauncherViewModel? = null

    /** The splash goes once there is something to show under it. */
    internal val splash = SplashGate()

    // v8: Re-lock after returning from recents — anything resumed after >30s gone gets cleared.
    private var pausedAt: Long = 0L

    // v20: out of sight until this return. onNewIntent comes before onResume.
    private var wasStopped = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // v8 FIX #11: splash before super.onCreate() — shows the logo while Hilt
        // initializes and the home screen renders its first frame.
        installSplashScreen().setKeepOnScreenCondition { splash.stays() }
        super.onCreate(savedInstanceState)
        widgets.onRestoreInstanceState(savedInstanceState)
        // v9: draw behind the system bars (enforced from targetSdk 35 anyway).
        enableEdgeToEdge()

        // v9: lifecycle-gated periodic refresh — runs only while STARTED, so the
        // 15-min UsageStats requery + ML prediction don't fire while buried. v20: not from
        // the composition, because the splash waits for onReturn to follow the time, and nothing is drawn under it.
        val started = ViewModelProvider(this)[LauncherViewModel::class.java]
        // Known before the first frame, so nothing waits on a second composition to leave the splash screen.
        // Roughly: the layout listener below has the exact size.
        resources.configuration.let { started.measured(screenShape(it.screenWidthDp.toFloat(), it.screenHeightDp.toFloat())) }
        // v20: the whole window, bars included, decides which home layout is shown. Read from the view:
        // Compose's own window size stayed as it was when the phone was turned.
        window.decorView.addOnLayoutChangeListener { view, left, top, right, bottom, _, _, _, _ ->
            val density = view.resources.displayMetrics.density
            started.measured(screenShape((right - left) / density, (bottom - top) / density))
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { started.refreshOnShabbatChange() }
                started.onReturn(busy = widgets.isAdding, ownerOf = { ownerOf(it) })
                while (true) started.periodicRefreshTick()
            }
        }

        setContent {
            val vm: LauncherViewModel = hiltViewModel()
            viewModel = vm
            val appearance by vm.appearance.collectAsState()
            val onboarding by vm.onboarding.collectAsState()
            val smartControl by vm.smartControl.collectAsState()
            val settingsReady by vm.settingsReady.collectAsState()
            // Off in the system's settings, or by battery saver.
            val animatorsOn = ValueAnimator.areAnimatorsEnabled()
            val launcherLock by vm.launcherLock.collectAsState()
            val homeLayouts by vm.homeLayouts.collectAsState()
            val shownLayout by vm.shownLayout.collectAsState()
            val upright = homeLayouts?.screens?.get(ScreenShape.LANDSCAPE.key) == KEEP_UPRIGHT && shownLayout?.shape != ScreenShape.LARGE
            LaunchedEffect(upright) {
                requestedOrientation =
                    if (upright) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }

            CompositionLocalProvider(
                LocalAppWidgetHost provides widgetHost,
                LocalIconCache provides iconCache,
                LocalAppLauncher provides appLauncher,
                LocalReduceMotion provides (smartControl.reduceMotion || !animatorsOn),
                LocalFullMotion provides (smartControl.fullMotion && !smartControl.reduceMotion && animatorsOn),
            ) {
                AILauncherTheme(appearance = appearance) {
                    // v10: expose Compose testTags as resource ids so UiAutomator (the
                    // :baselineprofile generator/benchmark) can find elements by id.
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier
                            .semantics { testTagsAsResourceId = true },
                    ) {
                        val lock = launcherLock
                        // Until then the splash is still showing; draw nothing rather than defaults.
                        if (settingsReady && lock != null) {
                            SideEffect { splash.onFirstScreen() }
                            if (!onboarding.completed) {
                                FirstRun(onComplete = { vm.completeOnboarding() })
                            } else {
                                LauncherLockGate(lock, appLockManager, prompter) {
                                    LauncherRoot(viewModel = vm, activity = this@LauncherActivity)
                                    prompter.Dialogs()
                                    if (onboarding.lastSeenVersionCode < BuildConfig.VERSION_CODE) {
                                        WhatsNewDialog(onDismiss = { vm.markWhatsNewSeen(BuildConfig.VERSION_CODE) })
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LaunchedEffect(vm) {
                launch { vm.toastMessage.collectLatest { Toast.makeText(this@LauncherActivity, it, Toast.LENGTH_SHORT).show() } }
                vm.toastRes.collectLatest { Toast.makeText(this@LauncherActivity, getString(it), Toast.LENGTH_SHORT).show() }
            }
        }
    }

    // Below Android 13 the in-app language is applied here, per Activity (Pitfall #12).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocales.attach(this, newBase))
    }

    override fun onResume() {
        super.onResume()
        wasStopped = false
        if (AppLocales.onResume(this)) return
        // Re-lock if we were paused for a while (likely user pressed Recents).
        if (pausedAt > 0 && System.currentTimeMillis() - pausedAt > RESUME_RELOCK_THRESHOLD_MS) {
            appLockManager.clearUnlockCache()
        }
        viewModel?.refresh()
    }

    override fun onPause() {
        super.onPause()
        pausedAt = System.currentTimeMillis()
    }

    // v20: with the visible activity and not in onResume/onPause, which run while an app is opening or closing.
    override fun onStart() {
        super.onStart()
        homeByTime.inUse = true
        try {
            widgetHost.startListening()
        } catch (e: Exception) {
            Timber.w(e, "widgetHost.startListening failed")
        }
    }

    override fun onStop() {
        super.onStop()
        wasStopped = true
        homeByTime.inUse = widgets.isAdding
        try {
            widgetHost.stopListening()
        } catch (e: Exception) {
            Timber.w(e, "widgetHost.stopListening failed")
        }
        // The next change of a lock from the long-press menu asks again.
        if (!isChangingConfigurations) appLockManager.forgetChangePermission()
    }

    /**
     * v10: Home pressed. Without this, pressing Home while on the Apps (or any
     * other) page left you there. Animated only when the launcher was already in
     * front — coming back from an app just lands on the default page.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!intent.hasCategory(Intent.CATEGORY_HOME)) return
        val alreadyOnHome =
            hasWindowFocus() &&
                (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0
        homeRequest.value = HomeRequest(animate = alreadyOnHome, cameBack = wasStopped)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        widgets.onSaveInstanceState(outState)
    }

    /** Widget configuration activities report back here — see WidgetHostController. */
    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        if (!widgets.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    val isAddingWidget: Boolean get() = widgets.isAdding

    fun addWidget(
        option: WidgetOption,
        target: WidgetTarget,
    ) = widgets.add(option, target)

    // ── Lock-checked entry points ──────────────────────────────────────

    /** v10: every app launch from the launcher UI goes through here. */
    fun launchAppWithLockCheck(app: AppInfo) =
        withAppUnlocked(app.packageName) {
            if (!appLauncher.launch(app, options = reveal())) sayCouldNotOpen(R.string.toast_app_not_found)
        }

    /** Personal-profile launch when only a package name is known (Personal Zone, news app). */
    fun launchPackageWithLockCheck(packageName: String) =
        withAppUnlocked(packageName) {
            if (!appLauncher.launchPackage(packageName)) sayCouldNotOpen(R.string.toast_app_not_found)
        }

    /** v10: app shortcuts honour the app's lock, same as the app itself. */
    fun launchShortcutWithLockCheck(
        app: AppInfo,
        shortcut: ShortcutInfo,
    ) = withAppUnlocked(app.packageName) {
        if (!appLauncher.startShortcut(shortcut)) sayCouldNotOpen(R.string.shortcut_unavailable)
    }

    /** v20: a shortcut on the home screen, behind its app's lock. */
    fun launchPinnedShortcut(pin: HomeContent.Shortcut) =
        withAppUnlocked(pin.packageName) {
            val info = appLauncher.homeShortcut(pin.packageName, pin.shortcutId, pin.userSerial)
            if (info == null || !info.isEnabled || !appLauncher.startShortcut(info)) {
                sayCouldNotOpen(R.string.shortcut_unavailable)
            }
        }

    /** v20: a page opened from a home block (a calendar event, battery use), behind the lock of the app that shows it. */
    fun openWithLockCheck(intent: Intent) {
        val vm = viewModel ?: return
        openBehindLock(intent, GuardedApps(vm.hiddenApps.value, vm.security.value), ::withAppUnlocked)
    }

    private val launchOrigin = LaunchOrigin()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) launchOrigin.touched(event.rawX, event.rawY, event.eventTime)
        return super.dispatchTouchEvent(event)
    }

    private fun reveal(): Bundle? {
        val smart = viewModel?.smartControl?.value ?: return null
        if (!smart.fullMotion || smart.reduceMotion || !ValueAnimator.areAnimatorsEnabled()) return null
        val side = (ICON_DP * resources.displayMetrics.density).toInt()
        return launchOrigin.reveal(window.decorView, SystemClock.uptimeMillis(), side)
    }

    private fun sayCouldNotOpen(
        @StringRes message: Int,
    ) = Toast.makeText(this, getString(message), Toast.LENGTH_SHORT).show()

    private fun withAppUnlocked(
        packageName: String,
        action: () -> Unit,
    ) {
        val vm = viewModel ?: return
        prompter.beforeOpening(packageName) {
            vm.markAppOpened(packageName)
            action()
        }
    }

    private companion object {
        const val RESUME_RELOCK_THRESHOLD_MS = 30_000L
    }
}

/** A Home press; a new instance each time, so pressing Home twice still triggers twice. [cameBack]: the launcher wasn't in sight. */
class HomeRequest(
    val animate: Boolean,
    val cameBack: Boolean = false,
)
