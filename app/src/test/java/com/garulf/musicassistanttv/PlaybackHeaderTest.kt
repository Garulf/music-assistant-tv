package com.garulf.musicassistanttv

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackHeaderTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    private val lounge = Player("lounge", "Living Room and Downstairs Speakers")
    private val office = Player("desk", "Office")
    private val song = MusicItem("track:0", "Beyond the Tide (Extended Live Recording)",
        "Mira Vale and the Pacific Philharmonic", "cover:0", duration = 262)

    private fun showHeader(playbackFor: suspend (Player) -> Playback): MusicModel {
        val library = object : MusicService by PreviewLibrary() {
            override suspend fun players() = listOf(lounge, office)
            override suspend fun playback(player: Player) = playbackFor(player)
        }
        val model = screen.runOnUiThread {
            val factory = viewModelFactory { initializer { MusicModel(screen.activity.application) { library } } }
            ViewModelProvider(screen.activity, factory)[MusicModel::class.java]
        }
        screen.setContent { MusicApp(model) }
        screen.waitUntil(15_000) { screen.onAllNodesWithText("Preview mode").fetchSemanticsNodes().isNotEmpty() }
        screen.waitForIdle()
        return model
    }

    @Test
    fun nowPlayingOpensWhenTheTrackArrivesOnTheNextRefresh() {
        var current: MusicItem? = null
        val model = showHeader { Playback(it.id, current, playing = current != null) }
        screen.onNodeWithText("After Hours").performClick()
        screen.onNodeWithContentDescription("Play now").performClick()
        screen.onNodeWithContentDescription("Choose player").assert(hasText("Nothing playing"))
        screen.runOnUiThread {
            current = song
            model.viewModelScope.launch { model.monitor() }
        }
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
        screen.onNodeWithText(song.title).assertIsDisplayed()
    }

    @Test
    fun switchingSpeakersKeepsThePlayerVisibleUntilTheOtherTrackIsReady() {
        val response = CompletableDeferred<Playback>()
        showHeader {
            if (it == lounge) Playback(it.id, song, playing = true) else response.await()
        }
        screen.onNodeWithContentDescription("Now playing").performClick()
        screen.onNodeWithContentDescription("Choose player").performClick()
        screen.onNodeWithContentDescription(office.name).performClick()
        screen.onNodeWithText("Switching to Office…").assertIsDisplayed()
        screen.onNodeWithContentDescription("Close player").assertExists()
        screen.onNodeWithText("Your Playlists").assertDoesNotExist()
        response.complete(Playback(office.id, song.copy(title = "Intervals")))
        screen.onNode(isDialog()).assertDoesNotExist()
        screen.onNodeWithContentDescription("Choose player").assert(hasText(office.name))
        screen.onNodeWithText("Intervals").assertIsDisplayed()
        screen.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test
    fun liveRadioWithoutAnArtistOrSeekBarStillHasAReachableSpeakerPicker() {
        val station = MusicItem("radio:0", "Pacific Radio")
        showHeader { Playback(it.id, station, playing = true) }
        focusHeaderFromHome()
        screen.onNodeWithContentDescription("Now playing").assertIsFocused()
            .assert(hasText(station.title) and hasText(lounge.name))
        press(Key.DirectionCenter)
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
        press(Key.DirectionUp)
        screen.onNodeWithContentDescription("Choose player").assertIsFocused()
        press(Key.DirectionCenter)
        screen.onNodeWithContentDescription(lounge.name).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNode(isDialog()).assertDoesNotExist()
        screen.onNodeWithContentDescription("Choose player").assertIsFocused()
    }

    @Test
    fun oneFocusTargetOpensThePlayerForMusicAndThePickerForAnIdleSpeaker() {
        showHeader {
            if (it == lounge) Playback(it.id, song, playing = true, elapsed = 96) else Playback(it.id)
        }
        val card = screen.onNodeWithContentDescription("Now playing")
        val picker = screen.onNodeWithContentDescription("Choose player")
        val queue = screen.onNodeWithContentDescription("Queue")
        val settings = screen.onNodeWithContentDescription("Settings")
        card.assert(hasText(song.title) and hasText(song.subtitle) and hasText(lounge.name))
        picker.assertDoesNotExist()
        focusHeaderFromHome()
        card.assertIsFocused()
        screen.screenshot("header-long")
        val bounds = card.fetchSemanticsNode().boundsInRoot
        assertTrue(queue.fetchSemanticsNode().boundsInRoot.right < bounds.left)
        assertTrue(bounds.right < settings.fetchSemanticsNode().boundsInRoot.left)
        press(Key.DirectionRight)
        settings.assertIsFocused()
        press(Key.DirectionLeft)
        card.assertIsFocused()
        press(Key.DirectionCenter)
        screen.onNodeWithContentDescription("Pause").assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        picker.assertIsFocused().assert(hasText(lounge.name))
        press(Key.DirectionCenter)
        val loungeRow = screen.onNodeWithContentDescription(lounge.name)
        val officeRow = screen.onNodeWithContentDescription(office.name)
        loungeRow.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        officeRow.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        screen.onNode(isDialog()).assertDoesNotExist()
        screen.onNodeWithContentDescription("Close player").assertDoesNotExist()
        card.assertDoesNotExist()
        picker.assert(hasText(office.name) and hasText("Nothing playing"))
        screen.screenshot("header-idle")
        focusHeaderFromHome()
        picker.assertIsFocused()
        assertEquals(bounds, picker.fetchSemanticsNode().boundsInRoot)
        press(Key.DirectionCenter)
        officeRow.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        loungeRow.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        card.assertIsFocused().assert(hasText(song.title) and hasText(lounge.name))
        picker.assertDoesNotExist()
    }

    private fun focusHeaderFromHome() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionUp)
    }

    private fun press(key: Key) {
        screen.onNode(isFocused()).performKeyInput { pressKey(key) }
    }
}
