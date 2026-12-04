package com.skatemartin.engine.motion

import com.skatemartin.engine.core.MathUtil
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.RiderRates
import com.skatemartin.engine.core.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** Elementary motion primitives (docs/ENGINE_SPEC.md §4, "interpretación de movimientos"). */
enum class MotionPrimitive(val labelEs: String) {
    STILL("Quieto"),
    TILT_LEFT("Inclinación izquierda"),
    TILT_RIGHT("Inclinación derecha"),
    TILT_FORWARD("Inclinación adelante"),
    TILT_BACK("Inclinación atrás"),
    DIAGONAL("Inclinación diagonal"),
    MOVE_UP("Movimiento arriba"),
    MOVE_DOWN("Movimiento abajo"),
    MOVE_LEFT("Movimiento izquierda"),
    MOVE_RIGHT("Movimiento derecha"),
    MOVE_FORWARD("Movimiento adelante"),
    MOVE_BACK("Movimiento atrás"),
    ROTATING("Rotación"),
    SHAKE("Vibración"),
    TREMOR("Movimiento involuntario"),
}

/** Snapshot of the interpreted motion for HUD / calibration test screen. */
data class MotionSnapshot(
    val timestampNs: Long,
    /** + = right end of the phone goes down (screen frame, relative to calibration). */
    val tiltRightDeg: Float,
    /** + = far edge (top of screen) goes down. */
    val tiltForwardDeg: Float,
    /** Heading change, + = counter-clockwise seen from above. */
    val yawDeg: Float,
    val rates: RiderRates,
    val angularSpeed: Float,
    val linearAccelScreen: Vec3,
    val primitives: Set<MotionPrimitive>,
    /** RMS of the high-frequency gyro component (rad/s): vibration / tremor level. */
    val noiseLevel: Float,
) {
    companion object {
        val EMPTY = MotionSnapshot(0, 0f, 0f, 0f, RiderRates.ZERO, 0f, Vec3.ZERO, setOf(MotionPrimitive.STILL), 0f)
    }
}

/**
 * Distinguishes sustained tilt vs real rotation vs translation impulses vs vibration vs involuntary tremor,
 * using hysteresis and hold times so short accidental movements are not reported.
 */
class MotionInterpreter(
    val tiltOnDeg: Float = 12f,
    val tiltOffDeg: Float = 8f,
    val tiltHoldMs: Float = 150f,
    val moveAccel: Float = 2.5f,
    val moveHoldMs: Float = 250f,
    val rotatingRate: Float = 2.0f,
    val shakeRms: Float = 0.8f,
    val tremorRms: Float = 0.06f,
) {
    private var lastNs = -1L
    private val tiltOn = BooleanArray(4)        // left, right, forward, back
    private val tiltCandidateSince = LongArray(4) { -1L }
    private val moveUntil = LongArray(6)        // up, down, left, right, forward, back (expiry ns)
    private val lowPass = floatArrayOf(0f, 0f, 0f)
    private var hfEnergy = 0f
    private var signFlips = 0f
    private val lastSign = IntArray(3)

    fun reset() {
        lastNs = -1L
        tiltOn.fill(false); tiltCandidateSince.fill(-1L); moveUntil.fill(0L)
        lowPass.fill(0f); hfEnergy = 0f; signFlips = 0f; lastSign.fill(0)
    }

    /**
     * @param relativeScreen rotation since calibration expressed in SCREEN frame.
     * @param gyroScreen angular velocity in screen frame (rad/s).
     * @param linearAccelScreen gravity-free acceleration in screen frame (m/s²).
     */
    fun update(
        timestampNs: Long,
        relativeScreen: Quat,
        gyroScreen: Vec3,
        rates: RiderRates,
        linearAccelScreen: Vec3,
    ): MotionSnapshot {
        val dtMs = if (lastNs < 0) 10f else ((timestampNs - lastNs) / 1e6f).coerceIn(0f, 100f)
        lastNs = timestampNs

        val up = relativeScreen.rotate(Vec3.Z)
        val tiltRight = atan2(up.x, up.z) * MathUtil.RAD2DEG
        val tiltForward = atan2(up.y, up.z) * MathUtil.RAD2DEG
        val lx = relativeScreen.rotate(Vec3.X)
        val yaw = atan2(lx.y, lx.x) * MathUtil.RAD2DEG
        val speed = gyroScreen.length()

        // High-frequency gyro energy (vibration/tremor detector).
        val a = MathUtil.expAlpha(dtMs, 80f)
        var hf = 0f
        for (i in 0..2) {
            val g = gyroScreen[i]
            lowPass[i] += (g - lowPass[i]) * a
            val h = g - lowPass[i]
            hf += h * h
            val s = if (h > 0.3f) 1 else if (h < -0.3f) -1 else 0
            if (s != 0 && lastSign[i] != 0 && s != lastSign[i]) signFlips += 1f
            if (s != 0) lastSign[i] = s
        }
        val e = MathUtil.expAlpha(dtMs, 250f)
        hfEnergy += (hf - hfEnergy) * e
        signFlips *= (1f - MathUtil.expAlpha(dtMs, 400f))
        val noise = sqrt(hfEnergy)

        val prims = LinkedHashSet<MotionPrimitive>()
        val slow = speed < 1.0f
        // Sustained tilts (hysteresis + hold time); only when the phone is not rotating fast.
        val tiltValues = floatArrayOf(-tiltRight, tiltRight, tiltForward, -tiltForward)
        for (i in 0..3) {
            val v = tiltValues[i]
            if (tiltOn[i]) {
                if (v < tiltOffDeg) tiltOn[i] = false
            } else if (v > tiltOnDeg && slow) {
                if (tiltCandidateSince[i] < 0) tiltCandidateSince[i] = timestampNs
                if ((timestampNs - tiltCandidateSince[i]) / 1e6f >= tiltHoldMs) tiltOn[i] = true
            } else tiltCandidateSince[i] = -1L
        }
        if (tiltOn[0]) prims += MotionPrimitive.TILT_LEFT
        if (tiltOn[1]) prims += MotionPrimitive.TILT_RIGHT
        if (tiltOn[2]) prims += MotionPrimitive.TILT_FORWARD
        if (tiltOn[3]) prims += MotionPrimitive.TILT_BACK
        if ((tiltOn[0] || tiltOn[1]) && (tiltOn[2] || tiltOn[3])) prims += MotionPrimitive.DIAGONAL

        // Translation impulses (screen frame: x right, y forward/away, z up).
        val hold = (moveHoldMs * 1e6f).toLong()
        val la = linearAccelScreen
        if (speed < 3f) { // big rotations produce fake linear acceleration; ignore them
            if (la.z > moveAccel) moveUntil[0] = timestampNs + hold
            if (la.z < -moveAccel) moveUntil[1] = timestampNs + hold
            if (la.x < -moveAccel) moveUntil[2] = timestampNs + hold
            if (la.x > moveAccel) moveUntil[3] = timestampNs + hold
            if (la.y > moveAccel) moveUntil[4] = timestampNs + hold
            if (la.y < -moveAccel) moveUntil[5] = timestampNs + hold
        }
        val moves = arrayOf(
            MotionPrimitive.MOVE_UP, MotionPrimitive.MOVE_DOWN, MotionPrimitive.MOVE_LEFT,
            MotionPrimitive.MOVE_RIGHT, MotionPrimitive.MOVE_FORWARD, MotionPrimitive.MOVE_BACK,
        )
        for (i in 0..5) if (moveUntil[i] > timestampNs) prims += moves[i]

        if (speed >= rotatingRate) prims += MotionPrimitive.ROTATING
        if (noise >= shakeRms && signFlips > 3f) prims += MotionPrimitive.SHAKE
        else if (noise >= tremorRms && speed < rotatingRate && prims.isEmpty()) prims += MotionPrimitive.TREMOR
        if (prims.isEmpty() || (prims.size == 1 && MotionPrimitive.TREMOR in prims && abs(speed) < 0.3f)) {
            prims += MotionPrimitive.STILL
        }
        return MotionSnapshot(timestampNs, tiltRight, tiltForward, yaw, rates, speed, la, prims, noise)
    }
}
