package com.garulf.musicassistanttv

import kotlin.random.Random

class PreviewLibrary(private val clock: () -> Long = System::currentTimeMillis) : MusicService {
    private val records = listOf(
        "Afterglow" to "Mira Vale",
        "Form" to "Parallel Motion",
        "Redshift" to "Lena Sol",
        "Desert Motel" to "The Sundials",
        "Blue Hour" to "Ellis Cole",
        "Daydream" to "Iris & June",
        "Bloom" to "Sylvan Echo",
        "Overlap" to "Common Ground",
        "Still Pines" to "Harbor North",
    )
    private val albums = records.mapIndexed { i, (name, artist) ->
        MusicItem("album:$i", name, artist, "cover:$i", kind = "album")
    }
    private val tracks = listOf(
        "Beyond the Tide", "Intervals", "In Motion", "Open Road", "Late Session",
        "Slow Drift", "Petals", "Half Light", "First Snow",
    ).mapIndexed { i, name ->
        albums[i].copy(uri = "track:$i", title = name, album = albums[i].title, duration = 262 - i * 9, kind = "track")
    }
    private val playlists = listOf("After Hours", "Coastal Drive", "Sunday Morning").mapIndexed { i, name ->
        MusicItem("playlist:$i", name, "3 tracks", "mix:$i", kind = "playlist")
    }
    private val favorites = tracks.filterIndexed { index, _ -> index % 2 == 0 }.mapTo(mutableSetOf()) { it.uri }
    private val rooms = listOf(Player("lounge", "Living Room", 42), Player("desk", "Office", 28))
        .associate { it.id to Room(it) }

    private inner class Room(var player: Player) {
        var order = listOf(0, 5, 3, 4, 1, 8, 2, 6, 7)
        var playing = player.id == "lounge"
        var shuffled = false
        var index = if (playing) 0 else 4
        var seconds = if (playing) 96 else 0
        var since = clock()

        fun update() {
            if (!playing) return
            val delta = ((clock() - since) / 1000).toInt().coerceAtLeast(0)
            since += delta * 1000L
            seconds += delta
            while (seconds >= tracks[order[index]].duration) {
                seconds -= tracks[order[index]].duration
                if (index == order.lastIndex) {
                    playing = false
                    seconds = 0
                    break
                }
                index++
            }
        }

        fun move(to: Int) {
            index = to.mod(order.size)
            seconds = 0
            since = clock()
            playing = true
        }
    }

    override suspend fun players() = rooms.values.map { it.player }

    private fun withFavorite(item: MusicItem) = item.copy(favorite = item.uri in favorites)

    override suspend fun setFavorite(item: MusicItem, favorite: Boolean) {
        if (favorite) favorites.add(item.uri) else favorites.remove(item.uri)
    }

    override suspend fun library(section: Section, offset: Int, limit: Int, favoriteOnly: Boolean) = when (section) {
        Section.ALBUMS -> albums.drop(1) + albums.first()
        Section.PLAYLISTS -> playlists
        Section.TRACKS -> tracks
        Section.FAVORITES -> tracks
    }.filter { !favoriteOnly || it.uri in favorites }.drop(offset).take(limit).map(::withFavorite)

    override suspend fun search(query: String) = (tracks + albums + playlists).filter {
        it.title.contains(query, ignoreCase = true) || it.subtitle.contains(query, ignoreCase = true)
    }.map(::withFavorite)

    override suspend fun playback(player: Player) = with(rooms.getValue(player.id)) {
        update()
        Playback(player.id, withFavorite(tracks[order[index]]), playing, seconds, index, order.size, shuffled)
    }

    override suspend fun queue(queueId: String, offset: Int, limit: Int) =
        rooms.getValue(queueId).order.drop(offset).take(limit).map { withFavorite(tracks[it]) }

    private fun trackIds(uri: String): List<Int> {
        val id = uri.substringAfter(':').toInt()
        return if (uri.startsWith("playlist:")) List(3) { id * 3 + it } else listOf(id)
    }

    override suspend fun playlistTracks(playlist: MusicItem) =
        trackIds(playlist.uri).map { withFavorite(tracks[it]) }

    override suspend fun play(queueId: String, uri: String, append: Boolean) {
        val selection = trackIds(uri)
        with(rooms.getValue(queueId)) {
            if (append) order += selection else {
                order = selection
                move(0)
            }
        }
    }

    override suspend fun control(playerId: String, action: Transport) {
        with(rooms.getValue(playerId)) {
            update()
            when (action) {
                Transport.PLAY, Transport.PAUSE, Transport.TOGGLE -> {
                    playing = if (action == Transport.TOGGLE) !playing else action == Transport.PLAY
                    since = clock()
                }
                Transport.PREVIOUS -> move(index - 1)
                Transport.NEXT -> move(index + 1)
                Transport.VOLUME_UP, Transport.VOLUME_DOWN -> {
                    val delta = if (action == Transport.VOLUME_UP) 2 else -2
                    player = player.copy(volume = ((player.volume ?: 0) + delta).coerceIn(0, 100))
                }
            }
        }
    }

    override suspend fun jump(queueId: String, index: Int) = rooms.getValue(queueId).move(index)

    override suspend fun seek(playerId: String, seconds: Int) {
        with(rooms.getValue(playerId)) {
            this.seconds = seconds.coerceIn(0, tracks[order[index]].duration)
            since = clock()
        }
    }

    override suspend fun shuffle(queueId: String, enabled: Boolean) {
        with(rooms.getValue(queueId)) {
            shuffled = enabled
            val upcoming = order.drop(index + 1)
            order = order.take(index + 1) + if (enabled) upcoming.shuffled(Random(clock())) else upcoming.sorted()
        }
    }
}
