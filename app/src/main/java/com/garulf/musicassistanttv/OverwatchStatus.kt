package com.garulf.musicassistanttv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val OVERWATCH = "com.garulf.overwatch"

private data class TrackLabel(val title: String, val artist: String)
private data class Screen(val name: String, val track: TrackLabel?)
private data class Status(val screen: String, val localPlaying: Boolean, val track: TrackLabel?)

private fun MusicItem.label() = TrackLabel(title.take(256), subtitle.take(256))

internal object OverwatchStatus {
    private val scope = MainScope()
    private var foreground: Screen? = null
    private var localPlaying = false
    private var localTrack: TrackLabel? = null
    private var last = Status("background", false, null)
    private var heartbeat: Job? = null
    var barHeightPx by mutableIntStateOf(-1)
        private set

    private val measurement = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (resultCode >= 0) barHeightPx = resultCode
        }
    }

    @MainThread
    suspend fun observe(context: Context, model: MusicModel) {
        val installed = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationInfo(OVERWATCH, 0).enabled
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
        barHeightPx = if (installed) -1 else 0
        try {
            snapshotFlow {
                val state = model.playback
                val player = model.fullPlayer && state.current != null && model.panel == null
                val share = !model.preview && state.playing && model.playbackError == null
                Screen(if (player) "player" else "browse", if (share) state.current?.label() else null)
            }.collect {
                foreground = it
                update(context)
            }
        } finally {
            foreground = null
            update(context)
        }
    }

    @MainThread
    fun speaker(context: Context, playing: Boolean, item: MusicItem? = null) {
        localPlaying = playing
        localTrack = if (playing) item?.label() else null
        update(context)
    }

    private fun update(context: Context) {
        val status = Status(foreground?.name ?: "background", localPlaying, foreground?.track ?: localTrack)
        if (status == last) return
        last = status
        heartbeat?.cancel()
        val app = context.applicationContext
        heartbeat = scope.launch {
            do {
                val intent = Intent("com.garulf.musicassistanttv.action.STATUS")
                    .setPackage(OVERWATCH)
                    .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)
                    .putExtra("screen", status.screen)
                    .putExtra("local_playing", status.localPlaying)
                    .putExtra("sent_at", SystemClock.elapsedRealtime())
                status.track?.let {
                    intent.putExtra("title", it.title).putExtra("artist", it.artist)
                }
                if (status.screen == "background") app.sendBroadcast(intent)
                else app.sendOrderedBroadcast(intent, null, measurement, null, -1, null, null)
                if (status.screen == "background" && !status.localPlaying) break
                delay(5_000)
            } while (true)
        }
    }
}
