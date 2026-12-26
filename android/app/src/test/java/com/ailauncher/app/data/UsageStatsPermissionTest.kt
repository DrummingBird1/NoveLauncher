package com.ailauncher.app.data

import android.app.AppOpsManager
import android.app.Application
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class UsageStatsPermissionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun access(mode: Int) =
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)

    @Test fun `usage access is known on a phone with no statistics yet`() {
        access(AppOpsManager.MODE_ALLOWED)
        assertTrue(UsageStatsRepository(app).hasPermission())

        access(AppOpsManager.MODE_IGNORED)
        assertFalse(UsageStatsRepository(app).hasPermission())
    }

    @Test fun `never asked means no`() {
        access(AppOpsManager.MODE_DEFAULT)
        assertFalse(UsageStatsRepository(app).hasPermission())
    }
}
