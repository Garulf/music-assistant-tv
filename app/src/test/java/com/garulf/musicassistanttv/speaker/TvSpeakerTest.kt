package com.garulf.musicassistanttv.speaker

import com.garulf.musicassistanttv.Connection
import com.garulf.musicassistanttv.MusicError
import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.ClockQuality
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.VolumeLevel
import io.music_assistant.sendspin.api.WireVersion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TvSpeakerTest {
    private val connection = Connection("https://music.example:9443/ma/api/", "test-credential")
    private val wire = WireVersion.SPEC_1_0_RC2

    @Test
    fun webPlayerAuthenticatesOnlyAtTheSavedServer() {
        val endpoint = connection.speakerEndpoint("", wire)
        assertEquals("wss://music.example:9443/ma/sendspin", endpoint.url)
        assertEquals(connection.token, endpoint.authToken)
        assertEquals(wire, endpoint.wire)
        val custom = connection.speakerEndpoint("wss://audio.example:8927/sendspin", wire)
        assertEquals("wss://audio.example:8927/sendspin", custom.url)
        assertNull(custom.authToken)
        assertNull(connection.speakerEndpoint(endpoint.url, wire).authToken)
    }

    @Test
    fun unsafeOrAmbiguousOverridesAreRejected() {
        for (bad in listOf("ws://host", "https://host", "wss://a@host", "wss://host?secret", "wss://host#secret", "wss://bad host", "wss:///host", "wss://@host")) {
            assertNull(bad, customEndpoint(bad))
            assertThrows(IllegalArgumentException::class.java) { connection.speakerEndpoint(bad, wire) }
        }
        assertEquals("", customEndpoint("   "))
        assertEquals("wss://secure.example/api/", customEndpoint("wss://secure.example/api/"))
    }

    @Test
    fun wireDialectFollowsTheServerRelease() {
        assertNull(serverWire(44, "2.9.0"))
        assertEquals(WireVersion.LEGACY_9, serverWire(88, "2.10.6"))
        assertEquals(WireVersion.SPEC_1_0, serverWire(88, "2.10.7"))
        assertEquals(wire, serverWire(88, "2.10.14"))
        assertEquals(WireVersion.SPEC_1_0, serverWire(96, "2.11.0b11"))
        assertEquals(wire, serverWire(96, "2.11.0b12"))
        assertEquals(wire, serverWire(96, "2.11.0"))
        assertEquals(wire, serverWire(0, ""))
    }

    @Test
    fun onlyPersistsVisibilityForTheLocalSpeakerOncePerServer() = runBlocking {
        val saved = mutableSetOf<String>()
        val exposed = mutableListOf<String>()
        val tv = "a".repeat(43)
        suspend fun show(server: String, endpoint: String = "", id: String = tv, denied: Boolean = false) =
            showSpeaker(server, endpoint, id, saved::contains, { saved.add(it) }) {
                if (denied) throw MusicError("Not permitted")
                exposed.add(it)
            }
        assertFalse(show(connection.url, denied = true))
        assertTrue(saved.isEmpty())
        assertTrue(show(connection.url))
        assertTrue(show("https://music.example:9443/ma"))
        assertEquals(listOf(tv), exposed)
        assertFalse(show(connection.url, "wss://custom.example/sendspin"))
        assertFalse(show(connection.url, id = "other-player"))
        assertTrue(show("https://second.example"))
        assertEquals(listOf(tv, tv), exposed)
        assertEquals(2, saved.size)
    }

    @Test
    fun stateFollowsTheAssignedPlayerAndClearsStaleOutputs() {
        val status = SpeakerStatus(enabled = true)
        val ready = PlayerState.Connected("tv-key", "Server", ClockQuality.Good, AudioStatus.IDLE)
        val idle = status.transition(ready)
        assertEquals("tv-key", idle.playerId)
        assertTrue(idle.connected)
        assertFalse(idle.playing)
        val audio = AudioStatus(AudioPhase.Playing, 100, false)
        val playing = idle.transition(ready.copy(audio = audio))
        assertTrue(playing.playing)
        val buffering = playing.transition(PlayerState.Reconnecting(2, null, audio))
        assertTrue(buffering.playing)
        assertFalse(buffering.connected)
        assertEquals("tv-key", buffering.playerId)
        val stopped = buffering.transition(PlayerState.Failed(FailureCause.Unpaired))
        assertFalse(stopped.playing)
        assertNull(stopped.playerId)
        assertFalse(stopped.connected)
    }

    @Test
    fun softwareVolumeKeepsMuteIndependentOfVolumeAndLimitsItsRange() {
        val volume = SpeakerVolume(VolumeLevel(70, false))
        volume.setMuted(true)
        volume.setVolume(150)
        assertEquals(VolumeLevel(100, true), volume.levels().value)
        volume.setMuted(false)
        volume.setVolume(-20)
        assertEquals(VolumeLevel(0, false), volume.levels().value)
    }

    @Test
    fun scalesSignedStereoPcmFromAnOffsetWithoutChangingTheOriginal() {
        val source = byteArrayOf(1, 2, 0, 64, 0, -64, 3, 4)
        val output = ByteArray(4)
        scalePcm16(source, 2, 4, VolumeLevel(25, false), output)
        assertArrayEquals(byteArrayOf(0, 8, 0, -8), output)
        scalePcm16(source, 2, 4, VolumeLevel(80, true), output)
        assertArrayEquals(ByteArray(4), output)
        assertArrayEquals(byteArrayOf(1, 2, 0, 64, 0, -64, 3, 4), source)
    }

    @Test
    fun speakerNamesAreTrimmedToTheProtocolByteLimit() {
        assertEquals("TV room", speakerName("  TV room\n"))
        val name = "🎶".repeat(19)
        assertEquals("🎶".repeat(16), speakerName(name))
    }
}
