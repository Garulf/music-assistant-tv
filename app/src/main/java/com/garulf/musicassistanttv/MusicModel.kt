package com.garulf.musicassistanttv

import android.app.Application
import android.content.pm.ApplicationInfo
import com.garulf.musicassistanttv.speaker.TvSpeaker
import com.garulf.musicassistanttv.update.TvUpdater
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Page(val label: String) {
    HOME("Home"), LIBRARY("Library"), SEARCH("Search"), QUEUE("Queue")
}

sealed interface Panel {
    data object Settings : Panel
    data object Updates : Panel
    data object Speaker : Panel
    data object Server : Panel
    data object Outputs : Panel
    data class Actions(val item: MusicItem) : Panel
}

private const val PAGE_SIZE = 48

class MusicModel internal constructor(
    app: Application,
    private val previewLibrary: () -> MusicService,
) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, { PreviewLibrary() })

    val updater = TvUpdater(app, viewModelScope)
    private val store = ConnectionStore(app)
    private lateinit var service: MusicService
    private var preferredId by mutableStateOf<String?>(null)
    private val commandLock = Mutex()
    private val changedFavorites = mutableMapOf<String, Boolean>()
    private val favoritesInFlight = mutableSetOf<String>()
    private var connectionJob: Job? = null
    private var catalogJob: Job? = null
    private var playlistJob: Job? = null
    private var notification: Job? = null

    var fullPlayer by mutableStateOf(false)
        private set
    private var queueOrigin: Page? = null
    var page by mutableStateOf(Page.HOME)
        private set
    var panel by mutableStateOf<Panel?>(null)
        internal set
    var section by mutableStateOf(Section.ALBUMS)
        private set
    var favoriteSection by mutableStateOf(Section.TRACKS)
        private set
    var libraryListMode by mutableStateOf(false)
    private var selectedPlaylist by mutableStateOf<MusicItem?>(null)
    val playlist get() = selectedPlaylist.takeUnless { page == Page.QUEUE }
    var playlistTracks by mutableStateOf<List<MusicItem>?>(null)
        private set
    var playlistError by mutableStateOf<String?>(null)
        private set
    var playlistTrackIndex = -1
        private set
    var lastPlaylistUri: String? = null
        private set
    var query by mutableStateOf("")
        private set
    var server by mutableStateOf("")
        private set
    var ready by mutableStateOf(false)
        private set
    var connecting by mutableStateOf(false)
        private set
    var saved by mutableStateOf(false)
        private set
    var connectionError by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var outputs by mutableStateOf(emptyList<Player>())
        private set
    val player get() = outputs.find { it.id == preferredId }
    var playback by mutableStateOf(Playback(""))
        private set
    var favorites by mutableStateOf(emptyList<MusicItem>())
        private set
    var albums by mutableStateOf(emptyList<MusicItem>())
        private set
    var playlists by mutableStateOf(emptyList<MusicItem>())
        private set
    var recommendations by mutableStateOf(emptyList<Shelf>())
        private set
    var catalog by mutableStateOf(emptyList<MusicItem>())
        private set
    var loading by mutableStateOf(false)
        private set
    var hasMore by mutableStateOf(false)
        private set
    var catalogError by mutableStateOf<String?>(null)
        private set
    var playbackError by mutableStateOf<String?>(null)
        private set
    val preview get() = server.isBlank()

    init {
        restore()
        viewModelScope.launch {
            TvSpeaker.state.map { it.playerId to it.connected }.distinctUntilChanged().collect {
                if (ready && !preview && !connecting) refresh()
            }
        }
    }

    fun restore() = changeServer {
        saved = true
        val connection = withContext(Dispatchers.IO) { store.load() }
        saved = connection != null
        if (connection == null) {
            activate(previewLibrary(), null)
        } else {
            server = connection.url
            activate(MusicAssistant(connection.url, connection.token), connection)
        }
    }

    fun connect(address: String, token: String) = changeServer {
        val connection = Connection(serverUrl(address), token.trim())
        activate(MusicAssistant(connection.url, connection.token), connection, save = true)
    }

    fun forget() = changeServer {
        withContext(Dispatchers.IO) { store.clear() }
        TvSpeaker.stop(getApplication())
        saved = false
        activate(previewLibrary(), null)
    }

    private fun changeServer(block: suspend () -> Unit) {
        connectionJob?.cancel()
        connectionError = null
        connecting = true
        connectionJob = viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                connectionError = e.friendlyMessage()
                panel = Panel.Server
            } finally {
                connecting = false
            }
        }
    }

    private suspend fun activate(client: MusicService, connection: Connection?, save: Boolean = false) {
        val devices = client.players()
        val id = connection?.playerId ?: devices.firstOrNull()?.id
        if (save) {
            requireNotNull(connection)
            withContext(Dispatchers.IO) { store.save(Connection(connection.url, connection.token, id)) }
        }
        catalogJob?.cancel()
        if (connection != null) {
            if (save) TvSpeaker.stop(getApplication())
            TvSpeaker.start(getApplication())
        }
        service = client
        changedFavorites.clear()
        server = connection?.url.orEmpty()
        saved = connection != null
        outputs = devices
        preferredId = id
        playback = Playback(id.orEmpty())
        favorites = emptyList()
        albums = emptyList()
        playlists = emptyList()
        recommendations = emptyList()
        query = ""
        ready = true
        panel = if (save) Panel.Outputs else null
        navigate(Page.HOME)
        refresh(forceQueue = true)
    }

    fun dismiss() {
        if (connecting) return
        panel = null
        connectionError = null
    }

    suspend fun choose(player: Player) {
        if (this.player?.id == player.id) return dismiss()
        val client = service
        commandLock.withLock {
            val state = try {
                client.playback(player)
            } catch (e: Exception) {
                notifyUser(e.friendlyMessage())
                return
            }
            currentCoroutineContext().ensureActive()
            if (client !== service || panel != Panel.Outputs) return
            preferredId = player.id
            applyPlayback(state, forceQueue = true)
            panel = null
        }
        if (!preview) viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.select(player.id) }
            } catch (e: Exception) {
                notifyUser(e.friendlyMessage())
            }
        }
    }

    fun openPlayer() {
        when {
            playback.current == null -> panel = Panel.Outputs
            queueOrigin != null -> back()
            else -> fullPlayer = true
        }
    }

    fun openItem(item: MusicItem, index: Int = -1) {
        if (item.kind != "playlist") {
            if (playlist != null) playlistTrackIndex = index
            panel = Panel.Actions(item)
            return
        }
        selectedPlaylist = item
        loadPlaylist()
    }

    fun loadPlaylist() {
        val item = playlist ?: return
        playlistJob?.cancel()
        playlistTrackIndex = -1
        playlistTracks = null
        playlistError = null
        playlistJob = viewModelScope.launch {
            try {
                val tracks = service.playlistTracks(item)
                ensureActive()
                playlistTracks = tracks.map(::applyFavorite)
            } catch (e: Exception) {
                ensureActive()
                playlistError = e.friendlyMessage()
            }
        }
    }

    private fun closePlaylist() {
        playlistJob?.cancel()
        selectedPlaylist = null
        playlistTracks = null
        playlistError = null
    }

    fun back() {
        val origin = queueOrigin
        when {
            fullPlayer -> fullPlayer = false
            origin != null -> {
                queueOrigin = null
                page = origin
                fullPlayer = playback.current != null
                reload()
            }
            playlist != null -> {
                lastPlaylistUri = playlist?.uri
                closePlaylist()
            }
            else -> navigate(Page.HOME)
        }
    }

    fun navigate(destination: Page, filter: Section = section) {
        queueOrigin = if (fullPlayer && destination == Page.QUEUE && page != Page.QUEUE) page else null
        if (queueOrigin == null) closePlaylist()
        lastPlaylistUri = null
        fullPlayer = false
        page = destination
        section = filter
        reload()
    }

    fun filterFavorites(filter: Section) {
        lastPlaylistUri = null
        favoriteSection = filter
        reload()
    }

    fun search(text: String) {
        lastPlaylistUri = null
        query = text
        catalogJob?.cancel()
        catalog = emptyList()
        catalogError = null
        loading = text.isNotBlank()
    }

    fun reload(more: Boolean = false) {
        if (more && (loading || !hasMore)) return
        catalogJob?.cancel()
        val tab = page
        val offset = if (more) catalog.size else 0
        if (!more) catalog = emptyList()
        catalogError = null
        hasMore = false
        val search = query.trim()
        val queueId = playback.queueId
        if (tab == Page.HOME) {
            loadHome()
            return
        }
        catalogJob = viewModelScope.launch {
            loading = true
            try {
                val results = when (tab) {
                    Page.HOME -> error("Home uses shelves")
                    Page.LIBRARY -> if (section == Section.FAVORITES) {
                        service.library(favoriteSection, offset, PAGE_SIZE, favoriteOnly = true)
                    } else service.library(section, offset, PAGE_SIZE)
                    Page.SEARCH -> if (search.isBlank()) emptyList() else service.search(search)
                    Page.QUEUE -> if (queueId.isEmpty()) emptyList()
                        else service.queue(queueId, offset, PAGE_SIZE)
                }
                catalog = catalog + results.map(::applyFavorite)
                hasMore = when (tab) {
                    Page.QUEUE -> results.isNotEmpty() && catalog.size < playback.total
                    Page.LIBRARY -> results.size == PAGE_SIZE
                    else -> false
                }
            } catch (e: Exception) {
                catalogError = e.friendlyMessage()
                hasMore = more
            } finally {
                loading = false
            }
        }
    }

    private fun loadHome() {
        val client = service
        catalogJob = viewModelScope.launch {
            loading = true
            var error: String? = null
            val shelves = listOf(Section.PLAYLISTS, Section.ALBUMS, Section.FAVORITES, null).map { section ->
                launch {
                    try {
                        if (section == null) {
                            recommendations = client.recommendations().map { shelf ->
                                shelf.copy(items = shelf.items.map(::applyFavorite))
                            }
                        } else {
                            val items = client.library(section, 0, 18).map(::applyFavorite)
                            when (section) {
                                Section.ALBUMS -> albums = items
                                Section.PLAYLISTS -> playlists = items
                                else -> favorites = items
                            }
                        }
                    } catch (e: Exception) {
                        val message = e.friendlyMessage()
                        if (section != null) error = message
                    }
                }
            }
            shelves.forEach { it.join() }
            loading = false
            catalogError = error
        }
    }

    suspend fun monitor() {
        val app = getApplication<Application>()
        if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) updater.check(force = false)
        if (ready && saved && !preview) TvSpeaker.start(app)
        while (true) {
            if (ready && !connecting) refresh()
            delay(if (preview) 1000 else 5000)
        }
    }

    private suspend fun refresh(forceQueue: Boolean = false) {
        commandLock.withLock {
            try {
                readPlayer(forceQueue)
            } catch (e: Exception) {
                playbackError = e.friendlyMessage()
                if (playback.current == null) fullPlayer = false
                if (page == Page.QUEUE && catalog.isEmpty()) {
                    loading = false
                    catalogError = playbackError
                }
            }
        }
    }

    private suspend fun readPlayer(forceQueue: Boolean, startingPlayback: Boolean = false) {
        val client = service
        val devices = client.players().toMutableList()
        if (client !== service) return
        val speaker = TvSpeaker.state.value
        val localId = speaker.playerId
        if (!preview && speaker.connected && localId != null) {
            val local = devices.find { it.id == localId } ?: Player(localId, speaker.name)
            devices.remove(local)
            devices.add(0, local)
        }
        outputs = devices
        if (preferredId == null) preferredId = devices.firstOrNull()?.id
        val selected = player
        if (selected == null) {
            playback = Playback("")
            fullPlayer = false
            playbackError = if (devices.isEmpty()) "No players online" else "Choose an available player"
            if (page == Page.QUEUE) {
                catalogJob?.cancel()
                catalog = emptyList()
                loading = false
                catalogError = playbackError
            }
            return
        }
        val state = client.playback(selected)
        if (client !== service || selected.id != preferredId) return
        applyPlayback(state, forceQueue, startingPlayback)
    }

    private fun applyPlayback(state: Playback, forceQueue: Boolean, startingPlayback: Boolean = false) {
        val old = playback
        playback = state.copy(current = state.current?.let(::applyFavorite))
        // The first queue response after play or jump can still describe the idle queue.
        if (state.current == null && !startingPlayback) fullPlayer = false
        playbackError = null
        val queueChanged = old.queueId != state.queueId || old.total != state.total ||
            old.shuffled != state.shuffled
        if (page == Page.QUEUE && (forceQueue || queueChanged)) reload()
    }

    private fun command(
        refreshQueue: Boolean = false,
        startsPlayback: Boolean = false,
        action: suspend MusicService.(Player, Playback) -> Unit,
    ) {
        val selected = player ?: run {
            panel = Panel.Outputs
            return
        }
        val client = service
        val target = playback.queueId
        viewModelScope.launch {
            commandLock.withLock {
                if (selected.id != player?.id || client !== service || playback.queueId != target) return@withLock
                try {
                    client.action(selected, playback)
                    if (client === service && selected.id == preferredId) readPlayer(refreshQueue, startsPlayback)
                } catch (e: Exception) {
                    notifyUser(e.friendlyMessage())
                }
            }
        }
    }

    private fun applyFavorite(item: MusicItem): MusicItem {
        val favorite = changedFavorites[item.uri] ?: return item
        return item.copy(favorite = favorite)
    }

    fun toggleFavorite(item: MusicItem) {
        if (!favoritesInFlight.add(item.uri)) return
        val client = service
        val favorite = !item.favorite
        viewModelScope.launch {
            try {
                client.setFavorite(item, favorite)
                if (client !== service) return@launch
                changedFavorites[item.uri] = favorite
                playback = playback.copy(current = playback.current?.let(::applyFavorite))
                albums = albums.map(::applyFavorite)
                playlists = playlists.map(::applyFavorite)
                selectedPlaylist = selectedPlaylist?.let(::applyFavorite)
                playlistTracks = playlistTracks?.map(::applyFavorite)
                recommendations = recommendations.map { it.copy(items = it.items.map(::applyFavorite)) }
                if (item.kind == "track") {
                    favorites = favorites.filter { it.uri != item.uri }
                    if (favorite) favorites = listOf(applyFavorite(item)) + favorites
                }
                catalog = catalog.map(::applyFavorite)
                if (page == Page.LIBRARY && section == Section.FAVORITES) {
                    if (favorite) reload() else catalog = catalog.filter { it.uri != item.uri }
                }
                if ((panel as? Panel.Actions)?.item == item) dismiss()
                notifyUser(if (favorite) "Added to favorites" else "Removed from favorites")
            } catch (e: Exception) {
                if (client === service) notifyUser(e.friendlyMessage())
            } finally {
                favoritesInFlight.remove(item.uri)
            }
        }
    }

    suspend fun fetchQueue(queueId: String, offset: Int, limit: Int): List<MusicItem>? = try {
        service.queue(queueId, offset, limit)
    } catch (e: Exception) {
        notifyUser(e.friendlyMessage())
        null
    }

    fun transport(action: Transport) = command { player, _ -> control(player.id, action) }

    fun play(item: MusicItem, append: Boolean) = command(refreshQueue = true, startsPlayback = !append) { player, state ->
        play(state.queueId, item.uri, append)
        if (player.id != preferredId || this !== service) return@command
        panel = null
        if (append) notifyUser("Added to queue") else {
            if (item.kind == "playlist") playlistTrackIndex = -1
            fullPlayer = true
        }
    }

    fun jump(index: Int) = command(startsPlayback = true) { player, state ->
        jump(state.queueId, index)
        if (player.id == preferredId && this === service) {
            if (queueOrigin != null) back()
            fullPlayer = true
        }
    }

    fun seekBy(delta: Int) = command { player, state ->
        val duration = state.current?.duration ?: 0
        if (duration > 0) seek(player.id, (state.elapsed + delta).coerceIn(0, duration))
    }

    fun shuffle() = command { _, state -> shuffle(state.queueId, !state.shuffled) }

    private fun notifyUser(message: String) {
        notice = message
        notification?.cancel()
        notification = viewModelScope.launch {
            delay(4100)
            notice = null
        }
    }
}

private fun Exception.friendlyMessage() = when (this) {
    is CancellationException -> throw this
    is MusicError -> message ?: "Music Assistant could not complete this action."
    else -> "Could not complete this action. Please try again."
}
