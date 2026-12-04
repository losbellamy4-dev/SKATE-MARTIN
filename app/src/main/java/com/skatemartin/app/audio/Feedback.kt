package com.skatemartin.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class Sfx { POP, FLIP, LAND, PERFECT, COMBO, BAIL, LETTER, CLICK, SUCCESS }

/**
 * Original sound effects synthesized at runtime (no audio files): each effect is rendered once into
 * a static AudioTrack buffer and replayed with low latency.
 */
class SoundFx {
    private val rate = 44_100
    private val tracks = HashMap<Sfx, AudioTrack>()
    var enabled = true

    init {
        try {
            Sfx.entries.forEach { tracks[it] = build(render(it)) }
        } catch (_: Throwable) {
            // Audio not available (e.g. emulator without audio): run silently.
        }
    }

    fun play(s: Sfx) {
        if (!enabled) return
        val t = tracks[s] ?: return
        try {
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.play()
        } catch (_: Throwable) {
        }
    }

    fun release() = tracks.values.forEach { runCatching { it.release() } }

    private fun build(pcm: ShortArray): AudioTrack {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        return track
    }

    private fun render(s: Sfx): ShortArray {
        val rnd = Random(s.ordinal + 7)
        fun buf(ms: Int) = FloatArray(rate * ms / 1000)
        val out: FloatArray = when (s) {
            Sfx.POP -> buf(120).also { b ->
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    val f = 150f * exp(-t * 18f) + 55f
                    b[i] = (sin(2 * PI * f * t).toFloat() * exp(-t * 28f) + (rnd.nextFloat() - 0.5f) * exp(-t * 120f) * 0.8f)
                }
            }
            Sfx.FLIP -> buf(260).also { b ->
                var lp = 0f
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    val env = sin(PI * t / 0.26f).toFloat()
                    val n = rnd.nextFloat() - 0.5f
                    val a = 0.05f + 0.25f * t / 0.26f
                    lp += (n - lp) * a
                    b[i] = lp * env * 2.2f
                }
            }
            Sfx.LAND -> buf(180).also { b ->
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    b[i] = sin(2 * PI * 78f * t).toFloat() * exp(-t * 22f) * 0.9f + (rnd.nextFloat() - 0.5f) * exp(-t * 60f) * 0.6f
                }
            }
            Sfx.PERFECT -> buf(420).also { b ->
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    val e = exp(-t * 7f)
                    b[i] = (sin(2 * PI * 880f * t) * 0.5 + sin(2 * PI * 1320f * t) * 0.35 + sin(2 * PI * 1760f * t) * 0.15).toFloat() * e
                }
            }
            Sfx.COMBO -> buf(330).also { b ->
                val notes = floatArrayOf(523f, 659f, 784f)
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    val k = (t / 0.11f).toInt().coerceAtMost(2)
                    val lt = t - k * 0.11f
                    b[i] = sin(2 * PI * notes[k] * t).toFloat() * exp(-lt * 18f) * 0.7f
                }
            }
            Sfx.BAIL -> buf(420).also { b ->
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    val f = 220f - 140f * t / 0.42f
                    b[i] = (sin(2 * PI * f * t) * 0.5 + sin(2 * PI * f * 1.07 * t) * 0.4).toFloat() * exp(-t * 5f) +
                        (rnd.nextFloat() - 0.5f) * exp(-t * 30f) * 0.5f
                }
            }
            Sfx.LETTER -> buf(380).also { b ->
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    val sq = if (sin(2 * PI * 110f * t) > 0) 1f else -1f
                    b[i] = sq * 0.35f * exp(-t * 6f)
                }
            }
            Sfx.CLICK -> buf(25).also { b ->
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    b[i] = sin(2 * PI * 1800f * t).toFloat() * exp(-t * 300f) * 0.5f
                }
            }
            Sfx.SUCCESS -> buf(600).also { b ->
                val notes = floatArrayOf(523f, 659f, 784f, 1046f)
                for (i in b.indices) {
                    val t = i / rate.toFloat()
                    val k = (t / 0.12f).toInt().coerceAtMost(3)
                    val lt = t - k * 0.12f
                    b[i] = sin(2 * PI * notes[k] * t).toFloat() * exp(-lt * (if (k == 3) 4f else 16f)) * 0.6f
                }
            }
        }
        // Normalize with a little headroom, apply 2 ms fade-in/out.
        val peak = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-3f)
        val fade = rate / 500
        return ShortArray(out.size) { i ->
            val f = minOf(1f, i / fade.toFloat(), (out.size - 1 - i) / fade.toFloat())
            (out[i] / peak * 0.8f * f * Short.MAX_VALUE).toInt().toShort()
        }
    }
}

enum class Haptic { POP, LAND, PERFECT, BAIL, COMBO, TICK, WARNING }

/** Haptic feedback with graceful fallback on devices without amplitude control. */
class Haptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    var enabled = true

    fun play(h: Haptic) {
        val v = vibrator ?: return
        if (!enabled || !v.hasVibrator()) return
        try {
            val effect = if (Build.VERSION.SDK_INT >= 29) {
                when (h) {
                    Haptic.TICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    Haptic.POP -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    Haptic.LAND -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                    Haptic.PERFECT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                    Haptic.COMBO -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
                    Haptic.BAIL -> VibrationEffect.createWaveform(longArrayOf(0, 40, 60, 40, 60, 80), -1)
                    Haptic.WARNING -> VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 200), -1)
                }
            } else {
                when (h) {
                    Haptic.TICK, Haptic.POP -> VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE)
                    Haptic.LAND -> VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE)
                    Haptic.PERFECT -> VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE)
                    Haptic.COMBO -> VibrationEffect.createWaveform(longArrayOf(0, 20, 60, 20), -1)
                    Haptic.BAIL -> VibrationEffect.createWaveform(longArrayOf(0, 40, 60, 40, 60, 80), -1)
                    Haptic.WARNING -> VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 200), -1)
                }
            }
            v.vibrate(effect)
        } catch (_: Throwable) {
        }
    }
}
