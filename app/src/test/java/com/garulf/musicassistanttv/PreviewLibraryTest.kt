package com.garulf.musicassistanttv

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewLibraryTest {
    @Test
    fun favoriteChangesFollowTheTrackAcrossLibrarySearchAndPlayback() = runBlocking {
        val service = PreviewLibrary()
        val player = service.players().first()
        val track = service.library(Section.FAVORITES, 0, 1).single()
        assertTrue(track.favorite)
        service.setFavorite(track, false)
        assertFalse(service.library(Section.FAVORITES, 0, 20).any { it.uri == track.uri })
        assertFalse(service.search(track.title).single().favorite)
        assertFalse(service.queue(player.id, 0, 1).single().favorite)
        assertFalse(checkNotNull(service.playback(player).current).favorite)
        service.setFavorite(track, true)
        assertEquals(track, service.library(Section.FAVORITES, 0, 1).single())
        assertEquals(track, service.playback(player).current)
    }

    @Test
    fun albumsAndPlaylistsKeepTheirOwnFavoriteFlagsOutsideTheTracksFilter() = runBlocking {
        val service = PreviewLibrary()
        val tracks = service.library(Section.FAVORITES, 0, 20)
        for (section in listOf(Section.ALBUMS, Section.PLAYLISTS)) {
            val item = service.library(section, 0, 1).single()
            service.setFavorite(item, true)
            assertTrue(service.library(section, 0, 1).single().favorite)
            service.setFavorite(item, false)
            assertFalse(service.library(section, 0, 1).single().favorite)
        }
        assertEquals(tracks, service.library(Section.FAVORITES, 0, 20))
    }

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
    fun browsingShowsTheSameTracksAsPlayAllWithoutChangingPlayback() = runBlocking {
        val service = PreviewLibrary { 0L }
        val player = service.players().first()
        val playlist = service.library(Section.PLAYLISTS, 1, 1).single()
        val playing = service.playback(player)
        val queue = service.queue(player.id, 0, 20)
        val tracks = service.playlistTracks(playlist)
        assertEquals(listOf("Open Road", "Late Session", "Slow Drift"), tracks.map { it.title })
        assertEquals(playing, service.playback(player))
        assertEquals(queue, service.queue(player.id, 0, 20))
        service.setFavorite(tracks.first(), true)
        assertTrue(service.playlistTracks(playlist).first().favorite)
        service.play(player.id, playlist.uri, false)
        assertEquals(service.playlistTracks(playlist), service.queue(player.id, 0, 20))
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
