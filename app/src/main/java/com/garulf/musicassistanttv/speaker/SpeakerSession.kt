package com.garulf.musicassistanttv.speaker

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.PowerManager
import com.garulf.musicassistanttv.MusicService
import com.garulf.musicassistanttv.OverwatchStatus
import com.garulf.musicassistanttv.Player
import com.garulf.musicassistanttv.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class SpeakerSession(private val context: Context, private val scope: CoroutineScope) {
    private val wakeLock = context.getSystemService(PowerManager::class.java)!!
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MusicAssistantTV:Playback")
        .apply { setReferenceCounted(false) }
    private val session = MediaSession(context, "Music Assistant TV").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = command(Transport.PLAY)
            override fun onPause() = command(Transport.PAUSE)
            override fun onStop() = command(Transport.PAUSE)
            override fun onSkipToNext() = command(Transport.NEXT)
            override fun onSkipToPrevious() = command(Transport.PREVIOUS)
        })
    }

    val token: MediaSession.Token get() = session.sessionToken
    private var api: MusicService? = null
    private var player: Player? = null
    private var refresh: Job? = null
    private var released = false

    fun command(action: Transport) {
        val service = api ?: return
        val target = player ?: return
        scope.launch { runCatching { service.control(target.id, action) } }
    }

    fun update(service: MusicService, status: SpeakerStatus) {
        val id = status.playerId ?: return reset()
        api = service
        val target = Player(id, status.name)
        player = target
        if (!status.playing) {
            stopRefresh()
            if (session.isActive) playbackState(false)
            return
        }
        if (refresh?.isActive == true) return
        OverwatchStatus.speaker(context, playing = true)
        session.isActive = true
        playbackState(true)
        refresh = scope.launch {
            while (isActive) {
                wakeLock.acquire(90_000)
                val queue = runCatching { service.playback(target) }.getOrNull()
                if (!isActive) return@launch
                OverwatchStatus.speaker(context, playing = true, item = queue?.current)
                queue?.current?.let { item ->
                    session.setMetadata(
                        MediaMetadata.Builder()
                            .putString(MediaMetadata.METADATA_KEY_TITLE, item.title)
                            .putString(MediaMetadata.METADATA_KEY_ARTIST, item.subtitle)
                            .putString(MediaMetadata.METADATA_KEY_ALBUM, item.album)
                            .putLong(MediaMetadata.METADATA_KEY_DURATION, item.duration * 1000L)
                            .build(),
                    )
                    playbackState(true, queue.elapsed * 1000L)
                }
                delay(5_000)
            }
        }
    }

    private fun playbackState(playing: Boolean, position: Long = PlaybackState.PLAYBACK_POSITION_UNKNOWN) {
        val state = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP,
                )
                .setState(state, position, if (playing) 1f else 0f)
                .build(),
        )
    }

    private fun stopRefresh() {
        OverwatchStatus.speaker(context, playing = false)
        refresh?.cancel()
        refresh = null
        if (wakeLock.isHeld) wakeLock.release()
    }

    fun reset() {
        if (released) return
        stopRefresh()
        session.isActive = false
        session.setMetadata(null)
        api = null
        player = null
    }

    fun close() {
        reset()
        released = true
        session.release()
    }
}
