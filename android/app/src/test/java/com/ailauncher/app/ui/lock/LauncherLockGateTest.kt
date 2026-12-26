package com.ailauncher.app.ui.lock

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.security.AppLockManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The launcher lock on screen; AppLockManagerTest covers what is behind it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class LauncherLockGateTest {
    @get:Rule val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val locked = MutableStateFlow(true)
    private var waitMs = 0L
    private val locks = mockk<AppLockManager>()
    private val prompter = mockk<CredentialPrompter>(relaxed = true)

    private val unlock = context.getString(R.string.action_unlock)
    private val phoneLock = context.getString(R.string.lock_use_phone_lock)

    @Before fun setUp() {
        every { locks.launcherLocked } returns locked
        every { locks.unlockLauncher() } answers { locked.value = false }
        coEvery { locks.verify(LockScope.LAUNCHER, any()) } answers { secondArg<String>() == "1357" }
        coEvery { locks.lockoutRemainingMs(LockScope.LAUNCHER) } answers { waitMs }
        every { prompter.hasPhoneLock } returns true
    }

    private fun show(method: LockMethod) =
        composeRule.setContent {
            LauncherLockGate(method, locks, prompter) {
                var taps by rememberSaveable { mutableIntStateOf(0) }
                Column {
                    Text("home $taps")
                    Button(onClick = { taps++ }) { Text("tap") }
                }
            }
        }

    @Test fun `without a launcher lock the home screen just shows`() {
        show(LockMethod.NONE)

        composeRule.onNodeWithText("home 0").assertExists()
    }

    @Test fun `a lock that is set or restored while the launcher is open doesn't close it at once`() {
        var method by mutableStateOf(LockMethod.NONE)
        composeRule.setContent { LauncherLockGate(method, locks, prompter) { Text("home") } }

        method = LockMethod.PIN
        composeRule.onNodeWithText("home").assertExists()

        locked.value = true // the screen went off
        composeRule.onNodeWithText("home").assertDoesNotExist()
    }

    @Test fun `nothing of the home screen exists until the right code`() {
        show(LockMethod.PIN)
        composeRule.onNodeWithText("home 0").assertDoesNotExist()

        composeRule.onNodeWithTag("code_field").performTextInput("0000")
        composeRule.onNodeWithText(unlock).performClick()
        composeRule.onNodeWithText(context.getString(R.string.auth_wrong_try_again)).assertExists()
        composeRule.onNodeWithText("home 0").assertDoesNotExist()

        composeRule.onNodeWithTag("code_field").performTextInput("1357")
        composeRule.onNodeWithText(unlock).performClick()
        composeRule.onNodeWithText("home 0").assertExists()
    }

    @Test fun `what the user was doing is there after unlocking`() {
        locked.value = false
        show(LockMethod.PIN)
        composeRule.onNodeWithText("tap").performClick()

        locked.value = true
        composeRule.onNodeWithText("home 1").assertDoesNotExist()

        locked.value = false
        composeRule.onNodeWithText("home 1").assertExists()
    }

    @Test fun `after too many attempts it says how long to wait`() {
        waitMs = 29_500
        composeRule.mainClock.autoAdvance = false
        show(LockMethod.PASSWORD)
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.onNodeWithText(context.getString(R.string.lock_wait, "00:30")).assertExists()
        composeRule.onNodeWithText(unlock).assertIsNotEnabled()
    }

    @Test fun `the phone's own lock is offered only when there is one`() {
        show(LockMethod.PIN)
        composeRule.onNodeWithText(phoneLock).performClick()
        verify { prompter.askPhoneLock(LockScope.LAUNCHER, any(), any()) }
    }

    @Test fun `no phone lock, no such button`() {
        every { prompter.hasPhoneLock } returns false
        show(LockMethod.PIN)
        composeRule.onNodeWithText(phoneLock).assertDoesNotExist()
    }

    @Test fun `a biometric lock asks by itself, once`() {
        show(LockMethod.FINGERPRINT)
        composeRule.waitForIdle()

        verify(exactly = 1) { prompter.askPhoneLock(LockScope.LAUNCHER, any(), any()) }
        composeRule.onNodeWithTag("code_field").assertDoesNotExist()
    }
}
