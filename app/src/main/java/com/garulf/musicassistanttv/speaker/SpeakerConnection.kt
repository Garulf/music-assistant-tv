package com.garulf.musicassistanttv.speaker

import com.garulf.musicassistanttv.Connection
import com.garulf.musicassistanttv.MusicError
import com.garulf.musicassistanttv.serverUrl
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.WireVersion
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal fun customEndpoint(input: String): String? {
    val address = input.trim()
    if (address.isEmpty()) return ""
    if (!address.startsWith("wss://", ignoreCase = true)) return null
    if (address.any { it.isWhitespace() || it == '\\' }) return null
    val authority = address.substringAfter("://").substringBefore('/')
    if (authority.isBlank() || '@' in authority) return null
    val target = ("https://" + address.substringAfter("://")).toHttpUrlOrNull() ?: return null
    if (target.username.isNotEmpty() || target.password.isNotEmpty() || target.query != null || target.fragment != null) return null
    return "wss://" + target.toString().removePrefix("https://")
}

internal fun Connection.speakerEndpoint(custom: String, wire: WireVersion): Endpoint.WebSocket {
    if (custom.isNotBlank()) return Endpoint.WebSocket(requireNotNull(customEndpoint(custom)), wire)
    val url = "wss://" + serverUrl(this.url).removePrefix("https://") + "/sendspin"
    return Endpoint.WebSocket(url, wire, authToken = token.trim())
}

internal fun serverWire(schema: Int, version: String): WireVersion? {
    val patch = Regex("""^2\.10\.(\d+)""").find(version)?.groupValues?.get(1)?.toIntOrNull()
    val beta = Regex("""^2\.11\.0b(\d+)""").find(version)?.groupValues?.get(1)?.toIntOrNull()
    return when {
        schema in 1..44 -> null
        schema >= 96 && beta != null && beta <= 11 -> WireVersion.SPEC_1_0
        schema >= 96 || patch != null && patch >= 14 -> WireVersion.SPEC_1_0_RC2
        patch != null && patch >= 7 -> WireVersion.SPEC_1_0
        schema == 0 -> WireVersion.SPEC_1_0_RC2
        else -> WireVersion.LEGACY_9
    }
}

private val infoClient = OkHttpClient.Builder()
    .followRedirects(false)
    .callTimeout(8, TimeUnit.SECONDS)
    .build()

internal fun readWire(connection: Connection): WireVersion? {
    val request = Request.Builder().url(serverUrl(connection.url) + "/info").build()
    val info = runCatching {
        infoClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) JSONObject(response.body.string()) else null
        }
    }.getOrNull()
    return serverWire(info?.optInt("schema_version") ?: 0, info?.optString("server_version").orEmpty())
}

// MA hides session players by default. Save visibility once so later user changes take precedence.
internal suspend fun showSpeaker(
    server: String,
    endpoint: String,
    localId: String,
    alreadySaved: (String) -> Boolean,
    remember: (String) -> Unit,
    expose: suspend (String) -> Unit,
): Boolean {
    if (endpoint.isNotEmpty() || !Regex("[A-Za-z0-9_-]{43}").matches(localId)) return false
    val digest = MessageDigest.getInstance("SHA-256").digest("${serverUrl(server)}|$localId".toByteArray())
    val key = "shown-" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    if (alreadySaved(key)) return true
    return try {
        expose(localId)
        remember(key)
        true
    } catch (_: MusicError) {
        false
    }
}
