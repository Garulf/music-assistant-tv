package com.garulf.musicassistanttv

data class Player(val id: String, val name: String, val volume: Int? = null)

data class Shelf(val title: String, val items: List<MusicItem>)

data class MusicItem(
    val uri: String,
    val title: String,
    val subtitle: String = "",
    val image: String? = null,
    val duration: Int = 0,
    val kind: String = "track",
    val favorite: Boolean = false,
    val album: String = "",
)

data class Playback(
    val queueId: String,
    val current: MusicItem? = null,
    val playing: Boolean = false,
    val elapsed: Int = 0,
    val index: Int = -1,
    val total: Int = 0,
    val shuffled: Boolean = false,
)

enum class Section(val label: String) {
    ALBUMS("Albums"), PLAYLISTS("Playlists"), TRACKS("Tracks"), FAVORITES("Favorites")
}

enum class Transport { TOGGLE, PLAY, PAUSE, PREVIOUS, NEXT, VOLUME_UP, VOLUME_DOWN }

class MusicError(message: String) : Exception(message)

interface MusicService {
    suspend fun recommendations(): List<Shelf> = emptyList()
    suspend fun players(): List<Player>
    suspend fun library(section: Section, offset: Int, limit: Int, favoriteOnly: Boolean = section == Section.FAVORITES): List<MusicItem>
    suspend fun search(query: String): List<MusicItem>
    suspend fun playlistTracks(playlist: MusicItem): List<MusicItem>
    suspend fun setFavorite(item: MusicItem, favorite: Boolean)
    suspend fun playback(player: Player): Playback
    suspend fun queue(queueId: String, offset: Int, limit: Int): List<MusicItem>
    suspend fun play(queueId: String, uri: String, append: Boolean)
    suspend fun control(playerId: String, action: Transport)
    suspend fun jump(queueId: String, index: Int)
    suspend fun seek(playerId: String, seconds: Int)
    suspend fun shuffle(queueId: String, enabled: Boolean)
}
