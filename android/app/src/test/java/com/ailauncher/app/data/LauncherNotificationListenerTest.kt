package com.ailauncher.app.data

import android.app.Application
import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.db.LauncherDatabase
import com.ailauncher.app.data.db.NotificationDao
import com.ailauncher.app.data.db.NotificationEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LauncherNotificationListenerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(app, LauncherDatabase::class.java).build()
    private val dao = db.notificationDao()
    private val listener = LauncherNotificationListener().apply { notificationDao = dao }

    @After fun close() = db.close()

    @Suppress("DEPRECATION")
    private fun notification(
        id: Int,
        pkg: String = "com.chat",
        ongoing: Boolean = false,
    ): StatusBarNotification {
        val n = Notification().apply { if (ongoing) flags = Notification.FLAG_ONGOING_EVENT }
        return StatusBarNotification(pkg, pkg, id, null, 10_001, 0, 0, n, Process.myUserHandle(), System.currentTimeMillis())
    }

    /** What the system does: the notification is in the shade (once, however often it is posted), then the listener hears of it. */
    private fun post(sbn: StatusBarNotification): Unit =
        runBlocking {
            listener.cancelNotification(sbn.key)
            shadowOf(listener).addActiveNotification(sbn)
            delay(2) // so that this write can be told from the one before it
            val before = System.currentTimeMillis()
            listener.onNotificationPosted(sbn)
            withTimeout(10_000) { while ((dao.get(sbn.packageName)?.lastNotificationTime ?: 0L) < before) delay(5) }
        }

    /** The user swipes it away, or its app takes it back. */
    private fun remove(sbn: StatusBarNotification): Unit =
        runBlocking {
            listener.cancelNotification(sbn.key)
            listener.onNotificationRemoved(sbn)
            withTimeout(10_000) { while (unreadOf(sbn.packageName) != 0) delay(5) }
        }

    private fun open(pkg: String = "com.chat") =
        runBlocking {
            delay(2)
            LauncherNotificationListener.markAppOpened(dao, pkg)
            delay(2)
        }

    private suspend fun unreadOf(pkg: String) = dao.get(pkg)?.unreadCount

    private fun unread(pkg: String = "com.chat") = runBlocking { unreadOf(pkg) }

    @Test fun `an updated notification counts once`() {
        repeat(3) { post(notification(id = 1)) }

        assertEquals(1, unread())
    }

    @Test fun `each notification of an app counts`() {
        post(notification(id = 1))
        post(notification(id = 2))
        post(notification(id = 2))

        assertEquals(2, unread())
    }

    @Test fun `ongoing notifications don't count`() {
        shadowOf(listener).addActiveNotification(notification(id = 7, ongoing = true))
        post(notification(id = 1))

        assertEquals(1, unread())
    }

    @Test fun `a badge cleared by opening its app stays away when another app notifies`() {
        post(notification(id = 1))
        open()

        post(notification(id = 1, pkg = "com.mail"))

        assertEquals(0, unread("com.chat"))
        assertEquals(1, unread("com.mail"))
    }

    @Test fun `and it stays away when the notification of another app goes`() {
        val mail = notification(id = 1, pkg = "com.mail")
        post(notification(id = 1))
        post(mail)
        open()

        remove(mail)

        assertEquals(0, unread("com.chat"))
    }

    @Test fun `after opening an app only what is newer counts`() {
        post(notification(id = 1))
        post(notification(id = 2))
        open()

        post(notification(id = 3))
        assertEquals(1, unread())

        post(notification(id = 1)) // an old conversation with a new message
        assertEquals(2, unread())
    }

    @Test fun `a badge that went with its notifications doesn't count as an opened app`() {
        val only = notification(id = 1)
        post(only)
        remove(only)

        assertEquals(0L, runBlocking { dao.get("com.chat")?.lastOpenedTime })
    }

    @Test fun `when the app was opened is kept`() {
        runBlocking { dao.upsert(NotificationEntity("com.chat", unreadCount = 0, lastOpenedTime = 1234L)) }

        post(notification(id = 1))

        assertEquals(1234L, runBlocking { dao.get("com.chat")?.lastOpenedTime })
    }

    @Test fun `clearing the whole shade counts once`() {
        val all = (1..20).map { notification(id = it) }
        all.forEach { shadowOf(listener).addActiveNotification(it) }
        post(notification(id = 21))
        var counts = 0
        listener.notificationDao =
            object : NotificationDao by dao {
                override suspend fun getAppsWithUnread(): List<String> {
                    counts++
                    return dao.getAppsWithUnread()
                }
            }

        (all + notification(id = 21)).forEach {
            listener.cancelNotification(it.key)
            listener.onNotificationRemoved(it)
        }
        runBlocking { withTimeout(10_000) { while (unreadOf("com.chat") != 0) delay(5) } }

        assertEquals(1, counts)
    }
}
