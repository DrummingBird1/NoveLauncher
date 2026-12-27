package com.ailauncher.app.ui.lock

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.fragment.app.FragmentActivity
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.security.BiometricHelper
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class CredentialPrompterTest {
    @get:Rule val composeRule = createComposeRule()

    private val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    private val methods = LockScope.entries.associateWith { LockMethod.NONE }.toMutableMap()
    private val opened = mutableSetOf<LockScope>()
    private val locks = mockk<AppLockManager>()
    private val prompter = CredentialPrompter(activity, locks, mockk<BiometricHelper> { every { hasPhoneLock() } returns false })
    private var taken = 0

    @Before fun setUp() {
        coEvery { locks.methodOf(any()) } answers { methods.getValue(firstArg()) }
        coEvery { locks.mayChange(any()) } answers { methods.getValue(firstArg()) == LockMethod.NONE || firstArg() in opened }
        coEvery { locks.lockoutRemainingMs(any()) } returns 0L
        coEvery { locks.verify(any(), any()) } answers { secondArg<String>() == "2468" }
        every { locks.allowChanges(any()) } answers { opened += firstArg<LockScope>() }
        composeRule.setContent { prompter.Dialogs() }
    }

    private fun answer(
        message: Int,
        code: String,
    ) {
        composeRule.onNodeWithText(activity.getString(message)).assertExists()
        composeRule.onNodeWithTag("code_field").performTextInput(code)
        composeRule.onNodeWithText(activity.getString(R.string.action_ok)).performClick()
        composeRule.waitForIdle()
    }

    @Test fun `the lock codes leave the phone only after each of them was typed`() {
        methods[LockScope.APPS] = LockMethod.PIN
        methods[LockScope.LAUNCHER] = LockMethod.FINGERPRINT // has no code
        methods[LockScope.PERSONAL_ZONE] = LockMethod.PIN

        composeRule.runOnIdle { prompter.beforeTakingCodes { taken++ } }
        answer(R.string.backup_confirm_apps, "0000")
        answer(R.string.auth_wrong_try_again, "2468")
        assertEquals(0, taken)
        answer(R.string.backup_confirm_zone, "2468")

        assertEquals(1, taken)
    }

    @Test fun `a lock is asked for once, even when the last one is forgotten meanwhile`() {
        methods[LockScope.APPS] = LockMethod.PIN
        methods[LockScope.PERSONAL_ZONE] = LockMethod.PIN
        // Android 8 and 9: the phone's lock covers Settings, which then forgets what was opened.
        every { locks.allowChanges(any()) } answers {
            opened.clear()
            opened += firstArg<LockScope>()
        }

        composeRule.runOnIdle { prompter.beforeTakingCodes { taken++ } }
        answer(R.string.backup_confirm_apps, "2468")
        answer(R.string.backup_confirm_zone, "2468")

        assertEquals(1, taken)
    }

    @Test fun `the zone's notes are asked for even when its code is lost`() {
        methods[LockScope.PERSONAL_ZONE] = LockMethod.FINGERPRINT

        composeRule.runOnIdle { prompter.beforeTakingCodes { taken++ } }
        composeRule.waitForIdle()

        // This phone has no lock of its own any more, so it opens without a question, but through the lock.
        assertEquals(setOf(LockScope.PERSONAL_ZONE), opened)
        assertEquals(1, taken)
    }

    @Test fun `without a code there is nothing to ask`() {
        composeRule.runOnIdle { prompter.beforeTakingCodes { taken++ } }
        composeRule.waitForIdle()

        assertEquals(1, taken)
    }
}
