package com.ailauncher.app.ui.screens

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.backup.BackupManager
import com.ailauncher.app.data.backup.DriveClient
import com.ailauncher.app.domain.models.BackupDestination
import com.ailauncher.app.domain.models.BackupSchedule
import com.ailauncher.app.domain.models.BackupSettings
import com.ailauncher.app.domain.repository.ImportResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings → Backup → Restore from Google Drive, on the JVM: list the Drive
 * backups, pick an encrypted one, get asked for its password (wrong, then
 * right). BackupManager is mocked — DriveClientTest covers the HTTP side.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class BackupSectionDriveRestoreTest {
    @get:Rule val composeRule = createComposeRule()

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val envelope = "NVLBK1:c2FsdGl2Y2lwaGVydGV4dA=="
    private val driveFile = DriveClient.DriveFile("b1", "novelauncher_backup_2026-10-17_09-00-00.json", 0L)
    private val backupManager = mockk<BackupManager>(relaxed = true)

    @Before
    fun setUp() {
        // DriveAuth.connectedEmail() reads this; non-null = "connected".
        ctx
            .getSharedPreferences("cloud_auth", Context.MODE_PRIVATE)
            .edit()
            .putString("account_email", "someone@example.com")
            .commit()
        // Robolectric has no Google Play services; the real check would hide Drive.
        every { backupManager.isDriveAvailable() } returns true
        every { backupManager.listLocalBackups() } returns emptyList()
        coEvery { backupManager.listDriveBackups() } returns BackupManager.DriveResult.Success(listOf(driveFile))
        coEvery { backupManager.downloadDriveBackup(driveFile) } returns BackupManager.DriveResult.Success(envelope)
        coEvery { backupManager.restoreFromJson(envelope, any()) } returns BackupManager.RestoreResult(ImportResult.WRONG_PASSWORD)
        coEvery { backupManager.restoreFromJson(envelope, "right-password") } returns BackupManager.RestoreResult(ImportResult.OK)
    }

    @Test
    fun `encrypted Drive backup asks for its password and restores with it`() {
        composeRule.setContent {
            BackupSection(BackupSettings(), backupManager, onUpdate = {})
        }

        val show = ctx.getString(R.string.drive_restore_show)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(show))
        composeRule.onNodeWithText(show).performClick()
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(driveFile.name))
        composeRule.onNodeWithText(driveFile.name).performClick()
        composeRule.waitForIdle()

        // Blank Encryption password → the dialog asks, and nothing is restored yet.
        composeRule.onNodeWithText(ctx.getString(R.string.restore_password_title)).assertExists()
        coVerify(exactly = 0) { backupManager.restoreFromJson(any(), any()) }

        val passwordField = hasSetTextAction() and hasAnyAncestor(isDialog())
        val ok = hasText(ctx.getString(R.string.action_ok)) and hasAnyAncestor(isDialog())

        composeRule.onNode(passwordField).performTextReplacement("wrong-password")
        composeRule.onNode(ok).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ctx.getString(R.string.restore_password_wrong)).assertExists()

        composeRule.onNode(passwordField).performTextReplacement("right-password")
        composeRule.onNode(ok).performClick()
        composeRule.waitForIdle()

        coVerify { backupManager.restoreFromJson(envelope, "right-password") }
        assertTrue(
            "dialog should close after a successful restore",
            composeRule.onAllNodesWithText(ctx.getString(R.string.restore_password_title)).fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithText(ctx.getString(R.string.restore_success)).assertExists()
    }

    @Test
    fun `plain Drive backup restores without a password prompt`() {
        coEvery { backupManager.downloadDriveBackup(driveFile) } returns BackupManager.DriveResult.Success("""{"appearance":{}}""")
        coEvery { backupManager.restoreFromJson("""{"appearance":{}}""", "") } returns BackupManager.RestoreResult(ImportResult.OK)

        composeRule.setContent {
            BackupSection(BackupSettings(), backupManager, onUpdate = {})
        }

        val show = ctx.getString(R.string.drive_restore_show)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(show))
        composeRule.onNodeWithText(show).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(driveFile.name))
        composeRule.onNodeWithText(driveFile.name).performClick()
        composeRule.waitForIdle()

        coVerify { backupManager.restoreFromJson("""{"appearance":{}}""", "") }
        assertTrue(composeRule.onAllNodesWithText(ctx.getString(R.string.restore_password_title)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a restore that could not bring the locks says so`() {
        coEvery { backupManager.downloadDriveBackup(driveFile) } returns BackupManager.DriveResult.Success("{}")
        coEvery { backupManager.restoreFromJson("{}", "") } returns BackupManager.RestoreResult(ImportResult.OK_SET_LOCKS_AGAIN)
        composeRule.setContent { BackupSection(BackupSettings(), backupManager, onUpdate = {}) }

        val show = ctx.getString(R.string.drive_restore_show)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(show))
        composeRule.onNodeWithText(show).performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(driveFile.name))
        composeRule.onNodeWithText(driveFile.name).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(ctx.getString(R.string.restore_set_locks_again)) and hasAnyAncestor(isDialog())).assertExists()
    }

    @Test
    fun `a restore that brings a schedule asks to send notifications`() {
        coEvery { backupManager.downloadDriveBackup(driveFile) } returns BackupManager.DriveResult.Success("{}")
        coEvery { backupManager.restoreFromJson("{}", "") } returns BackupManager.RestoreResult(ImportResult.OK)
        val asked = mutableListOf<Any?>()
        val registry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    asked += input
                }
            }
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry = registry
            }
        val scheduled = BackupSettings(schedule = BackupSchedule.DAILY, autoBackupEnabled = true)
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                BackupSection(scheduled, backupManager, onUpdate = {})
            }
        }

        val show = ctx.getString(R.string.drive_restore_show)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(show))
        composeRule.onNodeWithText(show).performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(driveFile.name))
        composeRule.onNodeWithText(driveFile.name).performClick()
        composeRule.waitForIdle()
        assertTrue("not before the result was read", asked.isEmpty())
        composeRule.onNode(hasText(ctx.getString(R.string.action_ok)) and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<Any?>(Manifest.permission.POST_NOTIFICATIONS), asked)
    }

    @Test
    fun `a restore of a backup without the notes and the zone's apps says so`() {
        coEvery { backupManager.downloadDriveBackup(driveFile) } returns BackupManager.DriveResult.Success("{}")
        coEvery { backupManager.restoreFromJson("{}", "") } returns
            BackupManager.RestoreResult(ImportResult.OK, notesLeftOut = true, zoneAppsLeftOut = true)
        composeRule.setContent { BackupSection(BackupSettings(), backupManager, onUpdate = {}) }

        val show = ctx.getString(R.string.drive_restore_show)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(show))
        composeRule.onNodeWithText(show).performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(driveFile.name))
        composeRule.onNodeWithText(driveFile.name).performClick()
        composeRule.waitForIdle()
        for (text in listOf(R.string.restore_success, R.string.restore_notes_left_out, R.string.restore_zone_apps_left_out)) {
            composeRule.onNode(hasText(ctx.getString(text), substring = true) and hasAnyAncestor(isDialog())).assertExists()
        }
    }

    @Test
    fun `a backup that left the notes out says so`() {
        var result: BackupManager.BackupResult = BackupManager.BackupResult.Success("mine.json", notesLeftOut = true)
        coEvery { backupManager.backup(BackupDestination.LOCAL, "") } answers { result }
        composeRule.setContent { BackupSection(BackupSettings(), backupManager, onUpdate = {}) }

        val leftOut = hasText(ctx.getString(R.string.backup_notes_left_out), substring = true)
        val local = ctx.getString(BackupDestination.LOCAL.displayNameRes)
        composeRule.onNodeWithText(local).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(leftOut and hasText("mine.json", substring = true)).assertExists()

        result = BackupManager.BackupResult.Success("mine.json")
        composeRule.onNodeWithText(local).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(leftOut).assertDoesNotExist()
    }

    @Test
    fun `only a backup with a password waits for the Personal Zone's PIN`() {
        coEvery { backupManager.backup(any(), any()) } returns BackupManager.BackupResult.Success("mine.json")
        var waiting: (() -> Unit)? = null
        composeRule.setContent { BackupSection(BackupSettings(), backupManager, beforeFullBackup = { waiting = it }, onUpdate = {}) }

        val local = ctx.getString(BackupDestination.LOCAL.displayNameRes)
        composeRule.onNodeWithText(local).performClick()
        composeRule.waitForIdle()
        coVerify(exactly = 1) { backupManager.backup(BackupDestination.LOCAL, "") }
        assertNull(waiting)

        val label = ctx.getString(R.string.backup_password_label)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        composeRule.onNode(hasSetTextAction() and hasText(label)).performTextInput("secret")
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(local))
        composeRule.onNodeWithText(local).performClick()
        composeRule.waitForIdle()
        coVerify(exactly = 0) { backupManager.backup(any(), "secret") }

        composeRule.runOnIdle { waiting!!() }
        composeRule.waitForIdle()
        coVerify(exactly = 1) { backupManager.backup(BackupDestination.LOCAL, "secret") }
    }

    @Test
    fun `typing a NAS address keeps every letter while saving lags behind`() {
        var saved by mutableStateOf(BackupSettings())
        val waiting = mutableListOf<(BackupSettings) -> BackupSettings>()
        composeRule.setContent { BackupSection(saved, backupManager, onUpdate = { waiting += it }) }

        val label = ctx.getString(R.string.nas_address_label)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        val field = composeRule.onNode(hasSetTextAction() and hasText(label))
        field.performClick()
        field.performTextInput("h")
        field.performTextInput("t")
        saved = waiting.removeAt(0)(saved) // the first letter is saved only now
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ht").performTextInput("tps")
        composeRule.onNodeWithText("https").assertExists()
        waiting.forEach { saved = it(saved) }
        assertEquals("https", saved.nasAddress)
    }

    @Test
    fun `Drive is offered with Google Play services`() {
        composeRule.setContent {
            BackupSection(BackupSettings(), backupManager, onUpdate = {})
        }

        // Control for the test below: both sit on the first screen when Drive is offered.
        composeRule.onNodeWithText(ctx.getString(BackupDestination.GOOGLE_DRIVE.displayNameRes)).assertExists()
        composeRule.onNodeWithText(ctx.getString(R.string.drive_section_title)).assertExists()
    }

    @Test
    fun `Drive is hidden without Google Play services`() {
        every { backupManager.isDriveAvailable() } returns false

        composeRule.setContent {
            BackupSection(BackupSettings(), backupManager, onUpdate = {})
        }

        // Destinations: Local and NAS stay, Drive and its account card are gone.
        composeRule.onNodeWithText(ctx.getString(BackupDestination.LOCAL.displayNameRes)).assertExists()
        composeRule.onNodeWithText(ctx.getString(BackupDestination.NAS.displayNameRes)).assertExists()
        composeRule.onAllNodesWithText(ctx.getString(BackupDestination.GOOGLE_DRIVE.displayNameRes)).assertCountEquals(0)
        composeRule.onAllNodesWithText(ctx.getString(R.string.drive_section_title)).assertCountEquals(0)

        // Restore: the local list is there, the Drive list (which would follow it) isn't,
        // even though an account is still recorded as connected.
        val noBackups = ctx.getString(R.string.no_backups)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(noBackups))
        composeRule.onNodeWithText(noBackups).assertExists()
        composeRule.onAllNodesWithText(ctx.getString(R.string.drive_restore_show)).assertCountEquals(0)
        composeRule.onAllNodesWithText(ctx.getString(BackupDestination.GOOGLE_DRIVE.displayNameRes)).assertCountEquals(0)
    }
}
