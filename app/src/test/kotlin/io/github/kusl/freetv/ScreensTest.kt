package io.github.kusl.freetv

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.kusl.freetv.data.ThemeMode
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.ui.FreeTvApp
import io.github.kusl.freetv.ui.FreeTvTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<FreeTvApplication>()

    private fun text(id: Int) = application.getString(id)

    @Before
    fun open() = compose.setContent {
        FreeTvTheme(ThemeMode.Dark) {
            FreeTvApp(
                container = application.container,
                pictureInPicture = false,
                openPlayer = false,
                onPlayerOpened = {},
                onEnterPictureInPicture = {},
                onPictureInPictureSource = {},
            )
        }
    }

    @Test
    fun findsACountryWithoutTypingAccents() {
        compose.onNode(hasSetTextAction()).performTextInput("reun")
        compose.onNode(hasText("Réunion")).assertIsDisplayed()
    }

    @Test
    fun opensSettingsAndLogs() {
        compose.onNodeWithContentDescription(text(R.string.settings)).performClick()
        compose.onNodeWithText(text(R.string.logs)).performScrollTo().performClick()
        compose.onNode(hasText("Free TV dev", substring = true)).assertExists()
    }

    @Test
    fun showsRecentChannelsAndTheirDetails() {
        application.container.recordRecent(
            Channel("Example TV (720p)", "https://example.com/live.m3u8", provider = "iptv-org", id = "Example.invalid"),
        )
        compose.onNodeWithText(text(R.string.recent)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Example TV").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(text(R.string.details)).performClick()
        compose.onNodeWithText("example.com").assertExists()
        compose.onNodeWithText(text(R.string.details_none)).assertExists()
    }
}
