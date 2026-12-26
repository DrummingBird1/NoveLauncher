package com.ailauncher.app.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.AppInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PersonalZoneAppsTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun `the zone says it is empty only once that is known`() {
        composeRule.mainClock.autoAdvance = false // the progress circle never comes to rest
        var apps by mutableStateOf<List<AppInfo>?>(null)
        composeRule.setContent { Column { ZoneApps(apps) } }
        val empty =
            composeRule.onNodeWithText(
                ApplicationProvider.getApplicationContext<Application>().getString(R.string.personal_zone_empty),
            )
        empty.assertDoesNotExist()

        apps = emptyList()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        empty.assertExists()
    }
}
