package com.garulf.musicassistanttv

import android.graphics.Bitmap
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvNavigationTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    @Test
    fun measuredHeightUsesScreenPixelsAcrossDisplayDensities() {
        assertEquals(30f, statusBarClearance(1080, 2f, 2f, 60), .01f)
        assertEquals(24f, statusBarClearance(2160, 3f, 4f, 96), .01f)
        assertEquals(6f, statusBarClearance(1080, 2f, 2f, 0), .01f)
        assertEquals(56.7f, statusBarClearance(1080, 2f, 2f, -1), .01f)
    }

    @Test
    fun playbackStaysAboveTheContentAndBelowOverwatchOnEveryPage() {
        awaitPreview()
        screen.waitUntil { OverwatchStatus.barHeightPx == 0 }
        val launcher = PackageInfo().apply {
            packageName = "com.garulf.overwatch"
            applicationInfo = ApplicationInfo().also {
                it.packageName = packageName
                it.enabled = true
            }
        }
        shadowOf(screen.activity.packageManager).installPackage(launcher)
        assertTrue(screen.activity.packageManager.getApplicationInfo(launcher.packageName, 0).enabled)
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        screen.waitForIdle()
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        screen.waitUntil(5_000) { OverwatchStatus.barHeightPx == -1 }
        screen.mainClock.advanceTimeBy(1000)
        screen.screenshot("legacy-bar")
        val bar = screen.onNodeWithContentDescription("Now playing")
        val clearance = 1080f * .05f + 30f * 2f * 1.1f * .9f
        fun checkHeader() {
            bar.assertIsDisplayed().assert(hasText("Beyond the Tide") and hasText("Mira Vale") and hasText("Living Room"))
            screen.onNodeWithContentDescription("Choose player").assertDoesNotExist()
            for (name in listOf("Connect server", "Home", "Now playing", "Settings")) {
                val bounds = screen.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot
                assertTrue("$name overlapped the status bar", bounds.top >= clearance)
            }
        }
        checkHeader()
        screen.onNodeWithText("After Hours").performClick()
        checkHeader()
        for (page in listOf("Library", "Search", "Queue")) {
            screen.onNodeWithContentDescription(page).performClick()
            checkHeader()
        }
        screen.onNodeWithContentDescription("Settings").performClick()
        bar.assertIsDisplayed()
        screen.onNodeWithContentDescription("Music Assistant server").assertIsFocused().performClick()
        screen.onNodeWithContentDescription("Cancel").performClick()
        screen.onNode(isDialog()).assertDoesNotExist()
        screen.onNodeWithContentDescription("Home").performClick()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.MediaNext) }
        bar.assert(hasText("Slow Drift") and hasText("Iris & June"))
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.MediaPause) }
        bar.assert(hasStateDescription("Paused")).performClick()
        screen.onNodeWithContentDescription("Play").assertIsFocused()
        assertTrue(screen.onNodeWithContentDescription("Close player").fetchSemanticsNode().boundsInRoot.top >= clearance)
    }

    @Test
    fun onlyTheFullPlayerRequestsAHiddenStatusBarAndPreviewTitlesStayPrivate() {
        awaitPreview()
        fun assertScreen(expected: String) {
            screen.waitForIdle()
            val signal = shadowOf(screen.activity.application).broadcastIntents.last {
                it.action == "com.garulf.musicassistanttv.action.STATUS"
            }
            assertEquals(expected, signal.getStringExtra("screen"))
            assertFalse(signal.hasExtra("title"))
            assertFalse(signal.getBooleanExtra("local_playing", true))
        }
        assertScreen("browse")
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.onNodeWithContentDescription("Pause").performClick()
        assertScreen("player")
        screen.onNodeWithContentDescription("Queue").performClick()
        assertScreen("browse")
        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }
        assertScreen("player")
        screen.onNodeWithContentDescription("Close player").performClick()
        assertScreen("browse")
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertScreen("background")
    }

    @Test
    fun remoteMovesFocusAndControlsPlayback() {
        awaitPreview()
        val pause = screen.onNodeWithContentDescription("Pause")
        screen.screenshot("home")
        screen.onNodeWithText("After Hours").assertIsFocused()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        screen.onNodeWithText("Coastal Drive").assertIsFocused()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        screen.onNode(isFocused()).assertHasClickAction()
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.onNodeWithText("Now Playing").assertIsDisplayed()
        screen.screenshot("player")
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
        screen.onNodeWithText("Afterglow").assertIsDisplayed()
        screen.screenshot("library")
        screen.onNodeWithText("Form").assertIsFocused()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNodeWithContentDescription("Play now").assertIsFocused()
        screen.onNodeWithContentDescription("Add to queue").performClick()
        screen.onNodeWithContentDescription("Queue").performClick()
        screen.onNodeWithText("10 tracks").assertIsDisplayed()
        screen.screenshot("queue")
        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }
        screen.onNodeWithText("Your Playlists").assertIsDisplayed()
        screen.onNode(isFocused()).assertHasClickAction()
    }

    @Test
    fun changingPlayerThenSearchingPlaysOnSelectedOutput() {
        awaitPreview()
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.onNodeWithContentDescription("Pause").performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionUp)
        }
        screen.onNodeWithContentDescription("Choose player").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNodeWithContentDescription("Office").performClick()
        screen.onNodeWithContentDescription("Choose player").assert(hasText("Office"))
        screen.onNodeWithContentDescription("Close player").performClick()
        screen.onNodeWithContentDescription("Now playing").assert(hasText("Office") and hasStateDescription("Paused"))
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
        screen.onNodeWithContentDescription("Now playing").performClick()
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

    @Test
    fun favoritesStayInSyncAcrossPlayerAndLibraryViews() {
        awaitPreview()
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.onNodeWithContentDescription("Remove from favorites").performClick()
        screen.onNodeWithContentDescription("Add to favorites").assertIsDisplayed()
        screen.onNodeWithContentDescription("Close player").performClick()
        screen.onNodeWithContentDescription("Library").performClick()
        screen.onNodeWithContentDescription("Favorites").performClick()
        screen.onNodeWithContentDescription("List view").performClick()
        screen.onNodeWithContentDescription("Options for Beyond the Tide").assertDoesNotExist()
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.onNodeWithContentDescription("Add to favorites").performClick()
        screen.onNodeWithContentDescription("Pause").performClick()
        screen.onNodeWithContentDescription("Play").assertIsFocused()
        screen.onNodeWithContentDescription("Close player").performClick()
        screen.onNodeWithContentDescription("Options for Beyond the Tide").assertIsDisplayed()
    }

    @Test
    fun settingsShowSpeakerSetupAndReleaseOptions() {
        awaitPreview()
        screen.onNodeWithContentDescription("Settings").performClick()
        screen.onNodeWithContentDescription("Music Assistant server").assertIsFocused()
        screen.onNodeWithContentDescription("This TV as a speaker").performClick()
        screen.onNodeWithText("Connect Music Assistant to play", substring = true).assertIsDisplayed()
        screen.onNode(hasContentDescription("Connect server") and isFocused()).performClick()
        screen.onNodeWithContentDescription("Cancel").performClick()
        screen.onNodeWithContentDescription("Settings").performClick()
        screen.onNodeWithContentDescription("Software Updates").performClick()
        screen.onNodeWithContentDescription("Check for Updates").assertIsFocused()
        screen.onNodeWithText("Stable").assertIsDisplayed()
        screen.onNodeWithText("Beta").assertIsDisplayed()
    }

    @Test
    fun homeShelfOpensPlaylistAndPlaysItsTracks() {
        awaitPreview()
        screen.onNodeWithText("Coastal Drive").performClick()
        screen.onNodeWithContentDescription("Play now").assertIsFocused().performClick()
        screen.onNodeWithText("Open Road").assertIsDisplayed()
        screen.onNodeWithContentDescription("Queue item 3, Slow Drift").assertIsDisplayed()
    }

    @Test
    fun playerQuietlyHidesControlsAndBackRetracesQueue() {
        awaitPreview()
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.mainClock.advanceTimeBy(9100)
        screen.screenshot("listening")
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
        screen.onNodeWithContentDescription("Queue").performClick()
        screen.onNodeWithText("9 tracks").assertIsDisplayed()
        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }
        screen.onNodeWithText("Now Playing").assertIsDisplayed()
        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }
        screen.onNodeWithText("Your Playlists").assertIsDisplayed()
    }

    @Test
    fun albumFavoritesHaveTheirOwnFilter() {
        awaitPreview()
        screen.onNodeWithContentDescription("Library").performClick()
        screen.onNodeWithText("Form").performClick()
        screen.onNodeWithContentDescription("Add to favorites").performClick()
        screen.onNodeWithContentDescription("Favorites").performClick()
        screen.onAllNodesWithContentDescription("Albums").onLast().performClick()
        screen.onNodeWithText("Form").assertIsDisplayed()
        screen.onNodeWithText("Redshift").assertDoesNotExist()
    }

    @Test
    fun queueCoversFollowFocusAndJumpToTheSelectedTrack() {
        awaitPreview()
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.onNodeWithContentDescription("Pause").performKeyInput { pressKey(Key.DirectionDown) }
        screen.onNodeWithContentDescription("Queue item 1, Beyond the Tide").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        screen.onNodeWithContentDescription("Queue item 2, Slow Drift").assertIsFocused()
        screen.screenshot("covers")
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNodeWithText("Slow Drift").assertIsDisplayed()
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        screen.onNodeWithContentDescription("Queue item 2, Slow Drift").assertIsFocused().assertIsSelected()
        screen.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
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
}

internal fun SemanticsNodeInteractionsProvider.screenshot(name: String) {
    val bitmap = onRoot().captureToImage().asAndroidBitmap()
    val file = File("build/reports/tv/$name.png")
    file.parentFile?.mkdirs()
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
