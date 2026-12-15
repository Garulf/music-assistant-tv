package com.garulf.musicassistanttv.update

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal const val testVersion = "0.2.0"
internal const val testApk = "Music-Assistant-TV-v0.2.0.apk"
internal val digest = "apk".encodeUtf8().sha256().hex()

internal fun metadata(version: String = testVersion, sums: String? = null): String {
    val preview = "-rc." in version
    val assets = if (sums == null) "" else """,{"name":"$sums","id":22,"state":"uploaded"}"""
    return """
        {
          "tag_name":"${if (preview) "release-preview" else "v$version"}",
          "prerelease":$preview,"draft":false,"body":"New music",
          "assets":[{
            "name":"Music-Assistant-TV-v$version.apk","size":3,"id":11,"state":"uploaded",
            "url":"https://others.example/bad","digest":${if (sums == null) "\"sha256:$digest\"" else "null"}
          }$assets]
        }
    """.trimIndent()
}

internal fun fakeFeed(block: (Request) -> Response): ReleaseFeed =
    ReleaseFeed(OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        assertTrue(request.url.isHttps)
        assertNull(request.header("Authorization"))
        block(request)
    }.build())

internal fun Request.reply(body: String = "", code: Int = 200, location: String? = null): Response =
    Response.Builder().code(code).message("test").request(this).protocol(Protocol.HTTP_1_1)
        .apply { if (location != null) header("Location", location) }.body(body.toResponseBody()).build()

class ReleaseFeedTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun codesMatchTheFirstReleaseAndKeepPreviewUpdatesBelowStable() {
        assertEquals(1_000L, releaseCode("0.1.0"))
        assertEquals(100_001L, releaseCode("0.1.1-rc.1"))
        assertEquals(100_999L, releaseCode("0.1.1-rc.999"))
        assertEquals(101_000L, releaseCode("0.1.1"))
        assertEquals(10_203_000L, releaseCode("1.2.3"))
        for (version in listOf("0.100.0", "999.0.0", "1.0.0-beta", "2.3.4-rc.0", "2.3.4-rc.1000")) {
            assertThrows(UpdateFailure::class.java) { releaseCode(version) }
        }
    }

    @Test
    fun betaComparesTheNewestPreviewWithStableAndHandlesMissingPreviews() {
        var preview: String? = null
        val feed = fakeFeed { request ->
            when (request.url.encodedPath) {
                "/repos/Garulf/music-assistant-tv/releases/latest" -> request.reply(metadata())
                "/repos/Garulf/music-assistant-tv/releases/tags/release-preview" ->
                    preview?.let { request.reply(metadata(it)) } ?: request.reply(code = 404)
                else -> error("Unexpected request")
            }
        }
        assertEquals(testVersion, feed.latest(true).version)
        preview = "0.2.0-rc.8"
        assertEquals(testVersion, feed.latest(true).version)
        preview = "0.2.1-rc.1"
        assertEquals(preview, feed.latest(true).version)
        assertEquals("New music", feed.latest(false).notes)
        assertEquals(testVersion, feed.latest(false).version)
    }

    @Test
    fun rejectsDraftsAmbiguousAssetsBadHashesOversizedFilesAndWrongTags() {
        val json = JSONObject(metadata())
        val assets = json.getJSONArray("assets")
        assets.put(assets.getJSONObject(0))
        for (body in listOf(
            json.toString(),
            JSONObject(metadata()).put("draft", true).toString(),
            JSONObject(metadata()).put("tag_name", "v0.2.1").toString(),
            metadata().replace(digest, "bad"),
            metadata().replace("\"size\":3", "\"size\":500000000"),
            metadata().replace("uploaded", "starter"),
            metadata().replace("Music-Assistant-TV-", "Other-App-"),
            metadata("0.2.0-rc.1"),
        )) {
            assertThrows(UpdateFailure::class.java) { parseRelease(body, preview = false) }
        }
    }

    @Test
    fun streamsFromGitHubOnlyAndChecksThePublishedDigest() {
        val feed = fakeFeed { request ->
            assertEquals("application/octet-stream", request.header("Accept"))
            when (request.url.host) {
                "api.github.com" -> {
                    assertTrue(request.url.encodedPath.endsWith("/releases/assets/11"))
                    request.reply(code = 302, location = "https://release-assets.githubusercontent.com/item")
                }
                "release-assets.githubusercontent.com" -> request.reply("apk")
                else -> error("Unexpected download host")
            }
        }
        val progress = mutableListOf<Int>()
        val file = files.newFile()
        assertEquals(digest, feed.download(parseRelease(metadata(), false), file) { progress.add(it) })
        assertEquals(100, progress.last())
        assertEquals("apk", file.readText())
    }

    @Test
    fun acceptsBothChecksumFormatsAndRequiresAnExactUnambiguousFilename() {
        for (name in listOf("SHA256SUMS", "$testApk.sha256")) {
            val feed = fakeFeed { request ->
                if (request.url.encodedPath.endsWith("/22")) request.reply("$digest  $testApk\n")
                else request.reply("apk")
            }
            val release = parseRelease(metadata(sums = name), false)
            assertEquals(digest, feed.download(release, files.newFile()) {})
        }
        assertThrows(UpdateFailure::class.java) { checksum("$digest  $testApk.old", testApk) }
        assertThrows(UpdateFailure::class.java) { checksum("$digest  $testApk\n$digest  $testApk", testApk) }
    }

    @Test
    fun rejectsInsecureRedirectsAndCorruptedOrIncompleteDownloads() {
        val release = parseRelease(metadata(), false)
        for (target in listOf(
            "http://release-assets.githubusercontent.com/item",
            "https://release-assets.githubusercontent.com.example/item",
            "https://user@objects.githubusercontent.com/item",
            "https://objects.githubusercontent.com:8443/item",
        )) {
            val feed = fakeFeed { it.reply(code = 302, location = target) }
            assertThrows(UpdateFailure::class.java) { feed.download(release, files.newFile()) {} }
        }
        for (body in listOf("ap", "apx", "apk1")) {
            val feed = fakeFeed { it.reply(body) }
            assertThrows(UpdateFailure::class.java) { feed.download(release, files.newFile()) {} }
        }
    }

    @Test
    fun requiresExactPackageVersionAndNonEmptyMatchingSigners() {
        val release = parseRelease(metadata(), false)
        val installed = PackageIdentity("com.garulf.musicassistanttv", "0.1.0", 1000, setOf("A"))
        val valid = installed.copy(version = release.version, code = release.code)
        installed.verifyUpdate(valid, release)
        for (invalid in listOf(
            valid.copy(name = "other.package"),
            valid.copy(version = "0.3.0"),
            valid.copy(code = 900),
            valid.copy(signers = emptySet()),
            valid.copy(signers = setOf("B")),
            valid.copy(signers = setOf("A", "B")),
        )) {
            assertThrows(UpdateFailure::class.java) { installed.verifyUpdate(invalid, release) }
        }
        for (code in listOf(valid.code, valid.code + 1)) {
            assertThrows(UpdateFailure::class.java) { installed.copy(code = code).verifyUpdate(valid, release) }
        }
    }
}
