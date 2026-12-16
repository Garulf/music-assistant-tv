package com.garulf.musicassistanttv

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

fun serverUrl(input: String): String {
    val address = input.trim()
    val raw = if ("://" in address) address else "https://$address"
    val url = raw.toHttpUrlOrNull()
    if (url == null || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        url.query != null || url.fragment != null || address.any { it.isWhitespace() || it == '\\' }
    ) {
        throw MusicError("Enter a Music Assistant host or an HTTPS server address.")
    }
    if (!url.isHttps) {
        throw MusicError("Use an HTTPS address to protect your Music Assistant access token.")
    }
    return url.toString().trimEnd('/').removeSuffix("/api")
}

class MusicAssistant internal constructor(baseUrl: String, token: String, http: OkHttpClient) : MusicService {
    constructor(baseUrl: String, token: String) : this(baseUrl, token, defaultClient)

    private val base = serverUrl(baseUrl)
    private val client = http.newBuilder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()
    private val authorization = token.trim().let {
        if (it.isEmpty() || it.any { c -> c !in '!'..'~' }) {
            throw MusicError("Enter the access token from your Music Assistant profile.")
        }
        "Bearer $it"
    }
    private val nextId = AtomicLong()

    internal suspend fun pairSpeaker(token: String) {
        command("sendspin/pair_web_player", JSONObject().put("pairing_token", token))
    }

    internal suspend fun exposeSpeaker(playerId: String) {
        val values = JSONObject().put("hide_in_ui", false)
        command("config/players/save", JSONObject().put("player_id", playerId).put("values", values))
    }

    override suspend fun players(): List<Player> =
        command("players/all").objects().mapNotNull { player ->
            val id = player.text("player_id") ?: return@mapNotNull null
            if (!player.optBoolean("available", true) || !player.optBoolean("enabled", true) ||
                player.optBoolean("hide_in_ui")
            ) return@mapNotNull null
            Player(
                id,
                player.text("display_name") ?: player.text("name") ?: id,
                player.optInt("volume_level", -1).takeIf { it in 0..100 }
            )
        }

    override suspend fun library(section: Section, offset: Int, limit: Int, favoriteOnly: Boolean): List<MusicItem> {
        val kind = when (section) {
            Section.ALBUMS -> "album"
            Section.PLAYLISTS -> "playlist"
            Section.TRACKS, Section.FAVORITES -> "track"
        }
        val args = JSONObject().put("offset", offset).put("limit", limit)
        if (favoriteOnly) args.put("favorite", true)
        return command("music/${kind}s/library_items", args).objects().map {
            item(it, kind, favoriteOnly = favoriteOnly)
        }
    }

    override suspend fun recommendations(): List<Shelf> = coroutineScope {
        val limit = Semaphore(3)
        command("music/recommendations").objects().take(8).map { row ->
            async {
                val title = row.text("name") ?: return@async null
                val entries = row.optJSONArray("items") ?: run {
                    val provider = row.text("provider") ?: return@async null
                    val id = row.text("item_id") ?: return@async null
                    val args = JSONObject().put("provider", provider).put("item_id", id)
                    try {
                        limit.withPermit { command("music/recommendations/items", args) as? JSONArray }
                    } catch (_: MusicError) {
                        null
                    }
                } ?: return@async null
                val items = (0 until entries.length()).mapNotNull { index ->
                    val media = entries.optJSONObject(index) ?: return@mapNotNull null
                    if (media.text("uri") == null ||
                        media.text("media_type") !in setOf("album", "track", "playlist", "radio", "artist")
                    ) return@mapNotNull null
                    item(media)
                }.distinctBy { it.uri }.take(18)
                if (items.isEmpty()) null else Shelf(title, items)
            }
        }.awaitAll().filterNotNull()
    }

    override suspend fun search(query: String): List<MusicItem> {
        val kinds = listOf("track", "album", "playlist")
        val args = JSONObject()
            .put("search_query", query.trim())
            .put("media_types", JSONArray(kinds))
            .put("limit", 20)
        val results = command("music/search", args) as? JSONObject ?: invalidResponse()
        return kinds.flatMap { kind ->
            results.optJSONArray("${kind}s")?.objects()?.map { item(it, kind) }.orEmpty()
        }.distinctBy { it.uri }
    }

    override suspend fun playlistTracks(playlist: MusicItem): List<MusicItem> =
        withContext(Dispatchers.IO) {
            val (provider, id) = mediaSource(playlist.uri, "playlist", "This playlist cannot be opened.")
            val args = JSONObject().put("item_id", id).put("provider_instance_id_or_domain", provider)
                .put("limit", 0)
            command("music/playlists/playlist_tracks", args).objects().map { item(it) }
        }

    private fun mediaSource(uri: String, kind: String, error: String): Pair<String, String> {
        val provider = uri.substringBefore("://", "")
        val id = uri.substringAfter("$provider://$kind/", "")
        if (provider.isBlank() || id.isBlank()) throw MusicError(error)
        return provider to id
    }

    override suspend fun setFavorite(item: MusicItem, favorite: Boolean) {
        val (provider, id) = mediaSource(item.uri, item.kind, "This item cannot be saved to favorites.")
        if (favorite) {
            command("music/favorites/add_item", JSONObject().put("item", item.uri))
            return
        }
        val libraryId = if (provider == "library") id else {
            val lookup = JSONObject().put("media_type", item.kind).put("item_id", id)
                .put("provider_instance_id_or_domain", provider)
            val match = command("music/get_library_item", lookup) as? JSONObject
            match?.text("item_id") ?: throw MusicError("Could not find this item in your library.")
        }
        val args = JSONObject().put("media_type", item.kind).put("library_item_id", libraryId)
        command("music/favorites/remove_item", args)
    }

    override suspend fun playback(player: Player): Playback {
        val result = command("player_queues/get_active_queue", JSONObject().put("player_id", player.id))
        if (result === JSONObject.NULL) return Playback(player.id)
        val queue = result as? JSONObject ?: invalidResponse()
        val current = queue.optJSONObject("current_item")
        val state = queue.text("state")
        val media = if (state == "idle") null else current?.let { item(it) }
        val playing = state == "playing"
        val now = System.currentTimeMillis() / 1000.0
        val updated = queue.optDouble("elapsed_time_last_updated", now)
        val delta = if (playing && updated > 0) (now - updated).coerceAtLeast(0.0) else 0.0
        val elapsed = queue.optDouble("elapsed_time", 0.0) + delta * queue.optDouble("playback_speed", 1.0)
        return Playback(
            queueId = queue.text("queue_id") ?: player.id,
            current = media,
            playing = playing,
            elapsed = elapsed.toInt().coerceIn(0, media?.duration?.takeIf { it > 0 } ?: Int.MAX_VALUE),
            index = queue.optInt("current_index", current?.optInt("index", -1) ?: -1),
            total = queue.optInt("items"),
            shuffled = queue.optBoolean("shuffle_enabled")
        )
    }

    override suspend fun queue(queueId: String, offset: Int, limit: Int): List<MusicItem> {
        val args = JSONObject().put("queue_id", queueId).put("offset", offset).put("limit", limit)
        return command("player_queues/items", args).objects().map { item(it) }
    }

    override suspend fun play(queueId: String, uri: String, append: Boolean) {
        val args = JSONObject().put("queue_id", queueId).put("media", uri)
            .put("option", if (append) "add" else "replace")
        command("player_queues/play_media", args)
    }

    override suspend fun control(playerId: String, action: Transport) {
        val name = if (action == Transport.TOGGLE) "play_pause" else action.name.lowercase()
        command("players/cmd/$name", JSONObject().put("player_id", playerId))
    }

    override suspend fun jump(queueId: String, index: Int) {
        command("player_queues/play_index", JSONObject().put("queue_id", queueId).put("index", index))
    }

    override suspend fun seek(playerId: String, seconds: Int) {
        command("players/cmd/seek", JSONObject().put("player_id", playerId).put("position", seconds))
    }

    override suspend fun shuffle(queueId: String, enabled: Boolean) {
        command("player_queues/shuffle", JSONObject().put("queue_id", queueId).put("shuffle_enabled", enabled))
    }

    private fun item(entry: JSONObject, kind: String = "track", favoriteOnly: Boolean = false): MusicItem {
        val media = entry.optJSONObject("media_item") ?: entry
        val album = media.optJSONObject("album")
        val artists = media.optJSONArray("artists")?.objects()
            ?.mapNotNull { it.text("name") }?.joinToString(", ").orEmpty()
        return MusicItem(
            uri = media.text("uri") ?: entry.text("queue_item_id") ?: invalidResponse(),
            title = media.text("name") ?: entry.text("name") ?: "Untitled",
            subtitle = artists.ifEmpty { media.text("owner") ?: album?.text("name").orEmpty() },
            album = album?.text("name").orEmpty(),
            image = entry.optJSONObject("image")?.let(::imageUrl) ?: album?.let(::artwork) ?: artwork(media),
            duration = entry.optInt("duration", media.optInt("duration")).coerceAtLeast(0),
            kind = media.text("media_type") ?: kind,
            favorite = favoriteOnly || media.optBoolean("favorite")
        )
    }

    private fun artwork(media: JSONObject): String? {
        media.optJSONObject("image")?.let(::imageUrl)?.let { return it }
        val images = media.optJSONObject("metadata")?.optJSONArray("images")?.objects() ?: return null
        return images.sortedBy { it.text("type") != "thumb" }.firstNotNullOfOrNull(::imageUrl)
    }

    private fun imageUrl(image: JSONObject): String? {
        image.text("proxy_id")?.takeIf { it.matches(proxyId) }?.let {
            return "$base/imageproxy/$it?size=512"
        }
        val url = image.text("path")?.toHttpUrlOrNull() ?: return null
        return url.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }?.toString()
    }

    private suspend fun command(name: String, args: JSONObject = JSONObject()): Any = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("message_id", nextId.incrementAndGet().toString())
            .put("command", name)
            .put("args", args)
        val request = Request.Builder()
            .url("$base/api")
            .header("Authorization", authorization)
            .post(payload.toString().toRequestBody(json))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    401 -> throw MusicError("Music Assistant rejected the token. Check your profile for a valid token.")
                    403 -> throw MusicError("This account does not have permission for that action.")
                    in 300..399, 404 -> throw MusicError("Check your Music Assistant server address.")
                    !in 200..299 -> throw MusicError("Music Assistant could not complete the request (HTTP ${response.code}).")
                }
                val body = response.body.string().trim()
                when (body.firstOrNull()) {
                    '[', '{' -> JSONTokener(body).nextValue()
                    else -> if (body == "null" || body == "true" || body.isEmpty()) JSONObject.NULL else invalidResponse()
                }
            }
        } catch (_: IOException) {
            throw MusicError("Cannot reach Music Assistant. Check your network and server address.")
        } catch (_: JSONException) {
            invalidResponse()
        }
    }

    private companion object {
        val proxyId = Regex("[a-zA-Z0-9_-]+")
        val json = "application/json".toMediaType()
        val defaultClient = OkHttpClient()
    }
}

private fun JSONObject.text(key: String): String? =
    (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }

private fun Any.objects(): List<JSONObject> {
    val array = this as? JSONArray ?: invalidResponse()
    return List(array.length()) { array.optJSONObject(it) ?: invalidResponse() }
}

private fun invalidResponse(): Nothing = throw MusicError("Unexpected response. Check your Music Assistant server address.")
