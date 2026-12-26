package com.ailauncher.app.ui.lock

import android.app.Application
import android.content.Context
import android.view.ContextThemeWrapper
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.LockMethod
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class CodeEntryTest {
    @get:Rule val composeRule = createComposeRule()

    private val check = CodeCheck({ it == "1357" }, { 0L })

    /** The Personal Zone starts a new "open" state each time the screen goes off. */
    @Test fun `the right code opens the zone also after everything locked again`() {
        composeRule.setContent {
            var relocks by remember { mutableIntStateOf(0) }
            var open by remember(relocks) { mutableStateOf(false) }
            val entry = rememberCodeEntry(check) { open = true }
            Column {
                Text(if (open) "open" else "closed")
                CodeField(entry, LockMethod.PIN)
                Button(onClick = { relocks++ }) { Text("screen off") }
                Button(onClick = { entry.submit() }) { Text("enter") }
            }
        }

        composeRule.onNodeWithText("screen off").performClick()
        composeRule.onNodeWithTag("code_field").performTextInput("1357")
        composeRule.onNodeWithText("enter").performClick()

        composeRule.onNodeWithText("open").assertExists()
    }

    /** What the biometric library shows on Android 8, where the system has no prompt of its own. */
    @Test fun `the app's theme can show an AppCompat dialog`() {
        val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext<Context>(), R.style.Theme_AILauncher)

        val dialog = AlertDialog.Builder(context).setTitle("fingerprint").show()

        assertTrue(dialog.isShowing)
    }
}
