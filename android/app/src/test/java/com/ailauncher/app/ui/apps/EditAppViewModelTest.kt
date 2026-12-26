package com.ailauncher.app.ui.apps

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.icons.IconPictures
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Pictures that were only tried out in the dialog must not stay on the phone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class EditAppViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val pictures = IconPictures(context)
    private val mail = AppInfo("mail", "Mail", null, AppCategory.UTILITIES, false, 0, 0, "mail.Main")
    private val look = AppLook(AppRef("mail", "mail.Main"))
    private lateinit var repo: SettingsRepository
    private lateinit var viewModel: EditAppViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repo = SettingsRepository(context, PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") })
        viewModel = EditAppViewModel(repo, mockk(), mockk(), pictures)
    }

    @After fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private suspend fun choose(color: Int): String {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        val file = tmp.newFile()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return viewModel.import(Uri.fromFile(file))!!
    }

    private suspend fun waitUntilGone(picture: String) = withTimeout(10_000) { while (pictures.load(picture) != null) delay(20) }

    @Test fun `closing the dialog deletes the picture that was tried out`() =
        runBlocking {
            val tried = choose(Color.RED)
            assertNotNull(pictures.load(tried))
            viewModel.cancel()
            waitUntilGone(tried)
        }

    @Test fun `saving keeps the last picture and deletes the one before it`() =
        runBlocking {
            val first = choose(Color.RED)
            val last = choose(Color.BLUE)
            viewModel.save(mail, look.withPicture(last))
            waitUntilGone(first)
            assertNotNull(pictures.load(last))
            assertEquals(listOf(look.withPicture(last)), repo.appLooksFlow.first().looks)

            viewModel.save(mail.copy(look = look.withPicture(last)), look)
            waitUntilGone(last)
        }
}
