package com.garulf.musicassistanttv.update

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.ByteString.Companion.toByteString

private const val RELEASES = "https://api.github.com/repos/Garulf/music-assistant-tv/releases/"
private val assetHosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")

internal class ReleaseFeed(http: OkHttpClient = OkHttpClient()) {
    private val client = http.newBuilder()
        .followRedirects(false)
        .callTimeout(2, TimeUnit.MINUTES)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun latest(beta: Boolean): Release {
        val stable = metadata("latest", preview = false)!!
        if (!beta) return stable
        val preview = metadata("tags/release-preview", preview = true)
        return if (preview != null && preview.code > stable.code) preview else stable
    }

    private fun metadata(path: String, preview: Boolean): Release? =
        request((RELEASES + path).toHttpUrl(), binary = false).use { response ->
            if (preview && response.code == 404) return null
            parseRelease(response.readText(1024 * 1024), preview)
        }

    fun download(release: Release, destination: File, onProgress: (Int) -> Unit): String {
        val expected = release.digest ?: asset(release.sumsId!!).use {
            checksum(it.readText(64 * 1024), release.filename)
        }
        val digest = MessageDigest.getInstance("SHA-256")
        asset(release.assetId).use { response ->
            response.requireOk()
            val input = response.body.byteStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            destination.outputStream().use { output ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > release.bytes) corrupt()
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    onProgress((total * 100 / release.bytes).toInt())
                }
            }
            if (total != release.bytes || digest.digest().toByteString().hex() != expected) corrupt()
        }
        return expected
    }

    private fun asset(id: Long): Response {
        val url = (RELEASES + "assets/$id").toHttpUrl()
        val response = request(url, binary = true)
        if (!response.isRedirect) return response
        val target = response.use { it.header("Location")?.let(url::resolve) }
        if (target == null || !target.isHttps || target.port != 443 || target.host !in assetHosts ||
            target.username.isNotEmpty() || target.password.isNotEmpty()
        ) throw UpdateFailure("GitHub returned an unexpected download location.")
        return request(target, binary = true)
    }

    private fun request(url: HttpUrl, binary: Boolean): Response {
        val request = Request.Builder()
            .url(url)
            .header("Accept", if (binary) "application/octet-stream" else "application/vnd.github+json")
            .header("User-Agent", "Music-Assistant-TV")
            .build()
        return client.newCall(request).execute()
    }

    private fun Response.requireOk() {
        when {
            code == 200 -> return
            code == 429 || code == 403 && header("X-RateLimit-Remaining") == "0" ->
                throw UpdateFailure("GitHub is limiting requests. Try again later.")
            code == 401 || code == 403 || code == 404 ->
                throw UpdateFailure("No release is available on GitHub. Try again later.")
            else -> throw UpdateFailure("Could not reach the release on GitHub. Try again later.")
        }
    }

    private fun Response.readText(limit: Long): String {
        requireOk()
        val source = body.source()
        if (source.request(limit + 1)) throw UpdateFailure("The release response was too large.")
        return source.readUtf8()
    }

    private fun corrupt(): Nothing = throw UpdateFailure("The download failed verification. Download it again.")
}
