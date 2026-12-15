package com.garulf.musicassistanttv.speaker

import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.VolumeControl
import io.music_assistant.sendspin.api.VolumeLevel
import kotlin.math.pow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

// TV volume may be fixed or controlled by an external receiver. Scale only this speaker's PCM.
internal class SpeakerVolume(initial: VolumeLevel) : VolumeControl {
    private val level = MutableStateFlow(initial)

    override fun levels() = level

    override fun setVolume(volume: Int) = level.update { it.copy(volume = volume.coerceIn(0, 100)) }

    override fun setMuted(muted: Boolean) = level.update { it.copy(muted = muted) }

    fun applyTo(output: AudioSink): AudioSink = object : AudioSink {
        override fun open(format: SinkFormat): SinkHandle {
            require(format.isPcm && format.bitDepth == 16)
            val handle = output.open(format)
            return object : SinkHandle by handle {
                private var buffer = ByteArray(0)

                override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
                    val current = level.value
                    if (current.volume == 100 && !current.muted) return handle.write(pcm, offset, length)
                    if (buffer.size < length) buffer = ByteArray(length)
                    scalePcm16(pcm, offset, length, current, buffer)
                    return handle.write(buffer, 0, length)
                }
            }
        }
    }
}

internal fun scalePcm16(pcm: ByteArray, offset: Int, length: Int, level: VolumeLevel, output: ByteArray) {
    if (level.muted || level.volume == 0) {
        output.fill(0, 0, length)
        return
    }
    val gain = (level.volume / 100.0).pow(1.5)
    for (i in 0 until length step 2) {
        val sample = (pcm[offset + i].toInt() and 255) or (pcm[offset + i + 1].toInt() shl 8)
        val scaled = (sample * gain).toInt()
        output[i] = scaled.toByte()
        output[i + 1] = (scaled shr 8).toByte()
    }
}
