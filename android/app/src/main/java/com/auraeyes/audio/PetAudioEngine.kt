package com.auraeyes.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.auraeyes.model.PetSoundEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Zero-asset procedural PCM sound synthesizer using Android's AudioTrack.
 * Generates soft, futuristic pet vocalizations directly in memory.
 */
class PetAudioEngine {
    private val sampleRate = 24000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile
    var enabled: Boolean = true
    @Volatile
    private var unlocked: Boolean = false

    fun unlock() {
        unlocked = true
    }

    fun play(event: PetSoundEvent) {
        if (!enabled || !unlocked) return
        scope.launch {
            val pcm = synthesize(event) ?: return@launch
            playPcm(pcm)
        }
    }

    private fun synthesize(event: PetSoundEvent): ShortArray? = when (event) {
        PetSoundEvent.WAKE_CHIRP -> toneSweep(
            listOf(
                SweepSegment(380f, 690f, 0.11f, 0.30f),
                SweepSegment(690f, 1020f, 0.16f, 0.34f)
            )
        )
        PetSoundEvent.FOUND_YOU -> toneSweep(
            listOf(
                SweepSegment(520f, 780f, 0.065f, 0.20f),
                SweepSegment(0f, 0f, 0.03f, 0f),
                SweepSegment(780f, 980f, 0.085f, 0.22f)
            )
        )
        PetSoundEvent.BOOP_SQUEAK -> toneSweep(
            listOf(SweepSegment(560f, 1180f, 0.095f, 0.32f))
        )
        PetSoundEvent.HAPPY_GIGGLE -> toneSweep(
            listOf(
                SweepSegment(580f, 880f, 0.07f, 0.25f),
                SweepSegment(0f, 0f, 0.045f, 0f),
                SweepSegment(700f, 1040f, 0.08f, 0.28f),
                SweepSegment(0f, 0f, 0.045f, 0f),
                SweepSegment(820f, 1280f, 0.11f, 0.26f)
            )
        )
        PetSoundEvent.STARTLED_GASP -> toneSweep(
            listOf(
                SweepSegment(980f, 410f, 0.08f, 0.32f),
                SweepSegment(420f, 1320f, 0.09f, 0.28f)
            )
        )
        PetSoundEvent.CURIOUS_PING -> toneSweep(
            listOf(SweepSegment(490f, 760f, 0.11f, 0.22f))
        )
        PetSoundEvent.SLEEPY_YAWN -> toneSweep(
            listOf(
                SweepSegment(460f, 340f, 0.22f, 0.18f),
                SweepSegment(340f, 210f, 0.26f, 0.14f)
            )
        )
        PetSoundEvent.PURR_SOFT -> purrBurst(0.28f)
        PetSoundEvent.DIZZY_WOBBLE -> wobbleTone(0.38f)
        PetSoundEvent.PEEKABOO -> toneSweep(
            listOf(
                SweepSegment(420f, 560f, 0.08f, 0.22f),
                SweepSegment(560f, 920f, 0.12f, 0.26f)
            )
        )
        PetSoundEvent.BLINK_SOFT -> toneSweep(
            listOf(SweepSegment(620f, 520f, 0.055f, 0.10f))
        )
    }

    private data class SweepSegment(
        val startFreq: Float,
        val endFreq: Float,
        val durationSec: Float,
        val gain: Float
    )

    private fun toneSweep(segments: List<SweepSegment>): ShortArray {
        val totalSamples = segments.sumOf { (it.durationSec * sampleRate).toInt() }
        val out = ShortArray(totalSamples)
        var cursor = 0
        var phase = 0.0

        for (seg in segments) {
            val count = (seg.durationSec * sampleRate).toInt()
            for (i in 0 until count) {
                val t = i.toFloat() / count.coerceAtLeast(1)
                val freq = seg.startFreq + (seg.endFreq - seg.startFreq) * t
                val attack = (t / 0.12f).coerceAtMost(1f)
                val release = ((1f - t) / 0.28f).coerceAtMost(1f)
                val env = attack * release
                phase += (2.0 * PI * freq) / sampleRate
                val sample = sin(phase) * seg.gain * env
                out[cursor++] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return out
    }

    private fun purrBurst(durationSec: Float): ShortArray {
        val count = (durationSec * sampleRate).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / sampleRate
            val env = sin((i.toFloat() / count) * PI.toFloat())
            val flutter = 0.65f + 0.35f * sin(2.0 * PI * 24.0 * t).toFloat()
            phase += (2.0 * PI * 145.0) / sampleRate
            val sample = sin(phase) * 0.20 * env * flutter
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun wobbleTone(durationSec: Float): ShortArray {
        val count = (durationSec * sampleRate).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / sampleRate
            val norm = i.toFloat() / count
            val freq = 420.0 + sin(2.0 * PI * 9.5 * t) * 140.0
            val env = exp(-norm * 2.1f) * (norm / 0.08f).coerceAtMost(1f)
            phase += (2.0 * PI * freq) / sampleRate
            val sample = sin(phase) * 0.24 * env
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun playPcm(pcm: ShortArray) {
        val byteCount = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(byteCount.coerceAtLeast(AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((pcm.size.toLong() * 1000L) / sampleRate + 60L)
        } catch (_: Throwable) {
            // Safe swallow if audio device is unavailable (e.g., headless emulator)
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
