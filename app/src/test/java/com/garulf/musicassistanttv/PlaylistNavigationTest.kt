package com.garulf.musicassistanttv

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaylistNavigationTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    @Test
    fun chooseOneTrackAndRetraceQueuePlayerPlaylistAndHome() {
        awaitPreview()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        screen.onNodeWithContentDescription("Play now").assertIsFocused()
        screen.onNodeWithContentDescription("Options for Slow Drift").assertIsDisplayed()
        press(Key.DirectionDown)
        screen.onNodeWithContentDescription("Options for Open Road").assertIsFocused()
        press(Key.DirectionDown)
        screen.onNodeWithContentDescription("Options for Late Session").assertIsFocused()
        val file = File("build/reports/tv/playlist.png")
        file.parentFile?.mkdirs()
        val bitmap = screen.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        press(Key.DirectionCenter)
        screen.onNode(hasContentDescription("Play now") and isFocused()).performClick()
        screen.onNodeWithContentDescription("Queue item 1, Late Session").assertIsSelected()
        screen.onNodeWithContentDescription("Queue").performClick()
        screen.onNodeWithText("1 track").assertIsDisplayed()
        back()
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
        back()
        screen.onNodeWithContentDescription("Options for Late Session").assertIsFocused()
        back()
        screen.onNodeWithText("Coastal Drive").assertIsFocused()
    }

    @Test
    fun playlistInListViewCanBeFavoritedAndQueuedWithoutReplacingPlayback() {
        awaitPreview()
        screen.onNodeWithContentDescription("Library").performClick()
        screen.onNodeWithContentDescription("Playlists").performClick()
        screen.onNodeWithContentDescription("List view").performClick()
        screen.onNodeWithContentDescription("Options for Coastal Drive").performClick()
        screen.onNodeWithContentDescription("Add to favorites").performClick()
        screen.onNodeWithContentDescription("Remove from favorites").assertIsDisplayed()
        screen.onNodeWithContentDescription("Add to queue").performClick()
        back()
        screen.onNodeWithContentDescription("Options for Coastal Drive").assertIsFocused()
        screen.onNodeWithContentDescription("Favorites").performClick()
        screen.onAllNodesWithContentDescription("Playlists").onLast().performClick()
        screen.onNodeWithContentDescription("Options for Coastal Drive").performClick()
        screen.onNodeWithContentDescription("Options for Open Road").assertIsDisplayed()
        screen.onNodeWithContentDescription("Remove from favorites").performClick()
        back()
        screen.onNodeWithContentDescription("Options for Coastal Drive").assertDoesNotExist()
        screen.onNodeWithContentDescription("Queue").performClick()
        screen.onNodeWithText("12 tracks").assertIsDisplayed()
        screen.onNodeWithContentDescription("Play Beyond the Tide").assertIsDisplayed()
    }

    @Test
    fun searchResultReturnsToTheSamePlaylistAfterQueueingOneTrack() {
        awaitPreview()
        screen.onNodeWithContentDescription("Search").performClick()
        screen.onNode(hasSetTextAction()).performTextInput("coast")
        screen.mainClock.advanceTimeBy(500)
        screen.onNodeWithText("Coastal Drive").performClick()
        screen.onNodeWithContentDescription("Options for Slow Drift").performClick()
        screen.onNode(hasContentDescription("Add to queue") and hasAnyAncestor(isDialog())).performClick()
        screen.onNode(isDialog()).assertDoesNotExist()
        screen.onNodeWithText("Added to queue").assertIsDisplayed()
        back()
        screen.onNodeWithText("Coastal Drive").assertIsFocused()
        screen.onNode(hasSetTextAction()).assertTextContains("coast")
        screen.onNodeWithContentDescription("Queue").performClick()
        screen.onNodeWithText("10 tracks").assertIsDisplayed()
    }

    private fun press(key: Key) {
        screen.onNode(isFocused()).performKeyInput { pressKey(key) }
    }

    private fun back() {
        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }
    }

    private fun awaitPreview() {
        screen.waitUntil(15_000) { screen.onAllNodesWithText("Preview mode").fetchSemanticsNodes().isNotEmpty() }
        screen.waitForIdle()
    }
}
