package com.skatemartin.engine.sim

import com.skatemartin.engine.core.AxisMapper
import com.skatemartin.engine.core.MathUtil
import com.skatemartin.engine.core.RiderRates
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.detection.TrickId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Generates synthetic DEVICE-frame sensor sequences (gyro + accel) for testing and for the in-app
 * simulation mode. A trick gesture = forward wrist stroke (half-sine) + short pause + slower return
 * stroke, with cross-axis leakage and Gaussian noise. These are SIMULATIONS, not real recordings.
 */
class MotionSimulator(seed: Long = 42L) {
    private val rnd = Random(seed)

    /** Target rider-axis excursions (deg) for each trick gesture: flip, shove, pitch. */
    fun gestureFor(trick: TrickId): FloatArray = when (trick) {
        TrickId.OLLIE -> floatArrayOf(0f, 0f, 40f)
        TrickId.NOLLIE -> floatArrayOf(0f, 0f, -40f)
        TrickId.SHUVIT -> floatArrayOf(0f, 75f, 8f)
        TrickId.FS_SHUVIT -> floatArrayOf(0f, -75f, 8f)
        TrickId.SHUVIT_360 -> floatArrayOf(0f, 150f, 8f)
        TrickId.FS_SHUVIT_360 -> floatArrayOf(0f, -150f, 8f)
        TrickId.KICKFLIP -> floatArrayOf(95f, 0f, 10f)
        TrickId.HEELFLIP -> floatArrayOf(-95f, 0f, 10f)
        TrickId.DOUBLE_KICKFLIP -> floatArrayOf(200f, 0f, 10f)
        TrickId.DOUBLE_HEELFLIP -> floatArrayOf(-200f, 0f, 10f)
        TrickId.VARIAL_KICKFLIP -> floatArrayOf(90f, 75f, 10f)
        TrickId.TRE_FLIP -> floatArrayOf(90f, 150f, 10f)
        TrickId.HARDFLIP -> floatArrayOf(90f, -75f, 10f)
        TrickId.VARIAL_HEELFLIP -> floatArrayOf(-90f, -75f, 10f)
        TrickId.LASER_FLIP -> floatArrayOf(-90f, -150f, 10f)
        TrickId.INWARD_HEELFLIP -> floatArrayOf(-90f, 75f, 10f)
        TrickId.IMPOSSIBLE -> floatArrayOf(0f, 0f, 160f)
    }

    /**
     * @param intensity scales the excursions (0.7 = timid gesture, 1.3 = strong).
     * @param leakage fraction of the main excursion leaking into the other axes.
     * @param noise gyro noise std (rad/s).
     */
    fun generate(
        trick: TrickId,
        mapper: AxisMapper,
        startNs: Long = 0L,
        sampleRateHz: Float = 100f,
        intensity: Float = 1f,
        leakage: Float = 0.10f,
        noise: Float = 0.10f,
        leadInMs: Float = 200f,
        tailMs: Float = 500f,
    ): List<SensorFrame> {
        val g = gestureFor(trick).map { it * intensity }.toFloatArray()
        val main = g.maxOf { abs(it) }
        val big = main > 140f
        val strokeMs = if (big) 260f else 200f
        val returnMs = if (big) 380f else 320f
        val pauseMs = 40f
        // Cross-axis leakage on the near-zero axes.
        for (i in 0..2) if (abs(g[i]) < 1f) g[i] = (if (rnd.nextBoolean()) 1f else -1f) * leakage * main * rnd.nextFloat()
        val rates = { tMs: Float ->
            val out = FloatArray(3)
            for (i in 0..2) {
                val exRad = g[i] * MathUtil.DEG2RAD
                out[i] = when {
                    tMs < 0f -> 0f
                    tMs < strokeMs -> exRad * PI.toFloat() / (2f * strokeMs / 1000f) * sin(PI.toFloat() * tMs / strokeMs)
                    tMs < strokeMs + pauseMs -> 0f
                    tMs < strokeMs + pauseMs + returnMs -> {
                        val u = (tMs - strokeMs - pauseMs) / returnMs
                        -0.92f * exRad * PI.toFloat() / (2f * returnMs / 1000f) * sin(PI.toFloat() * u)
                    }
                    else -> 0f
                }
            }
            out
        }
        val total = leadInMs + strokeMs + pauseMs + returnMs + tailMs
        return synth(mapper, startNs, sampleRateHz, total, noise) { tMs ->
            val r = rates(tMs - leadInMs)
            val pop = if (tMs - leadInMs in 0f..strokeMs) 2.5f * sin(PI.toFloat() * (tMs - leadInMs) / strokeMs) else 0f
            RiderRates(r[0], r[1], r[2]) to pop
        }
    }

    /** Phone held still with physiological tremor only. */
    fun idle(mapper: AxisMapper, durationMs: Float, startNs: Long = 0L, sampleRateHz: Float = 100f): List<SensorFrame> =
        synth(mapper, startNs, sampleRateHz, durationMs, 0.03f) { RiderRates.ZERO to 0f }

    /** Slow, involuntary hand movements (below trick thresholds). */
    fun handJitter(mapper: AxisMapper, durationMs: Float, startNs: Long = 0L, sampleRateHz: Float = 100f): List<SensorFrame> {
        val f = floatArrayOf(0.7f + rnd.nextFloat(), 0.5f + rnd.nextFloat(), 0.9f + rnd.nextFloat())
        val ph = FloatArray(3) { rnd.nextFloat() * 6.28f }
        return synth(mapper, startNs, sampleRateHz, durationMs, 0.08f) { tMs ->
            val t = tMs / 1000f
            RiderRates(
                1.2f * sin(2f * PI.toFloat() * f[0] * t + ph[0]),
                1.0f * sin(2f * PI.toFloat() * f[1] * t + ph[1]),
                1.1f * sin(2f * PI.toFloat() * f[2] * t + ph[2]),
            ) to 0f
        }
    }

    /** Fast oscillation (shaking the phone): must never produce a trick. */
    fun shake(mapper: AxisMapper, durationMs: Float, startNs: Long = 0L, sampleRateHz: Float = 100f, hz: Float = 6f, amp: Float = 9f): List<SensorFrame> =
        synth(mapper, startNs, sampleRateHz, durationMs, 0.1f) { tMs ->
            val s = amp * sin(2f * PI.toFloat() * hz * tMs / 1000f)
            RiderRates(s, 0.3f * s, 0.2f * s) to 1.5f * s / amp
        }

    private fun synth(
        mapper: AxisMapper,
        startNs: Long,
        sampleRateHz: Float,
        durationMs: Float,
        noise: Float,
        fn: (Float) -> Pair<RiderRates, Float>,
    ): List<SensorFrame> {
        val out = ArrayList<SensorFrame>((durationMs / 1000f * sampleRateHz).toInt() + 2)
        val baseDtMs = 1000f / sampleRateHz
        var tMs = 0f
        // Gravity for a phone held flat, screen up (device +Z up).
        val gravityDevice = Vec3(0f, 0f, MathUtil.G)
        while (tMs <= durationMs) {
            val (r, upAccel) = fn(tMs)
            val noisy = RiderRates(
                r.flip + gauss() * noise, r.shove + gauss() * noise, r.pitch + gauss() * noise,
            )
            val gyro = mapper.riderToDevice(noisy)
            val accel = gravityDevice + Vec3(gauss() * 0.05f, gauss() * 0.05f, upAccel + gauss() * 0.05f)
            out += SensorFrame(startNs + (tMs * 1e6f).toLong(), gyro, accel)
            tMs += baseDtMs * (1f + (rnd.nextFloat() - 0.5f) * 0.06f)
        }
        return out
    }

    private fun gauss(): Float {
        // Box–Muller.
        val u1 = max(1e-7, rnd.nextDouble())
        val u2 = rnd.nextDouble()
        return (kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) * kotlin.math.cos(2.0 * PI * u2)).toFloat()
    }
}
