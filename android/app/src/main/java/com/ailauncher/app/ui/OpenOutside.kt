package com.ailauncher.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import com.ailauncher.app.R
import timber.log.Timber

/*
 * v20: the one way to open a screen of another app or of the system. A phone may have no
 * browser, dialer or mail app, and a maker may leave a settings screen out; an unguarded
 * startActivity then crashed the home app.
 */

/** Opens the first of [choices] that something on the phone can open, or says that nothing can. */
fun Context.openOutside(vararg choices: Intent) {
    if (choices.none(::tryOpenOutside)) sayNothingOpens()
}

fun Context.openLink(url: String) = openOutside(viewIntent(url))

/** In a task of its own: a page must not open inside the home app's task, where Home would close it. */
fun viewIntent(url: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** The same for a system screen that hands back a result, such as the photo picker. */
fun <I> Context.openOutside(
    launcher: ActivityResultLauncher<I>,
    input: I,
) {
    if (!tryOpenOutside(launcher, input)) sayNothingOpens()
}

fun <I> tryOpenOutside(
    launcher: ActivityResultLauncher<I>,
    input: I,
): Boolean = started { launcher.launch(input) }

/** Without the message: for a screen the user didn't ask for just now. */
fun Context.tryOpenOutside(intent: Intent): Boolean {
    val fromActivity = generateSequence(this) { (it as? ContextWrapper)?.baseContext }.any { it is Activity }
    if (!fromActivity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return started { startActivity(intent) }
}

fun Context.sayNothingOpens() = Toast.makeText(this, getString(R.string.nothing_opens_this), Toast.LENGTH_SHORT).show()

// Not only ActivityNotFoundException: a link from a feed or a screen that isn't exported
// is refused with a SecurityException or a FileUriExposedException.
private inline fun started(start: () -> Unit): Boolean =
    try {
        start()
        true
    } catch (e: Exception) {
        Timber.w(e, "Nothing could open this")
        false
    }
