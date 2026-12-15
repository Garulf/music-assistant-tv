package com.garulf.musicassistanttv.speaker

import android.content.Context
import android.content.Intent
import android.provider.Settings
import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.PlayerState
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SpeakerStatus(
    val name: String = "Android TV",
    val enabled: Boolean = false,
    val endpoint: String = "",
    val message: String = "Connect a server to use this TV",
    val playerId: String? = null,
    val connected: Boolean = false,
    val playing: Boolean = false,
)

object TvSpeaker {
    private val status = MutableStateFlow(SpeakerStatus())
    val state = status.asStateFlow()

    fun start(context: Context) {
        val options = preferences(context)
        if (!options.enabled) {
            stop(context)
            return
        }
        if (!context.getSharedPreferences("connection", Context.MODE_PRIVATE).contains("url")) {
            stop(context)
            return
        }
        if (!status.value.enabled || status.value.name != options.name || status.value.endpoint != options.endpoint) {
            status.value = options
        }
        try {
            context.startForegroundService(Intent(context, TvSpeakerService::class.java))
        } catch (_: IllegalStateException) {
            status.value = options.copy(message = "Open Music Assistant to start the speaker")
        }
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, TvSpeakerService::class.java))
        val options = preferences(context)
        status.value = options.copy(
            enabled = false,
            message = if (options.enabled) "Connect a server to use this TV" else "Speaker off",
        )
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.speakerPreferences().edit().putBoolean("enabled", enabled).apply()
        start(context)
    }

    fun rename(context: Context, name: String) {
        context.speakerPreferences().edit().putString("name", speakerName(name).takeIf { it.isNotBlank() }).apply()
        start(context)
    }

    fun setEndpoint(context: Context, address: String): Boolean {
        val endpoint = customEndpoint(address) ?: return false
        context.speakerPreferences().edit().putString("endpoint", endpoint).apply()
        start(context)
        return true
    }

    internal fun publish(value: SpeakerStatus) {
        if (status.value.enabled) status.value = value
    }

    internal fun preferences(context: Context): SpeakerStatus {
        val prefs = context.speakerPreferences()
        val name = prefs.getString("name", null) ?: run {
            val systemName = Settings.Global.getString(context.contentResolver, "device_name")
            val base = systemName?.takeIf { it.isNotBlank() } ?: "Android TV"
            val unique = speakerName(base, maxBytes = 59) + " " + UUID.randomUUID().toString().take(4).uppercase()
            unique.also { prefs.edit().putString("name", it).apply() }
        }
        return SpeakerStatus(
            name = name,
            enabled = prefs.getBoolean("enabled", true),
            endpoint = prefs.getString("endpoint", null).orEmpty(),
            message = "Connecting speaker…",
        )
    }
}

internal fun Context.speakerPreferences() = getSharedPreferences("tv_speaker", Context.MODE_PRIVATE)

internal fun speakerName(name: String, maxBytes: Int = 64): String {
    val text = name.filterNot { it.isISOControl() }.trim()
    var end = 0
    while (end < text.length) {
        val next = text.offsetByCodePoints(end, 1)
        if (text.substring(0, next).toByteArray().size > maxBytes) break
        end = next
    }
    return text.substring(0, end).trim()
}

internal fun SpeakerStatus.transition(next: PlayerState): SpeakerStatus {
    val ready = next as? PlayerState.Connected
    val audio = ready?.audio ?: (next as? PlayerState.Reconnecting)?.audio
    val playing = audio?.phase == AudioPhase.Playing
    val description = when (next) {
        PlayerState.Disabled -> "Starting speaker…"
        is PlayerState.Connecting -> "Connecting to Sendspin…"
        is PlayerState.Connected -> when (next.audio.phase) {
            AudioPhase.Idle -> "Ready to play"
            AudioPhase.Buffering -> "Buffering…"
            AudioPhase.Playing -> "Playing on this TV"
        }
        is PlayerState.Reconnecting -> "Reconnecting to Sendspin…"
        is PlayerState.Failed -> when (next.cause) {
            FailureCause.Unauthorized -> "Check the Music Assistant access token"
            FailureCause.Unpaired -> "Pairing failed. Check the Sendspin provider."
            FailureCause.ServerRejected -> "The server declined this speaker"
            FailureCause.IncompatibleProtocol -> "Update Music Assistant to use encrypted Sendspin"
            FailureCause.SetupFailed -> "Could not start audio on this TV"
        }
    }
    return copy(
        playerId = ready?.playerId ?: playerId?.takeIf { playing },
        connected = ready != null,
        playing = playing,
        message = description,
    )
}
