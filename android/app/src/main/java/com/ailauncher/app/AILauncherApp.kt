package com.ailauncher.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.StrictMode
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.ailauncher.app.data.backup.ScheduledBackupWorker
import com.ailauncher.app.security.AppLockManager
import dagger.hilt.android.HiltAndroidApp
import io.sentry.android.core.SentryAndroid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject

/**
 * v6: Hilt-managed application class with WorkManager factory integration
 * for scheduled backup jobs.
 * v8: AppWidgetHost moved into Hilt's SingletonComponent (see AppModule); no longer
 * accessed via AILauncherApp.instance from non-DI sites.
 * v9: Crash handler installed exactly once at Application start (Application.onCreate
 * runs once per process), instead of re-registering on every Activity recreation.
 */
@HiltAndroidApp
class AILauncherApp :
    Application(),
    Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var settingsRepoProvider: dagger.Lazy<com.ailauncher.app.data.SettingsRepository>

    @Inject lateinit var appLockManager: dagger.Lazy<AppLockManager>

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
            installStrictMode()
        }
        initSentry()
        installCrashHandler()
        applyConfiguredLanguage()
        createNotificationChannels()
        lockWhenScreenTurnsOff()
        followBackupSchedule()
    }

    /** v20: until 10.x nothing ever called the scheduler, so an automatic backup never ran. */
    private fun followBackupSchedule() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ScheduledBackupWorker.follow(this@AILauncherApp, settingsRepoProvider.get().backupFlow)
            } catch (e: Exception) {
                Timber.w(e, "Could not follow the backup schedule")
            }
        }
    }

    /**
     * v20: for as long as the process lives, not only while an Activity of ours is in front:
     * the screen usually goes off over some other app.
     */
    private fun lockWhenScreenTurnsOff() {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context?,
                    intent: Intent?,
                ) = appLockManager.get().lockEverything()
            }
        registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    /**
     * v9.3: fully opt-in via the SENTRY_DSN build-time env var — same pattern
     * as release signing (see the sentryDsn comment in app/build.gradle.kts).
     * Nothing is sent anywhere unless a real DSN is supplied at build time; no
     * DSN is committed to this repo. Installed *before* installCrashHandler()
     * so this app's own handler (which does its own bookkeeping first) chains
     * through Sentry's handler rather than the other way around — Sentry still
     * sees every crash either way, since both handlers chain to whatever was
     * previously registered.
     */
    private fun initSentry() {
        val dsn = BuildConfig.SENTRY_DSN
        if (dsn.isBlank()) return
        try {
            SentryAndroid.init(this) { options ->
                options.dsn = dsn
                options.environment = if (BuildConfig.DEBUG) "debug" else "release"
                options.tracesSampleRate = 0.0 // crash/error reporting only, not perf tracing
            }
        } catch (e: Exception) {
            Timber.w(e, "Sentry init failed")
        }
    }

    /** No NotificationChannel existed anywhere in the app before v9.1 — this is
     *  the first, currently only used by ScheduledBackupWorker's failure alert. */
    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                BACKUP_CHANNEL_ID,
                getString(R.string.notification_channel_backup),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = getString(R.string.notification_channel_backup_desc) },
        )
    }

    /**
     * v9: debug-only, detect+log — never penaltyDeath, so a flagged violation shows
     * up in Logcat instead of crashing a dev build. Catches the kind of accidental
     * main-thread disk/network calls that slipped in during earlier refactors
     * (e.g. a stray SharedPreferences.commit() on Main).
     */
    private fun installStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy
                .Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy
                .Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }

    /**
     * Records uncaught exceptions to the repair counter, then chains to the
     * previous handler so Android still kills the process / shows the crash dialog.
     *
     * v9: previously this lived in LauncherActivity.onCreate, which meant:
     *  (a) on every recreation (config change, recreate()) we wrapped the previous
     *      handler, slowly building a chain that leaked Activity references; and
     *  (b) the recording path used runBlocking on whatever thread crashed —
     *      including the Main thread, where DataStore writes could deadlock if
     *      a coroutine on the Main dispatcher already held the file lock.
     *
     * Now: install once, off-Main, with a 2s budget so a slow disk can't hold the
     * crash dialog hostage.
     */
    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Timber.e(throwable, "Uncaught exception on ${thread.name}")
            // Record on a fresh background thread with a hard timeout. We never
            // want crash bookkeeping to block the OS from showing the ANR dialog.
            val recorder =
                Thread {
                    try {
                        runBlocking {
                            withTimeoutOrNull(2_000) {
                                settingsRepoProvider.get().recordCrash()
                            }
                        }
                    } catch (e: Exception) {
                        Timber.w(e, "Failed to record crash to settings")
                    }
                }
            recorder.start()
            try {
                recorder.join(2_000)
            } catch (_: InterruptedException) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * v8: Apply [com.ailauncher.app.domain.models.AppearanceSettings.appLanguage] at process
     * start. Empty string = follow system. Otherwise we pass an explicit tag like "he", "en",
     * etc. to [AppLocales].
     */
    private fun applyConfiguredLanguage() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tag =
                    settingsRepoProvider
                        .get()
                        .appearanceFlow
                        .first()
                        .appLanguage
                // On 13+ a blank tag leaves alone whatever the system per-app language
                // setting holds. Below 13 AppLocales keeps its own copy, which has to
                // follow the stored setting both ways (e.g. after a settings restore).
                if (tag.isBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return@launch
                AppLocales.apply(this@AILauncherApp, tag)
            } catch (e: Exception) {
                Timber.w(e, "Could not apply configured language")
            }
        }
    }

    override val workManagerConfiguration: Configuration
        get() =
            Configuration
                .Builder()
                .setWorkerFactory(workerFactory)
                .build()

    companion object {
        const val WIDGET_HOST_ID = 1024
        const val BACKUP_CHANNEL_ID = "backup_alerts"
    }
}
