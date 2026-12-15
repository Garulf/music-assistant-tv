package com.garulf.musicassistanttv.update

import java.io.IOException
import org.json.JSONObject

internal class UpdateFailure(message: String) : IOException(message)

internal data class Release(
    val version: String,
    val code: Long,
    val notes: String,
    val assetId: Long,
    val bytes: Long,
    val digest: String?,
    val sumsId: Long?,
) {
    val filename get() = "Music-Assistant-TV-v$version.apk"
}

private val versionPattern = Regex("""(0|[1-9]\d{0,2})\.(0|[1-9]\d?)\.(0|[1-9]\d?)(?:-rc\.([1-9]\d{0,2}))?""")
private val sha256 = Regex("[a-fA-F0-9]{64}")

// Mirrors the versionCode assigned by app/build.gradle.kts, including the first release.
internal fun releaseCode(version: String): Long {
    val match = versionPattern.matchEntire(version) ?: invalidRelease()
    val (major, minor, patch, rc) = match.destructured
    if (major.toInt() > 209) invalidRelease()
    val stable = if (version.substringBefore('-') == "0.1.0") 1000L
        else (major.toLong() * 10000 + minor.toLong() * 100 + patch.toLong()) * 1000
    return if (rc.isEmpty()) stable else stable - 1000 + rc.toLong()
}

internal fun parseRelease(body: String, preview: Boolean): Release {
    val data = JSONObject(body)
    if (data.optBoolean("draft") || data.optBoolean("prerelease") != preview) invalidRelease()
    val assets = data.getJSONArray("assets")
    val uploaded = (0 until assets.length()).map(assets::getJSONObject)
        .filter { it.optString("state") == "uploaded" }
    val apk = uploaded.singleOrNull { it.optString("name").endsWith(".apk") } ?: invalidRelease()
    val name = apk.getString("name")
    val version = name.removePrefix("Music-Assistant-TV-v").removeSuffix(".apk")
    if (name != "Music-Assistant-TV-v$version.apk" || ("-rc." in version) != preview) invalidRelease()
    val tag = if (preview) "release-preview" else "v$version"
    if (data.getString("tag_name") != tag) invalidRelease()
    val bytes = apk.getLong("size")
    if (bytes !in 1..(128L * 1024 * 1024)) invalidRelease()
    val digest = if (apk.isNull("digest")) null else {
        val raw = apk.getString("digest")
        if (!raw.startsWith("sha256:") || !sha256.matches(raw.substringAfter(':'))) invalidRelease()
        raw.substringAfter(':').lowercase()
    }
    val sumsId = uploaded.singleOrNull {
        it.optString("name") in listOf("SHA256SUMS", "$name.sha256")
    }?.assetId()
    if (digest == null && sumsId == null) invalidRelease()
    val notes = if (data.isNull("body")) "" else data.getString("body").trim().take(8000)
    return Release(version, releaseCode(version), notes, apk.assetId(), bytes, digest, sumsId)
}

internal fun checksum(sums: String, filename: String): String {
    val pattern = Regex("""([a-fA-F0-9]{64}) [ *]${Regex.escape(filename)}""")
    return sums.lineSequence().mapNotNull { pattern.matchEntire(it)?.groupValues?.get(1) }
        .singleOrNull()?.lowercase() ?: invalidRelease()
}

private fun JSONObject.assetId(): Long = getLong("id").takeIf { it > 0 } ?: invalidRelease()

private fun invalidRelease(): Nothing = throw UpdateFailure("The release is incomplete or invalid. Check again later.")
