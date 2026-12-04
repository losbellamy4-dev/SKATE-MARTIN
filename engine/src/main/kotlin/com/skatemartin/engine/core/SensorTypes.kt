package com.skatemartin.engine.core

import kotlin.math.sqrt

/** Rider stance. Regular = left foot forward (nose on the left of the screen). */
enum class Stance(val labelEs: String) {
    REGULAR("Regular"),
    GOOFY("Goofy");

    /** +1 regular, -1 goofy (see docs/ENGINE_SPEC.md §2). */
    val sign: Float get() = if (this == REGULAR) 1f else -1f
}

/** Display rotation relative to the device natural orientation (Display.getRotation()). */
enum class ScreenRotation(val degrees: Int) {
    ROT_0(0), ROT_90(90), ROT_180(180), ROT_270(270);

    companion object {
        fun fromDegrees(deg: Int): ScreenRotation = when (((deg % 360) + 360) % 360) {
            90 -> ROT_90
            180 -> ROT_180
            270 -> ROT_270
            else -> ROT_0
        }
    }
}

/**
 * One synchronized sensor frame in the DEVICE frame
 * (Android/W3C convention: X right, Y up, Z out of the screen, natural orientation).
 *
 * @param gyro angular velocity in rad/s.
 * @param accel accelerometer reading in m/s² INCLUDING gravity (reads +g upward at rest).
 * @param rotation optional orientation device→world from a rotation-vector sensor.
 */
data class SensorFrame(
    val timestampNs: Long,
    val gyro: Vec3,
    val accel: Vec3,
    val rotation: Quat? = null,
)

/**
 * Angular velocity expressed in skateboard terms (rad/s):
 * [flip] > 0 = kickflip direction, [shove] > 0 = backside, [pitch] > 0 = nose up.
 */
data class RiderRates(val flip: Float = 0f, val shove: Float = 0f, val pitch: Float = 0f) {
    fun magnitude() = sqrt(flip * flip + shove * shove + pitch * pitch)
    operator fun get(i: Int): Float = when (i) { 0 -> flip; 1 -> shove; else -> pitch }
    operator fun times(s: Float) = RiderRates(flip * s, shove * s, pitch * s)
    operator fun plus(o: RiderRates) = RiderRates(flip + o.flip, shove + o.shove, pitch + o.pitch)

    companion object {
        val ZERO = RiderRates()
        const val FLIP = 0
        const val SHOVE = 1
        const val PITCH = 2
    }
}

/** Estimates the real sensor sampling rate from timestamps (adapts to each device). */
class SampleRateEstimator {
    private var lastNs = -1L
    private var avgDtMs = 0f
    var samples = 0L
        private set

    fun add(timestampNs: Long) {
        if (lastNs >= 0 && timestampNs > lastNs) {
            val dt = (timestampNs - lastNs) / 1e6f
            if (dt < 250f) avgDtMs = if (avgDtMs == 0f) dt else avgDtMs * 0.95f + dt * 0.05f
        }
        lastNs = timestampNs
        samples++
    }

    val rateHz: Float get() = if (avgDtMs <= 0f) 0f else 1000f / avgDtMs

    fun reset() { lastNs = -1L; avgDtMs = 0f; samples = 0 }
}
