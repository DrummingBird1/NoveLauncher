package com.ailauncher.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.GuardedApps

/**
 * v20: opens a page from a home block, once [unlock] has let the user into the app that shows it.
 * In a task of its own: in the home app's task the next Home press would close it, with whatever
 * was being written there.
 */
internal fun Context.openBehindLock(
    intent: Intent,
    guarded: GuardedApps,
    unlock: (packageName: String, open: () -> Unit) -> Unit,
) {
    val target = intent.resolveActivity(packageManager)?.packageName ?: return sayNothingOpens()
    val handlers = packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
    val app = guarded.appToUnlock(target, handlers)
    if (app == null) {
        Toast.makeText(this, getString(R.string.block_app_hidden), Toast.LENGTH_SHORT).show()
        return
    }
    unlock(app) {
        // Not through openOutside, which logs: these exceptions quote the intent, and with it the event.
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            sayNothingOpens()
        } catch (_: SecurityException) {
            sayNothingOpens()
        }
    }
}
