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
class TvNavigationTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    @Test
    fun remoteMovesFocusAndControlsPlayback() {
        awaitPreview()
        val pause = screen.onNodeWithContentDescription("Pause")
        screenshot("home")
        pause.assertIsFocused()
        pause.performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNodeWithContentDescription("Play").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        screen.onNodeWithContentDescription("Next track").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNodeWithText("Slow Drift").assertIsDisplayed()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.MediaPrevious) }
        screen.onNodeWithText("Beyond the Tide").assertIsDisplayed()
    }

    @Test
    fun libraryOpensActionsAndQueueAndBackReturnsHome() {
        awaitPreview()
        screen.onNodeWithContentDescription("Library").performClick()
        screen.onNodeWithText("Mira Vale").assertIsDisplayed()
        screenshot("library")
        screen.onNodeWithContentDescription("Albums").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNodeWithContentDescription("Play now").assertIsFocused()
        screen.onNodeWithContentDescription("Add to queue").performClick()
        screen.onNodeWithContentDescription("Queue").performClick()
        screen.onNodeWithText("10 tracks").assertIsDisplayed()
        screenshot("queue")
        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
    }

    @Test
    fun changingPlayerThenSearchingPlaysOnSelectedOutput() {
        awaitPreview()
        screen.onNodeWithContentDescription("Choose player").performClick()
        screen.onNodeWithContentDescription("Office").performClick()
        screen.onNodeWithContentDescription("Play").assertIsDisplayed()
        screen.onNodeWithText("Office").assertIsDisplayed()
        screen.onNodeWithContentDescription("Search").performClick()
        screen.onNode(hasSetTextAction()).performTextInput("tide")
        screen.mainClock.advanceTimeBy(500)
        screen.onNodeWithText("Beyond the Tide").performClick()
        screen.onNodeWithText("On Office").assertIsDisplayed()
        screen.onNodeWithContentDescription("Play now").performClick()
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
    }

    @Test
    fun setupRejectsHttpAndReturnsToPreview() {
        awaitPreview()
        screen.onNodeWithContentDescription("Connect server").performClick()
        val fields = screen.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("http://music.local")
        fields[1].performTextInput("test-input")
        screen.onNodeWithContentDescription("Connect").performClick()
        screen.onNodeWithText("Use an HTTPS address", substring = true).assertIsDisplayed()
        screen.onNodeWithContentDescription("Cancel").performClick()
        screen.onNodeWithText("Preview mode").assertIsDisplayed()
    }

    @Test
    fun dpadSeeksAndReturnsToControls() {
        awaitPreview()
        screen.onNodeWithContentDescription("Pause").performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionUp)
        }
        val start = elapsedSeconds()
        screen.onNodeWithContentDescription("Seek ten seconds with left or right").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        screen.onNodeWithText(timeLabel(start + 10)).assertIsDisplayed()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        screen.onNode(isFocused()).assertHasClickAction()
    }

    private fun elapsedSeconds(): Int {
        val label = screen.onNodeWithTag("elapsed").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
        val (minutes, seconds) = label.split(":").map(String::toInt)
        return minutes * 60 + seconds
    }

    private fun awaitPreview() {
        screen.waitUntil(15_000) { screen.onAllNodesWithText("Preview mode").fetchSemanticsNodes().isNotEmpty() }
        screen.waitForIdle()
    }

    private fun screenshot(name: String) {
        val bitmap = screen.onRoot().captureToImage().asAndroidBitmap()
        val file = File("build/reports/tv/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
