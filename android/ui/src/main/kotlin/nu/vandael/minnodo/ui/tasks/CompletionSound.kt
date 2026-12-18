package nu.vandael.minnodo.ui.tasks

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The completion sound (the setting Play completion sound): two short rising tones, made here as
 * the web client's sound.ts makes them, so there is no sound file to ship or license. It plays as
 * a system sound, so it follows the phone's volume and silent mode.
 */
internal object CompletionSound {
    private const val SAMPLE_RATE = 44_100

    private val samples by lazy { samples(SAMPLE_RATE) }

    /** Plays the sound. It takes a moment to set up, so call it off the main thread. */
    fun play() {
        val data = samples
        val track =
            AudioTrack
                .Builder()
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                ).setAudioFormat(
                    AudioFormat
                        .Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                ).setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(data.size * 2)
                .build()
        if (track.write(data, 0, data.size) != data.size) {
            track.release()
            return
        }
        track.setNotificationMarkerPosition(data.size)
        track.setPlaybackPositionUpdateListener(
            object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(track: AudioTrack) = track.release()

                override fun onPeriodicNotification(track: AudioTrack) = Unit
            },
        )
        track.play()
    }

    /**
     * The sound as 16-bit samples: 880 Hz, and 1318.5 Hz from 90 ms on, each rising in 10 ms to a
     * fifth of full volume and fading away by 350 ms, as in sound.ts.
     */
    internal fun samples(sampleRate: Int): ShortArray {
        val tones = listOf(0.0 to 880.0, 0.09 to 1318.5)
        val length = (sampleRate * (tones.last().first + TONE_LENGTH)).roundToInt()
        return ShortArray(length) { index ->
            val time = index.toDouble() / sampleRate
            val value = tones.sumOf { (offset, frequency) -> tone(time - offset, frequency) }
            (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).roundToInt().toShort()
        }
    }

    /** One tone at [time] seconds after it starts. */
    private fun tone(
        time: Double,
        frequency: Double,
    ): Double {
        if (time < 0 || time >= TONE_LENGTH) return 0.0
        return volume(time) * sin(2 * PI * frequency * time)
    }

    /** The volume of a tone: the exponential ramps of the Web Audio API. */
    private fun volume(time: Double): Double = when {
        time < RISE -> ramp(SILENT, LOUDEST, time / RISE)
        time < FADE -> ramp(LOUDEST, SILENT, (time - RISE) / (FADE - RISE))
        else -> SILENT
    }

    private fun ramp(
        from: Double,
        to: Double,
        progress: Double,
    ): Double = from * (to / from).pow(progress)

    private const val SILENT = 0.0001
    private const val LOUDEST = 0.2
    private const val RISE = 0.01
    private const val FADE = 0.35
    private const val TONE_LENGTH = 0.4
}
