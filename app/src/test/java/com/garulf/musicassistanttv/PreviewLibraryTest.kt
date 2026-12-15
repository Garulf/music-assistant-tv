package com.garulf.musicassistanttv

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PreviewLibraryTest {
    @Test
    fun playbackAdvancesWhilePlayingAndOnlyOnSelectedOutput() = runBlocking {
        var time = 0L
        val service = PreviewLibrary { time }
        val (lounge, desk) = service.players()
        time += 169_000
        assertEquals(1, service.playback(lounge).index)
        assertEquals(3, service.playback(lounge).elapsed)
        service.control(lounge.id, Transport.PAUSE)
        time += 20_000
        assertEquals(3, service.playback(lounge).elapsed)
        assertFalse(service.playback(desk).playing)
        service.control(desk.id, Transport.PLAY)
        service.seek(desk.id, 40)
        time += 6_000
        assertEquals(46, service.playback(desk).elapsed)
    }

    @Test
    fun playingPlaylistReplacesQueueAndAppendingKeepsCurrentItem() = runBlocking {
        val service = PreviewLibrary()
        val player = service.players().first()
        val playlist = service.library(Section.PLAYLISTS, 1, 1).single()
        service.play(player.id, playlist.uri, false)
        assertEquals(3, service.playback(player).total)
        val track = service.search("tide").single()
        service.play(player.id, track.uri, true)
        assertEquals(0, service.playback(player).index)
        assertEquals(track, service.queue(player.id, 3, 1).single())
        service.jump(player.id, 3)
        assertEquals(track, service.playback(player).current)
    }
}
