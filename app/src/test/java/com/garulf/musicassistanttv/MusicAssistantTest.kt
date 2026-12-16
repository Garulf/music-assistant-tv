package com.garulf.musicassistanttv

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MusicAssistantTest {
    private val server = MockWebServer()
    private lateinit var api: MusicAssistant

    @Before
    fun start() {
        server.start()
        val endpoint = server.url("/ma/api")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            check(request.url == endpoint.newBuilder().scheme("https").build())
            chain.proceed(request.newBuilder().url(endpoint).build())
        }.build()
        api = MusicAssistant(httpsUrl("/ma/api/"), " example-token ", client)
    }

    private fun httpsUrl(path: String) = server.url(path).newBuilder().scheme("https").build().toString()

    @After
    fun stop() = server.close()

    @Test
    fun normalizesHostsAndRejectsInsecureOrAmbiguousAddresses() {
        assertEquals("https://music.local", serverUrl(" music.local "))
        assertEquals("https://music.local:8443/ma", serverUrl("https://music.local:8443/ma/api/"))
        for (invalid in listOf("", "ftp://music", "http://music.local", "http://localhost.example",
            "http://localhost", "http://127.0.0.1:8095", "http://[::1]:8095",
            "https://user:pass@music", "https://music/#top", "https://music/?token=x")) {
            assertThrows(MusicError::class.java) { serverUrl(invalid) }
        }
        assertThrows(MusicError::class.java) { MusicAssistant("music.local", "example\nheader") }
    }

    @Test
    fun postsWithBearerAuthAndOnlyReturnsAvailablePlayers() = runBlocking {
        respond(
            """[
                {"player_id":"a","name":"Kitchen","volume_level":32,"available":true},
                {"player_id":"b","display_name":"TV","volume_level":null},
                {"player_id":"c","available":false},
                {"player_id":"d","hide_in_ui":true},
                {"player_id":"e","enabled":false}
            ]"""
        )
        assertEquals(listOf(Player("a", "Kitchen", 32), Player("b", "TV")), api.players())
        assertEquals(0, args("players/all").length())
    }

    @Test
    fun pagesFavoriteTracksAndResolvesLocalArtworkOnTheSameServer() = runBlocking {
        respond(
            """[{
                "uri":"library://track/1","name":"Signal","duration":154.7,
                "artists":[{"name":"A"},{"name":"B"}],
                "album":{"image":{"proxy_id":"cover123","path":"/mnt/music/art.jpg"}}
            }]"""
        )
        val item = api.library(Section.FAVORITES, 40, 20).single()
        assertEquals(
            MusicItem("library://track/1", "Signal", "A, B", httpsUrl("/ma/imageproxy/cover123?size=512"),
                duration = 154, favorite = true),
            item
        )
        val request = args("music/tracks/library_items")
        assertTrue(request.getBoolean("favorite"))
        assertEquals(40, request.getInt("offset"))
        assertEquals(20, request.getInt("limit"))
    }

    @Test
    fun browsesAProviderPlaylistInOrderIncludingRepeatedTracks() = runBlocking {
        val playlist = MusicItem("music_1://playlist/folder/list", "Late", kind = "playlist")
        val track = """{"uri":"music_1://track/2","name":"Signal","duration":190,
            "artists":[{"name":"A"}],"album":{"name":"Light"},"favorite":true}"""
        respond("""[$track,{"uri":"library://track/1","name":"Moon"},$track]""")
        val tracks = api.playlistTracks(playlist)
        assertEquals(listOf("Signal", "Moon", "Signal"), tracks.map { it.title })
        assertEquals(MusicItem("music_1://track/2", "Signal", "A", duration = 190,
            favorite = true, album = "Light"), tracks.first())
        assertEquals(tracks.first(), tracks.last())
        val request = args("music/playlists/playlist_tracks")
        assertEquals("folder/list", request.getString("item_id"))
        assertEquals("music_1", request.getString("provider_instance_id_or_domain"))
        assertEquals(0, request.getInt("limit"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun browsesAnEmptyLibraryPlaylistByLibraryId() = runBlocking {
        respond("[]")
        assertTrue(api.playlistTracks(MusicItem("library://playlist/12", "Empty", kind = "playlist")).isEmpty())
        val request = args("music/playlists/playlist_tracks")
        assertEquals("12", request.getString("item_id"))
        assertEquals("library", request.getString("provider_instance_id_or_domain"))
    }

    @Test
    fun rejectsMalformedPlaylistUrisBeforeRequestingTracks() {
        for (uri in listOf("library://playlist/", "library://album/1", "://playlist/2")) {
            assertThrows(MusicError::class.java) {
                runBlocking { api.playlistTracks(MusicItem(uri, "Invalid", kind = "playlist")) }
            }
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun addsByUriAndRemovesByLibraryId() = runBlocking {
        val album = MusicItem("library://album/42", "Afterglow", kind = "album")
        respond("null")
        api.setFavorite(album, true)
        assertEquals(album.uri, args("music/favorites/add_item").getString("item"))
        respond("null")
        api.setFavorite(album, false)
        val remove = args("music/favorites/remove_item")
        assertEquals("album", remove.getString("media_type"))
        assertEquals("42", remove.getString("library_item_id"))
    }

    @Test
    fun resolvesProviderFavoritesBeforeRemoval() = runBlocking {
        respond("""{"playlists":[{"uri":"music_1://playlist/folder/list","name":"Late","favorite":true}]}""")
        val playlist = api.search("Late").single()
        args("music/search")
        assertTrue(playlist.favorite)
        respond("""{"provider":"library","item_id":"12"}""")
        respond("null")
        api.setFavorite(playlist, false)
        val lookup = args("music/get_library_item")
        assertEquals("playlist", lookup.getString("media_type"))
        assertEquals("folder/list", lookup.getString("item_id"))
        assertEquals("music_1", lookup.getString("provider_instance_id_or_domain"))
        assertEquals("12", args("music/favorites/remove_item").getString("library_item_id"))
    }

    @Test
    fun missingLibraryMappingCannotRemoveAnUnrelatedItemWithTheSameId() {
        respond("null")
        assertThrows(MusicError::class.java) {
            runBlocking { api.setFavorite(MusicItem("external://track/42", "Signal"), false) }
        }
        args("music/get_library_item")
        assertEquals(1, server.requestCount)
    }

    @Test
    fun combinesSearchResultsAndPrefersThumbnailsWithoutLeakingAuth() = runBlocking {
        respond(
            """{
                "tracks":[{"uri":"library://track/1","name":"Moon","metadata":{"images":[
                    {"type":"fanart","path":"https://art.example/fan.jpg"},
                    {"type":"thumb","path":"https://art.example/thumb.jpg"}
                ]}}],
                "albums":[{"uri":"library://album/2","name":"Moonlight","image":{"path":"https://u:p@art.example/"}}],
                "playlists":[{"uri":"library://playlist/3","name":"Night","owner":"Me"}]
            }"""
        )
        val results = api.search(" moon ")
        assertEquals(listOf("track", "album", "playlist"), results.map { it.kind })
        assertEquals("https://art.example/thumb.jpg", results.first().image)
        assertNull(results[1].image)
        assertEquals("Me", results.last().subtitle)
        assertEquals("moon", args("music/search").getString("search_query"))
    }

    @Test
    fun readsTheGroupQueueAndDoesNotAdvancePausedTracks() = runBlocking {
        respond(
            """{
                "queue_id":"group","current_index":2,"items":9,"shuffle_enabled":true,
                "state":"paused","elapsed_time":32.5,"elapsed_time_last_updated":123,
                "current_item":{"name":"A - Signal","duration":200,
                    "media_item":{"uri":"library://track/1","name":"Signal","artists":[{"name":"A"}]}}
            }"""
        )
        val state = api.playback(Player("a", "Kitchen"))
        assertEquals(Playback("group", MusicItem("library://track/1", "Signal", "A", duration = 200),
            playing = false, elapsed = 32, index = 2, total = 9, shuffled = true), state)
        assertEquals("a", args("player_queues/get_active_queue").getString("player_id"))
        respond("null")
        assertEquals(Playback("a"), api.playback(Player("a", "Kitchen")))
    }

    @Test
    fun idleQueueKeepsItsPositionWithoutReportingTheLastSongAsPaused() = runBlocking {
        respond("""{"queue_id":"room","state":"idle","items":4,"current_item":{"index":2,"queue_item_id":"q1","name":"A"}}""")
        val state = api.playback(Player("room", "Kitchen"))
        assertEquals(Playback("room", index = 2, total = 4), state)
    }

    @Test
    fun readsPartialQueueItemsAndBoundsElapsedTimeByDuration() = runBlocking {
        val track = """{"queue_item_id":"q1","name":"Radio edit","duration":42,"media_item":null}"""
        respond("""{"state":"playing","elapsed_time":12,"elapsed_time_last_updated":1,"current_item":$track}""")
        val state = api.playback(Player("a", "Kitchen"))
        assertTrue(state.playing)
        assertEquals(42, state.elapsed)
        args("player_queues/get_active_queue")
        respond("[$track]")
        assertEquals(state.current, api.queue("group", 4, 10).single())
        val request = args("player_queues/items")
        assertEquals("group", request.getString("queue_id"))
        assertEquals(4, request.getInt("offset"))
        assertEquals(10, request.getInt("limit"))
    }

    @Test
    fun routesCommandsToTheSelectedQueueOrPlayer() = runBlocking {
        for (append in listOf(true, false)) {
            respond("null")
            api.play("group", "library://album/1", append)
            val request = args("player_queues/play_media")
            assertEquals("group", request.getString("queue_id"))
            assertEquals("library://album/1", request.getString("media"))
            assertEquals(if (append) "add" else "replace", request.getString("option"))
        }
        respond("null")
        api.control("a", Transport.TOGGLE)
        assertEquals("a", args("players/cmd/play_pause").getString("player_id"))
        respond("null")
        api.control("a", Transport.VOLUME_UP)
        assertEquals("a", args("players/cmd/volume_up").getString("player_id"))
        respond("null")
        api.seek("a", 52)
        assertEquals(52, args("players/cmd/seek").getInt("position"))
        respond("null")
        api.jump("group", 5)
        assertEquals(5, args("player_queues/play_index").getInt("index"))
        respond("null")
        api.shuffle("group", true)
        assertTrue(args("player_queues/shuffle").getBoolean("shuffle_enabled"))
    }

    @Test
    fun rejectsRedirectsAndDoesNotExposeServerResponsesInErrors() {
        server.enqueue(MockResponse.Builder().code(307).addHeader("Location", "/other").build())
        respond("example-token", 401)
        respond("example-token", 403)
        respond("<html>example-token</html>")
        repeat(4) {
            val failure = assertThrows(MusicError::class.java) { runBlocking { api.players() } }
            assertFalse(failure.message.orEmpty().contains("example-token"))
            args("players/all")
        }
        assertEquals(4, server.requestCount)
    }

    @Test
    fun recommendationsLoadBothInlineAndLazyRowsAndIgnoreFolders() = runBlocking {
        respond("""[
            {"name":"Recently played","provider":"library","item_id":"recent"},
            {"name":"New","items":[{"uri":"lib://album/1","name":"The Record","media_type":"album"}]},
            {"name":"Empty","items":[{"media_type":"folder","uri":"folder://all"}]}
        ]""")
        respond("""[{"uri":"lib://track/8","name":"Blue","media_type":"track","image":{"proxy_id":"cover"}}]""")
        val rows = api.recommendations()
        assertEquals(listOf("Recently played", "New"), rows.map { it.title })
        assertEquals("Blue", rows.first().items.single().title)
        assertEquals("album", rows.last().items.single().kind)
        args("music/recommendations")
        val request = args("music/recommendations/items")
        assertEquals("recent", request.getString("item_id"))
        assertEquals("library", request.getString("provider"))
    }

    @Test
    fun speakerPairingAndVisibilityOnlyAffectThisPlayer() = runBlocking {
        respond("true")
        api.pairSpeaker("pairing-example")
        assertEquals("pairing-example", args("sendspin/pair_web_player").getString("pairing_token"))
        respond("true")
        api.exposeSpeaker("example-tv")
        val save = args("config/players/save")
        assertEquals("example-tv", save.getString("player_id"))
        assertEquals(1, save.getJSONObject("values").length())
        assertFalse(save.getJSONObject("values").getBoolean("hide_in_ui"))
    }

    private fun respond(body: String, status: Int = 200) {
        server.enqueue(MockResponse.Builder().code(status).body(body).build())
    }

    private fun args(command: String): JSONObject {
        val request = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        assertEquals("POST", request.method)
        assertEquals("/ma/api", request.target)
        assertEquals("Bearer example-token", request.headers["Authorization"])
        val payload = JSONObject(checkNotNull(request.body).utf8())
        assertTrue(payload.getString("message_id").isNotBlank())
        assertEquals(command, payload.getString("command"))
        return payload.getJSONObject("args")
    }
}
