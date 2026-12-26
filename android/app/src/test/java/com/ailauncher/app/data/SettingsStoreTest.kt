package com.ailauncher.app.data

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.domain.models.AppearanceSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A settings file that can't be read must not crash the home app at every start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var file: File
    private val copies get() = File(tmp.root, CORRUPT_COPIES_DIR).listFiles().orEmpty().sortedBy { it.name }

    // Not a protobuf message: the first tag has an invalid wire type.
    private val garbage = ByteArray(64) { 0xFF.toByte() }

    @Before fun setUp() {
        file = File(tmp.root, "launcher_settings.preferences_pb")
    }

    /** One process: its own store on the same file, closed at the end as DataStore demands. */
    private fun <T> process(block: suspend (SettingsRepository) -> T): T =
        runBlocking {
            val job = Job()
            val store: DataStore<Preferences> = settingsStore(CoroutineScope(Dispatchers.IO + job)) { file }
            try {
                block(SettingsRepository(ApplicationProvider.getApplicationContext(), store))
            } finally {
                job.cancelAndJoin()
            }
        }

    @Test fun `a corrupt file gives the defaults, and saving works again`() {
        file.writeBytes(garbage)

        process { repo ->
            assertEquals(AppearanceSettings(), repo.appearanceFlow.first())
            repo.saveAppearance(AppearanceSettings(iconSizeDp = 72))
        }

        assertEquals(72, process { it.appearanceFlow.first().iconSizeDp })
    }

    @Test fun `the corrupt file is kept beside the new one`() {
        file.writeBytes(garbage)

        process { it.appearanceFlow.first() }

        assertEquals(1, copies.size)
        assertArrayEquals(garbage, copies.single().readBytes())
    }

    @Test fun `only the newest copies are kept`() {
        repeat(MAX_CORRUPT_COPIES + 2) { round ->
            file.writeBytes(garbage + round.toByte())
            process { it.appearanceFlow.first() }
            Thread.sleep(5) // the copies are named by the clock
        }

        assertEquals(MAX_CORRUPT_COPIES, copies.size)
        assertEquals(listOf(2, 3, 4), copies.map { it.readBytes().last().toInt() })
    }

    @Test fun `a copy that can't be written doesn't stop the recovery`() {
        File(tmp.root, CORRUPT_COPIES_DIR).writeText("a file where the folder should be")
        file.writeBytes(garbage)

        assertEquals(AppearanceSettings(), process { it.appearanceFlow.first() })
    }

    @Test fun `a good file is left alone`() {
        process { it.saveAppearance(AppearanceSettings(iconSizeDp = 64)) }

        assertEquals(64, process { it.appearanceFlow.first().iconSizeDp })
        assertTrue(copies.isEmpty())
    }
}
