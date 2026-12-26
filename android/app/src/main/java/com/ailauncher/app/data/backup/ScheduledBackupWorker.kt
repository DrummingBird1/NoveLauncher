package com.ailauncher.app.data.backup

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ailauncher.app.AILauncherApp
import com.ailauncher.app.AppLocales
import com.ailauncher.app.R
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.models.BackupDestination
import com.ailauncher.app.domain.models.BackupSchedule
import com.ailauncher.app.domain.models.BackupSettings
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

/**
 * v6 feature: Scheduled backup worker.
 * WorkManager job that runs on the configured schedule (daily/weekly/monthly)
 * and performs backup to the configured destination.
 */
@HiltWorker
class ScheduledBackupWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val backupManager: BackupManager,
        private val settingsRepo: SettingsRepository,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val lastAttempt = runAttemptCount + 1 >= MAX_ATTEMPTS
            // Settings that can't be read don't say that automatic backup is off.
            val settings = settingsRepo.backupOrNull() ?: return if (lastAttempt) Result.failure() else Result.retry()
            if (settings.activeSchedule == BackupSchedule.MANUAL) return Result.success()
            val result = backupManager.backup(settings.autoBackupDestination)
            if (result !is BackupManager.BackupResult.Error) return Result.success()
            // The server may just be out of reach. The next scheduled run comes either way.
            if (!lastAttempt) return Result.retry()
            notifyFailure(result.message)
            return Result.failure()
        }

        /** Previously silent — a scheduled backup could fail indefinitely with no
         *  user-visible signal beyond a stale lastBackupTimestamp nobody checks. */
        private fun notifyFailure(message: String) {
            try {
                val notification =
                    NotificationCompat
                        .Builder(applicationContext, AILauncherApp.BACKUP_CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_launcher_monochrome)
                        .setContentTitle(AppLocales.wrap(applicationContext).getString(R.string.notification_backup_failed_title))
                        .setContentText(message)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                        .setAutoCancel(true)
                        .build()
                NotificationManagerCompat.from(applicationContext).notify(BACKUP_FAILURE_NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                // POST_NOTIFICATIONS not granted (API 33+, no runtime request flow yet) —
                // same silent outcome as before this feature existed, not a regression.
            }
        }

        companion object {
            const val WORK_NAME = "scheduled_backup"
            private const val BACKUP_FAILURE_NOTIFICATION_ID = 2001

            private const val MAX_ATTEMPTS = 3

            /**
             * Keeps WorkManager in step with the settings for as long as the process lives, however
             * they change: in Settings, by a restore, by a reset. WorkManager is left alone at a
             * start with nothing scheduled, which is most of them.
             */
            suspend fun follow(
                context: Context,
                settings: Flow<BackupSettings>,
            ) = settings
                .map { it.activeSchedule to it.autoBackupDestination }
                .distinctUntilChanged()
                .collectIndexed { index, (schedule, destination) ->
                    if (index > 0 || schedule != BackupSchedule.MANUAL) schedule(context, schedule, destination)
                }

            private fun schedule(
                context: Context,
                schedule: BackupSchedule,
                destination: BackupDestination,
            ) {
                val wm = WorkManager.getInstance(context)
                if (schedule == BackupSchedule.MANUAL) {
                    wm.cancelUniqueWork(WORK_NAME)
                    return
                }
                val interval =
                    when (schedule) {
                        BackupSchedule.DAILY -> 1L
                        BackupSchedule.WEEKLY -> 7L
                        BackupSchedule.MONTHLY -> 30L
                        BackupSchedule.MANUAL -> return
                    }
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(
                            if (destination == BackupDestination.LOCAL) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED,
                        ).setRequiresBatteryNotLow(true)
                        .build()
                val request =
                    PeriodicWorkRequestBuilder<ScheduledBackupWorker>(interval, TimeUnit.DAYS)
                        .setConstraints(constraints)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                        .build()
                wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
        }
    }
