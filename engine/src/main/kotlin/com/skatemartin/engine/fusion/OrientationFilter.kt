package com.skatemartin.engine.fusion

import com.skatemartin.engine.core.MathUtil
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.Vec3
import kotlin.math.abs

/**
 * Complementary (Mahony-style, proportional only) orientation filter.
 * Integrates the gyroscope and slowly corrects tilt drift with the accelerometer gravity
 * direction, only when the measured acceleration is close to 1 g (not during flicks).
 * Orientation [q] maps DEVICE → WORLD (world Z = up). Yaw is unobservable (no magnetometer).
 *
 * Used when the device has no (game) rotation-vector sensor; otherwise that sensor is preferred.
 */
class OrientationFilter(var kp: Float = 1.0f, var gravityTolerance: Float = 0.15f) {
    var q: Quat = Quat.IDENTITY
        private set
    var initialized = false
        private set
    private var lastNs = -1L

    fun reset(initial: Quat? = null) {
        if (initial != null) {
            q = initial.normalized(); initialized = true
        } else {
            q = Quat.IDENTITY; initialized = false
        }
        lastNs = -1L
    }

    fun update(gyro: Vec3, accel: Vec3, timestampNs: Long): Quat {
        if (!initialized) {
            val an = accel.length()
            q = if (an > 1e-3f) Quat.fromTo(accel / an, Vec3.Z) else Quat.IDENTITY
            initialized = true
            lastNs = timestampNs
            return q
        }
        val dt = if (lastNs < 0) 0f else ((timestampNs - lastNs) / 1e9f).coerceIn(0f, 0.1f)
        lastNs = timestampNs
        var w = gyro
        val an = accel.length()
        if (abs(an - MathUtil.G) < gravityTolerance * MathUtil.G) {
            val up = accel / an                       // measured "up" in device frame
            val upEst = q.conjugate().rotate(Vec3.Z)  // estimated "up" in device frame
            w = w + (up cross upEst) * kp
        }
        q = (q * Quat.fromGyro(w, dt)).normalized()
        return q
    }

    /** What the accelerometer would read at rest given the current orientation (device frame). */
    fun gravityDevice(orientation: Quat = q): Vec3 = orientation.conjugate().rotate(Vec3.Z) * MathUtil.G
}

/** First-order low-pass on floats with a time constant in ms (frame-rate independent). */
class ExpSmoother(var tauMs: Float, initial: Float = 0f) {
    var value = initial
        private set
    private var primed = false

    fun update(x: Float, dtMs: Float): Float {
        if (!primed) {
            value = x; primed = true
        } else {
            value += (x - value) * MathUtil.expAlpha(dtMs, tauMs)
        }
        return value
    }

    fun reset(v: Float = 0f) { value = v; primed = false }
}
