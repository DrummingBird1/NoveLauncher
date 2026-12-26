package com.ailauncher.app.data

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ailauncher.app.data.db.NotificationDao
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * v6 feature #15: Captures notifications to show unread badges on app icons.
 * v8 FIX: onNotificationRemoved now decrements, and onListenerConnected
 * reconciles the DB with the current active set so badges don't drift up
 * forever when notifications are dismissed from elsewhere.
 *
 * User must grant notification listener permission manually.
 * This runs as a bound service — automatically managed by Android.
 */
@AndroidEntryPoint
class LauncherNotificationListener : NotificationListenerService() {
    @Inject lateinit var notificationDao: NotificationDao

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // One at a time: each count reads the shade when its turn comes, so the last one is right.
    private val writes = Mutex()

    /** The packages whose count is about to start; [ALL] for every package. */
    private val waiting: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override fun onListenerConnected() {
        super.onListenerConnected()
        reconcileActive()
    }

    override fun onDestroy() {
        // v8 FIX: previously the SupervisorJob lived forever even after Android
        // tore down the service (e.g. when the user revokes notification access),
        // leaking the IO dispatcher slot. Cancel on destroy.
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.isOngoing) return // skip persistent notifications
        val pkg = sbn.packageName ?: return
        // v20: counted, not added up: this is also called for every update of a notification
        // that is already there. This one is in the shade by now, unless it is gone again.
        withActive(pkg) { active -> notificationDao.recount(pkg, active.postTimesOf(pkg), notifiedAt = System.currentTimeMillis()) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Re-reconcile rather than decrement blindly: a single package may have
        // many active notifications, and removal can be triggered by the OS,
        // the originating app, or the user. Counting from the active set is
        // the only way to stay correct.
        reconcileActive()
    }

    /**
     * Walks [getActiveNotifications] (excluding ongoing) and rewrites the unread
     * count for every package — both those with active notifications and those
     * tracked in DB whose notifications have all been dismissed. This is what
     * keeps badges in sync after the user clears the shade outside our control.
     */
    private fun reconcileActive() =
        withActive(ALL) { active ->
            val packages = active.filterNot { it.isOngoing }.mapNotNull { it.packageName }.toSet()
            // Zero out anything currently tracked that no longer has notifications.
            notificationDao
                .getAppsWithUnread()
                .filter { it !in packages }
                .forEach { notificationDao.clearUnread(it) }
            // Update counts for currently active.
            packages.forEach { notificationDao.recount(it, active.postTimesOf(it)) }
        }

    /**
     * Runs [write] with what is in the shade now; not at all when the system isn't connected to the listener.
     * "Clear all" and a chat that keeps updating call this many times in a row: while one write for the
     * same [what] is still waiting to start, it does for all of them.
     */
    private fun withActive(
        what: String,
        write: suspend (List<StatusBarNotification>) -> Unit,
    ) {
        if (!waiting.add(what)) return
        scope.launch {
            delay(BURST_MS)
            waiting.remove(what) // before the shade is read, so that whatever comes later is counted again
            writes.withLock {
                try {
                    activeNotifications?.let { write(it.toList()) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Notification counts could not be updated")
                }
            }
        }
    }

    private fun List<StatusBarNotification>.postTimesOf(packageName: String): List<Long> =
        filter { it.packageName == packageName && !it.isOngoing }.distinctBy { it.key }.map { it.postTime }

    companion object {
        private const val BURST_MS = 300L
        private const val ALL = ""

        /**
         * Called by LauncherActivity when the user launches an app.
         * Resets the unread count for that package.
         */
        suspend fun markAppOpened(
            dao: NotificationDao,
            packageName: String,
        ) {
            dao.markOpened(packageName, System.currentTimeMillis())
        }
    }
}
