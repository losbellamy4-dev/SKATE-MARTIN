package com.skatemartin.engine.physics

import com.skatemartin.engine.core.MathUtil
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.detection.TrickId
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class AnimPhase { RIDING, AIR, BAIL }

/** Pose consumed by any renderer (OpenGL ES on Android, WebGL on web). World: X right, Y up, Z to viewer. */
data class BoardPose(
    val rotation: Quat,
    val height: Float,
    val phase: AnimPhase,
    val trick: TrickId?,
    /** Ground scroll distance (riding feel). */
    val distance: Float,
    val speed: Float,
    /** 0..1 shadow intensity (smaller when high). */
    val shadow: Float,
)

/**
 * Skate "physics" for presentation: live tilt mirroring with smoothing & sensitivity, immediate hop on pop,
 * canonical trick rotations once recognized, bail wobble, and a simple rolling speed model.
 * Rotations: docs/ENGINE_SPEC.md §7 — q_total = q_tilt · q_trick · q_base.
 */
class BoardAnimator(stance: Stance = Stance.REGULAR) {
    var stance: Stance = stance
        set(value) { field = value; base = baseFor(value) }
    var sensitivity = 1f
    var maxTiltDeg = 35f
    var airtimeMs = 700f
    var hopHeight = 0.9f
    var tiltTauMs = 60f

    private var base = baseFor(stance)
    private var tilt = Quat.IDENTITY
    private var yawOffset = 0f
    private var lastMs = -1L

    private var popMs = -1L
    private var airEndMs = -1L
    private var trick: TrickId? = null
    private var trickStartMs = -1L
    private var trickEndMs = -1L
    private var bailStartMs = -1L
    private var lastTrickForPose: TrickId? = null

    var speed = 2.5f
        private set
    var distance = 0f
        private set

    private fun baseFor(s: Stance) = if (s == Stance.REGULAR) Quat.fromAxisAngleDeg(Vec3.Y, 180f) else Quat.IDENTITY

    val inAir: Boolean get() = popMs >= 0

    fun onPop(nowMs: Long) {
        if (popMs >= 0) return
        popMs = nowMs
        airEndMs = nowMs + airtimeMs.toLong()
        trick = null
        bailStartMs = -1L
    }

    fun onRecognized(t: TrickId, nowMs: Long) {
        if (popMs < 0) onPop(nowMs)
        trick = t
        trickStartMs = nowMs
        val minSpin = 380L
        if (airEndMs - 60 - nowMs < minSpin) airEndMs = nowMs + minSpin + 60
        trickEndMs = airEndMs - 60
        lastTrickForPose = t
    }

    fun onRejected(nowMs: Long) {
        trick = null
        bailStartMs = max(nowMs, airEndMs)
        if (popMs < 0) bailStartMs = nowMs
    }

    fun onLanded(landed: Boolean, nowMs: Long) {
        if (!landed) bailStartMs = max(nowMs, airEndMs)
        speed = min(8f, speed + if (landed) 0.4f else -0.8f).coerceAtLeast(1.2f)
    }

    /** "Push" gesture: board accelerates. */
    fun onPush() { speed = min(8f, speed + 1.5f) }

    /** Plays a full trick instantly (trick index demos, S.K.A.T.E. replays, simulation previews). */
    fun playDemo(t: TrickId, nowMs: Long) {
        popMs = -1L
        onPop(nowMs)
        onRecognized(t, nowMs + 120)
    }

    /**
     * @param liveWorld phone rotation relative to calibration, in WORLD frame (null = keep level).
     */
    fun update(nowMs: Long, liveWorld: Quat?): BoardPose {
        val dtMs = if (lastMs < 0) 16f else (nowMs - lastMs).toFloat().coerceIn(0f, 100f)
        lastMs = nowMs

        // Rolling model.
        speed = max(1.2f, speed - 0.15f * dtMs / 1000f)
        distance += speed * dtMs / 1000f

        // Live tilt (frozen & levelled during air/bail).
        val airborne = popMs >= 0 || bailStartMs >= 0
        var target = Quat.IDENTITY
        if (!airborne && liveWorld != null) {
            // High-pass the yaw (no magnetometer → slow drift); keep tilts.
            val yaw = liveWorld.twistAngle(Vec3.Y)
            yawOffset += (yaw - yawOffset) * MathUtil.expAlpha(dtMs, 2500f)
            val deYawed = Quat.fromAxisAngle(Vec3.Y, -yawOffset) * liveWorld
            target = deYawed.scaled(sensitivity).clampAngle(maxTiltDeg * MathUtil.DEG2RAD)
        }
        tilt = Quat.slerp(tilt, target, MathUtil.expAlpha(dtMs, if (airborne) 120f else tiltTauMs))

        var height = 0f
        var qTrick = Quat.IDENTITY
        var phase = AnimPhase.RIDING
        val s = if (stance == Stance.REGULAR) -1f else 1f

        if (popMs >= 0) {
            phase = AnimPhase.AIR
            val total = (airEndMs - popMs).toFloat().coerceAtLeast(1f)
            val u = ((nowMs - popMs) / total).coerceIn(0f, 1f)
            height = hopHeight * 4f * u * (1f - u)
            val noseUp = 14f * if (u < 0.25f) u / 0.25f else max(0f, 1f - (u - 0.25f) / 0.35f)
            var phi = 0f
            var psi = 0f
            var theta = 0f
            val t = trick
            if (t != null && trickEndMs > trickStartMs) {
                val p = MathUtil.easeInOutCubic((nowMs - trickStartMs).toFloat() / (trickEndMs - trickStartMs))
                phi = 360f * t.flips * p
                psi = t.shoveDeg * p
                theta = t.pitchDeg * p
            }
            val qFlip = Quat.fromAxisAngleDeg(Vec3.X, -phi)
            val qPitch = Quat.fromAxisAngleDeg(Vec3.Z, s * (theta + noseUp))
            val qShove = Quat.fromAxisAngleDeg(Vec3.Y, s * psi)
            qTrick = qShove * qPitch * qFlip
            if (nowMs >= airEndMs) {
                popMs = -1L
                trick = null
                height = 0f
                qTrick = Quat.IDENTITY
                phase = AnimPhase.RIDING
            }
        }

        if (bailStartMs in 0..nowMs && popMs < 0) {
            val e = (nowMs - bailStartMs).toFloat()
            if (e > 900f) {
                bailStartMs = -1L
            } else {
                phase = AnimPhase.BAIL
                val damp = exp(-e / 260f)
                val wob = sin(e / 1000f * 2f * PI.toFloat() * 3.2f) * damp
                qTrick = Quat.fromAxisAngleDeg(Vec3.Y, 28f * damp + 10f * wob) *
                    Quat.fromAxisAngleDeg(Vec3.X, 18f * wob)
                height = 0.05f * damp
            }
        }

        val rotation = (tilt * qTrick * base).normalized()
        val shadow = MathUtil.clamp01(1f - height / (hopHeight * 1.6f))
        return BoardPose(rotation, height, phase, if (phase == AnimPhase.AIR) lastTrickForPose else null, distance, speed, shadow)
    }
}
