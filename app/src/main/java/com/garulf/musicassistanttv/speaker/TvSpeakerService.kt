package com.garulf.musicassistanttv.speaker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.garulf.musicassistanttv.Connection
import com.garulf.musicassistanttv.ConnectionStore
import com.garulf.musicassistanttv.MainActivity
import com.garulf.musicassistanttv.MusicAssistant
import com.garulf.musicassistanttv.R
import com.garulf.musicassistanttv.Transport
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.music_assistant.sendspin.SendspinPlayer
import io.music_assistant.sendspin.android.AndroidDecoderFactory
import io.music_assistant.sendspin.android.AudioTrackSink
import io.music_assistant.sendspin.android.ElapsedRealtimeClock
import io.music_assistant.sendspin.android.SharedPreferencesSendspinKeyStore
import io.music_assistant.sendspin.android.connectivityOnline
import io.music_assistant.sendspin.android.sendspinAudioDispatcher
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.DeviceInfo
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinDeps
import io.music_assistant.sendspin.api.StopCause
import io.music_assistant.sendspin.api.VolumeLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TvSpeakerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notifications by lazy { getSystemService(NotificationManager::class.java)!! }
    private lateinit var media: SpeakerSession
    private var loading: Job? = null
    private var running: Job? = null
    private var active: Connection? = null
    private var settings: SpeakerStatus? = null

    override fun onCreate() {
        super.onCreate()
        media = SpeakerSession(this, scope)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "TV speaker", NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == DISABLE) {
            TvSpeaker.setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        val options = TvSpeaker.preferences(this)
        startForeground(NOTIFICATION, notification(TvSpeaker.state.value.takeIf { it.enabled } ?: options))
        loading?.cancel()
        loading = scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { ConnectionStore(this@TvSpeakerService).load() } }
            val connection = saved.getOrNull()
            if (connection == null || !options.enabled) {
                if (saved.isFailure) TvSpeaker.publish(options.copy(message = "Reconnect to Music Assistant"))
                stopSelf(startId)
                return@launch
            }
            if (running?.isActive == true && settings == options &&
                active?.url == connection.url && active?.token == connection.token
            ) return@launch
            running?.cancelAndJoin()
            active = connection
            settings = options
            running = scope.launch {
                try {
                    serve(connection, options)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    TvSpeaker.publish(options.copy(message = "Could not start the speaker. Try again."))
                    stopSelf()
                } finally {
                    media.reset()
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun serve(connection: Connection, options: SpeakerStatus) {
        update(options)
        val wire = withContext(Dispatchers.IO) { readWire(connection) }
        if (wire == null) {
            update(options.copy(message = "Update Music Assistant to use encrypted Sendspin"))
            stopSelf()
            return
        }
        val http = HttpClient(OkHttp) {
            followRedirects = false
            engine {
                config {
                    followRedirects(false)
                    followSslRedirects(false)
                }
            }
        }
        val audio = sendspinAudioDispatcher()
        try {
            coroutineScope {
                val service = this@TvSpeakerService
                val api = MusicAssistant(connection.url, connection.token)
                val prefs = speakerPreferences()
                val volume = SpeakerVolume(VolumeLevel(prefs.getInt("volume", 75), prefs.getBoolean("mute", false)))
                launch {
                    volume.levels().collect { level ->
                        prefs.edit().putInt("volume", level.volume).putBoolean("mute", level.muted).apply()
                    }
                }
                val config = LocalPlayerConfig(
                    endpoint = connection.speakerEndpoint(options.endpoint, wire),
                    deviceName = options.name,
                    codecPreference = listOf(AudioCodec.FLAC, AudioCodec.PCM),
                    bufferSeconds = 5,
                    userDelayMs = 0,
                    volume = volume,
                )
                val deps = SendspinDeps(
                    sink = volume.applyTo(AudioTrackSink(service, ElapsedRealtimeClock)),
                    decoders = AndroidDecoderFactory(),
                    keyStore = SharedPreferencesSendspinKeyStore(service),
                    httpClient = http,
                    online = connectivityOnline(service, this),
                    approvePairing = api::pairSpeaker,
                    audioDispatcher = audio,
                    deviceInfo = DeviceInfo(
                        productName = "Music Assistant TV",
                        manufacturer = "Music Assistant",
                        softwareVersion = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
                    ),
                    clock = ElapsedRealtimeClock,
                )
                val receiver = CoroutineScope(coroutineContext + Dispatchers.Default)
                val player = SendspinPlayer(MutableStateFlow(config), deps, receiver)
                var status = options
                var visibilityChecked = false
                var visibilityHelp = false
                fun display(next: PlayerState) {
                    val changed = status.transition(next).let {
                        if (visibilityHelp && it.connected && !it.playing) {
                            it.copy(message = "Ready. Unhide this TV in Music Assistant settings → Players.")
                        } else it
                    }
                    if (status == changed) return
                    status = changed
                    update(status)
                    media.update(api, status)
                }
                launch {
                    player.events.collect { event ->
                        when (event) {
                            PlayerEvent.ServerRefreshNeeded -> if (!visibilityChecked) {
                                visibilityChecked = true
                                launch {
                                    val localId = player.state.filterIsInstance<PlayerState.Connected>().first().playerId
                                    visibilityHelp = !showSpeaker(
                                        server = connection.url,
                                        endpoint = options.endpoint,
                                        localId = localId,
                                        alreadySaved = { prefs.getBoolean(it, false) },
                                        remember = { prefs.edit().putBoolean(it, true).apply() },
                                        expose = api::exposeSpeaker,
                                    )
                                    display(player.state.value)
                                }
                            }
                            is PlayerEvent.PlaybackStopped -> if (event.cause == StopCause.FocusLost) {
                                media.command(Transport.PAUSE)
                            }
                            is PlayerEvent.StreamStartedWhileHeld -> media.command(Transport.PAUSE)
                            else -> Unit
                        }
                    }
                }
                player.state.collect { next ->
                    display(next)
                    if (next is PlayerState.Failed) stopSelf()
                }
            }
        } finally {
            audio.close()
            http.close()
        }
    }

    private fun update(status: SpeakerStatus) {
        TvSpeaker.publish(status)
        startForeground(NOTIFICATION, notification(status))
    }

    private fun notification(status: SpeakerStatus): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val disable = Intent(this, TvSpeakerService::class.java).setAction(DISABLE)
        return Notification.Builder(this, CHANNEL)
            .setContentTitle(status.name)
            .setContentText(status.message)
            .setSmallIcon(R.drawable.icon)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, flags))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setStyle(Notification.MediaStyle().setMediaSession(media.token))
            .addAction(Notification.Action.Builder(null, "Turn speaker off", PendingIntent.getService(this, 1, disable, flags)).build())
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        media.close()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "tv_speaker"
        const val NOTIFICATION = 204
        const val DISABLE = "com.garulf.musicassistanttv.DISABLE_SPEAKER"
    }
}
