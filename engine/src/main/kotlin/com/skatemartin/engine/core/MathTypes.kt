package com.skatemartin.engine.core

import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Immutable 3D vector (float precision is enough for sensor data and rendering). */
data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float) = Vec3(x / s, y / s, z / s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    operator fun get(i: Int): Float = when (i) { 0 -> x; 1 -> y; else -> z }
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val l = length()
        return if (l < 1e-9f) ZERO else this / l
    }

    companion object {
        val ZERO = Vec3()
        val X = Vec3(1f, 0f, 0f)
        val Y = Vec3(0f, 1f, 0f)
        val Z = Vec3(0f, 0f, 1f)
    }
}

/** Unit quaternion (w, x, y, z). `q.rotate(v)` = q · v · q*. Hamilton convention. */
data class Quat(val w: Float = 1f, val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun times(q: Quat) = Quat(
        w * q.w - x * q.x - y * q.y - z * q.z,
        w * q.x + x * q.w + y * q.z - z * q.y,
        w * q.y - x * q.z + y * q.w + z * q.x,
        w * q.z + x * q.y - y * q.x + z * q.w,
    )

    fun conjugate() = Quat(w, -x, -y, -z)
    fun norm() = sqrt(w * w + x * x + y * y + z * z)
    fun normalized(): Quat {
        val n = norm()
        return if (n < 1e-9f) IDENTITY else Quat(w / n, x / n, y / n, z / n)
    }

    fun dot(q: Quat) = w * q.w + x * q.x + y * q.y + z * q.z

    /** Same rotation with w >= 0 (shortest arc representation). */
    fun canonical(): Quat = if (w < 0f) Quat(-w, -x, -y, -z) else this

    fun rotate(v: Vec3): Vec3 {
        val qv = Vec3(x, y, z)
        val t = (qv cross v) * 2f
        return v + t * w + (qv cross t)
    }

    /** Rotation angle in radians, in [0, π]. */
    fun angle(): Float = 2f * acos(canonical().w.coerceIn(-1f, 1f))

    fun axis(): Vec3 {
        val c = canonical()
        val s = sqrt(max(0f, 1f - c.w * c.w))
        return if (s < 1e-6f) Vec3.X else Vec3(c.x / s, c.y / s, c.z / s)
    }

    /** Scales the rotation angle by [f] keeping the axis. */
    fun scaled(f: Float): Quat {
        val a = angle()
        if (a < 1e-6f) return IDENTITY
        return fromAxisAngle(axis(), a * f)
    }

    /** Limits the rotation angle to [maxRad]. */
    fun clampAngle(maxRad: Float): Quat {
        val a = angle()
        return if (a <= maxRad) canonical() else fromAxisAngle(axis(), maxRad)
    }

    /**
     * Swing-twist decomposition around unit [axis]: returns the twist part (rotation about [axis]).
     * swing = this * twist.conjugate()
     */
    fun twist(axis: Vec3): Quat {
        val p = axis * (Vec3(x, y, z) dot axis)
        val t = Quat(w, p.x, p.y, p.z)
        return if (t.norm() < 1e-9f) IDENTITY else t.normalized()
    }

    /** Signed twist angle (radians) around unit [axis]. */
    fun twistAngle(axis: Vec3): Float {
        val t = twist(axis).canonical()
        val s = Vec3(t.x, t.y, t.z) dot axis
        return 2f * kotlin.math.atan2(s, t.w)
    }

    /** Writes a column-major 4x4 rotation matrix (OpenGL convention). */
    fun toMatrix(out: FloatArray, offset: Int = 0) {
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        out[offset + 0] = 1f - 2f * (yy + zz)
        out[offset + 1] = 2f * (xy + wz)
        out[offset + 2] = 2f * (xz - wy)
        out[offset + 3] = 0f
        out[offset + 4] = 2f * (xy - wz)
        out[offset + 5] = 1f - 2f * (xx + zz)
        out[offset + 6] = 2f * (yz + wx)
        out[offset + 7] = 0f
        out[offset + 8] = 2f * (xz + wy)
        out[offset + 9] = 2f * (yz - wx)
        out[offset + 10] = 1f - 2f * (xx + yy)
        out[offset + 11] = 0f
        out[offset + 12] = 0f
        out[offset + 13] = 0f
        out[offset + 14] = 0f
        out[offset + 15] = 1f
    }

    companion object {
        val IDENTITY = Quat()

        fun fromAxisAngle(axis: Vec3, rad: Float): Quat {
            val a = axis.normalized()
            val h = rad * 0.5f
            val s = sin(h)
            return Quat(cos(h), a.x * s, a.y * s, a.z * s)
        }

        fun fromAxisAngleDeg(axis: Vec3, deg: Float) = fromAxisAngle(axis, deg * MathUtil.DEG2RAD)

        /** Incremental rotation for body angular velocity [omega] (rad/s) during [dt] seconds. */
        fun fromGyro(omega: Vec3, dt: Float): Quat {
            val mag = omega.length()
            if (mag * dt < 1e-9f) return IDENTITY
            return fromAxisAngle(omega / mag, mag * dt)
        }

        /** Shortest rotation taking unit vector [from] onto unit vector [to]. */
        fun fromTo(from: Vec3, to: Vec3): Quat {
            val a = from.normalized()
            val b = to.normalized()
            val d = a dot b
            if (d > 0.999999f) return IDENTITY
            if (d < -0.999999f) {
                var axis = Vec3.X cross a
                if (axis.length() < 1e-6f) axis = Vec3.Y cross a
                return fromAxisAngle(axis.normalized(), Math.PI.toFloat())
            }
            val c = a cross b
            return Quat(1f + d, c.x, c.y, c.z).normalized()
        }

        fun slerp(a: Quat, b0: Quat, t: Float): Quat {
            var b = b0
            var d = a.dot(b)
            if (d < 0f) {
                b = Quat(-b.w, -b.x, -b.y, -b.z); d = -d
            }
            if (d > 0.9995f) {
                return Quat(
                    a.w + t * (b.w - a.w), a.x + t * (b.x - a.x),
                    a.y + t * (b.y - a.y), a.z + t * (b.z - a.z),
                ).normalized()
            }
            val th0 = acos(d.coerceIn(-1f, 1f))
            val th = th0 * t
            val s0 = cos(th) - d * sin(th) / sin(th0)
            val s1 = sin(th) / sin(th0)
            return Quat(a.w * s0 + b.w * s1, a.x * s0 + b.x * s1, a.y * s0 + b.y * s1, a.z * s0 + b.z * s1)
        }
    }
}

object MathUtil {
    const val RAD2DEG = (180.0 / Math.PI).toFloat()
    const val DEG2RAD = (Math.PI / 180.0).toFloat()
    const val G = 9.80665f

    fun clamp(v: Float, lo: Float, hi: Float) = if (v < lo) lo else if (v > hi) hi else v
    fun clamp01(v: Float) = clamp(v, 0f, 1f)
    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    fun smoothstep(t: Float): Float { val x = clamp01(t); return x * x * (3f - 2f * x) }
    fun easeOutCubic(t: Float): Float { val x = 1f - clamp01(t); return 1f - x * x * x }
    fun easeInOutCubic(t: Float): Float {
        val x = clamp01(t)
        return if (x < 0.5f) 4f * x * x * x else 1f - ((-2f * x + 2f).let { it * it * it }) / 2f
    }

    /** Exponential smoothing factor for a time constant [tauMs] and step [dtMs]. */
    fun expAlpha(dtMs: Float, tauMs: Float): Float = if (tauMs <= 0f) 1f else 1f - exp(-dtMs / tauMs)
}
