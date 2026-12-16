package com.garulf.musicassistanttv

import android.content.Intent
import android.os.Looper
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OverwatchStatusTest {
    @Test
    fun speakerSharesOnlyTheCurrentTrackWithOverwatchUntilPlaybackStops() {
        val app = RuntimeEnvironment.getApplication()
        val main = shadowOf(Looper.getMainLooper())
        val track = MusicItem("library://track/1", "After Rain", "Maya", "https://example.org/private-art")
        fun updates() = shadowOf(app).broadcastIntents.filter {
            it.action == "com.garulf.musicassistanttv.action.STATUS"
        }

        OverwatchStatus.speaker(app, true, track)
        main.idle()
        val playing = updates().single()
        assertEquals("com.garulf.overwatch", playing.`package`)
        assertTrue(playing.flags and Intent.FLAG_RECEIVER_REGISTERED_ONLY != 0)
        assertEquals("background", playing.getStringExtra("screen"))
        assertTrue(playing.getBooleanExtra("local_playing", false))
        assertEquals("After Rain", playing.getStringExtra("title"))
        assertEquals("Maya", playing.getStringExtra("artist"))
        assertEquals(setOf("screen", "local_playing", "sent_at", "title", "artist"), playing.extras!!.keySet())
        main.idleFor(Duration.ofSeconds(6))
        assertTrue(updates().last().getLongExtra("sent_at", -1) > playing.getLongExtra("sent_at", -1))

        OverwatchStatus.speaker(app, false)
        main.idle()
        val stop = updates().last()
        assertFalse(stop.hasExtra("title"))
        assertFalse(stop.hasExtra("artist"))
        assertFalse(stop.getBooleanExtra("local_playing", true))
        val count = updates().size
        main.idleFor(Duration.ofSeconds(16))
        assertEquals(count, updates().size)
    }
}
