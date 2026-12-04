package com.skatemartin.engine.detection

import com.skatemartin.engine.core.MathUtil
import com.skatemartin.engine.core.RiderRates
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Stateful trick detector (docs/ENGINE_SPEC.md §4): ARMED → ACTIVE → LANDING → COOLDOWN.
 * Feed it rider-axis angular rates (rad/s) at the sensor rate. Thread-confined (call from one thread).
 */
class TrickDetector(var config: DetectorConfig = DetectorConfig()) {
    var state: DetectorState = DetectorState.ARMED
        private set

    /** Marks produced results as coming from the simulator (never presented as real recognition). */
    var simulated: Boolean = false

    private var lastNs = -1L

    // Pre-window accumulator (captures the ramp-up below the start threshold).
    private val preTheta = FloatArray(3)
    private val prePeak = FloatArray(3)

    // Window accumulators.
    private val theta = FloatArray(3)
    private val exc = FloatArray(3)
    private val peak = FloatArray(3)
    private val signState = IntArray(3)
    private val signChanges = IntArray(3)
    private var windowStartNs = 0L
    private var quietSinceNs = -1L
    private var peakPassedSinceNs = -1L
    private var samples = 0
    private var peakLin = 0f
    private var minAccel = Float.MAX_VALUE
    private var freeFallSinceNs = -1L
    private var freeFallDetected = false

    // Landing.
    private var pending: TrickResult? = null
    private var landingStartNs = 0L
    private var landingQuietSinceNs = -1L
    private var landingRecentSum = 0f
    private var landingRecentN = 0

    // Cooldown.
    private var cooldownStartNs = 0L
    private var rearmQuietSinceNs = -1L

    /** Live access for telemetry UIs: current integrated angle per axis (deg) inside a window. */
    fun liveAnglesDeg(): FloatArray = FloatArray(3) { theta[it] * MathUtil.RAD2DEG }

    fun reset() {
        state = DetectorState.ARMED
        lastNs = -1L
        preTheta.fill(0f); prePeak.fill(0f)
        clearWindow()
        pending = null
        rearmQuietSinceNs = -1L
    }

    private fun clearWindow() {
        theta.fill(0f); exc.fill(0f); peak.fill(0f); signState.fill(0); signChanges.fill(0)
        quietSinceNs = -1L; peakPassedSinceNs = -1L; samples = 0; peakLin = 0f
        minAccel = Float.MAX_VALUE; freeFallSinceNs = -1L; freeFallDetected = false
    }

    /**
     * @param linearAccel magnitude of the gravity-free acceleration (m/s²), informative.
     * @param accelNorm magnitude of the raw accelerometer (m/s²) used for free-fall safety; pass -1 if unknown.
     */
    fun process(timestampNs: Long, rates: RiderRates, linearAccel: Float = 0f, accelNorm: Float = -1f): List<DetectorEvent> {
        val dt = if (lastNs < 0 || timestampNs <= lastNs) 0f else ((timestampNs - lastNs) / 1e9f).coerceAtMost(0.05f)
        lastNs = timestampNs
        val c = config
        val mag = rates.magnitude()
        var events: MutableList<DetectorEvent>? = null
        fun emit(e: DetectorEvent) { (events ?: ArrayList<DetectorEvent>(2).also { events = it }).add(e) }

        when (state) {
            DetectorState.ARMED -> {
                if (mag < c.quietRate) {
                    preTheta.fill(0f); prePeak.fill(0f)
                } else {
                    for (i in 0..2) {
                        preTheta[i] += rates[i] * dt
                        prePeak[i] = max(prePeak[i], abs(rates[i]))
                    }
                }
                if (mag >= c.startRate) {
                    clearWindow()
                    windowStartNs = timestampNs
                    for (i in 0..2) {
                        theta[i] = preTheta[i]; exc[i] = preTheta[i]; peak[i] = prePeak[i]
                    }
                    accumulate(rates, 0f, timestampNs, linearAccel, accelNorm)
                    state = DetectorState.ACTIVE
                    emit(DetectorEvent.Pop(ms(timestampNs), simulated))
                }
            }

            DetectorState.ACTIVE -> {
                accumulate(rates, dt, timestampNs, linearAccel, accelNorm)
                val durMs = (timestampNs - windowStartNs) / 1e6f
                if (mag < c.quietRate) {
                    if (quietSinceNs < 0) quietSinceNs = timestampNs
                } else quietSinceNs = -1L
                val quietLong = quietSinceNs >= 0 && (timestampNs - quietSinceNs) / 1e6f >= c.quietTimeMs

                // "All significant axes passed their peak and none is still building outwards".
                var anySignificant = false
                var allPassed = true
                var building = false
                for (i in 0..2) {
                    val minDeg = minDegFor(i) * MathUtil.DEG2RAD
                    if (abs(exc[i]) >= minDeg) {
                        anySignificant = true
                        if (abs(theta[i]) >= c.peakPassedRatio * abs(exc[i])) allPassed = false
                    }
                    if (abs(rates[i]) > c.quietRate && rates[i] * theta[i] > 0f && abs(theta[i]) >= 0.5f * abs(exc[i])) {
                        building = true
                    }
                }
                if (anySignificant && allPassed && !building) {
                    if (peakPassedSinceNs < 0) peakPassedSinceNs = timestampNs
                } else peakPassedSinceNs = -1L
                val peakDone = peakPassedSinceNs >= 0 && (timestampNs - peakPassedSinceNs) / 1e6f >= c.peakPassedMs

                if (freeFallDetected || quietLong || peakDone || durMs > c.maxDurationMs) {
                    val effectiveDur = when {
                        quietLong -> (quietSinceNs - windowStartNs) / 1e6f
                        peakDone -> (peakPassedSinceNs - windowStartNs) / 1e6f
                        else -> durMs
                    }
                    finalizeWindow(timestampNs, effectiveDur, ::emit)
                }
            }

            DetectorState.LANDING -> {
                if (accelNorm >= 0f && accelNorm < c.freeFallAccel) {
                    // Released during the landing phase: void the trick for safety.
                    val p = pending
                    pending = null
                    emit(DetectorEvent.Rejected(RejectReason.FREE_FALL, p?.features, ms(timestampNs), simulated))
                    enterCooldown(timestampNs)
                } else {
                    for (i in 0..2) theta[i] += rates[i] * dt
                    landingRecentSum = landingRecentSum * 0.85f + mag * 0.15f
                    landingRecentN++
                    if (mag < c.quietRate) {
                        if (landingQuietSinceNs < 0) landingQuietSinceNs = timestampNs
                    } else landingQuietSinceNs = -1L
                    val elapsed = (timestampNs - landingStartNs) / 1e6f
                    val quietDone = landingQuietSinceNs >= 0 && (timestampNs - landingQuietSinceNs) / 1e6f >= c.landingQuietMs
                    if (quietDone || elapsed >= c.landingMaxMs) {
                        val p = pending
                        if (p != null) emit(DetectorEvent.Landed(evaluateLanding(p, quietDone, timestampNs)))
                        pending = null
                        enterCooldown(timestampNs)
                    }
                }
            }

            DetectorState.COOLDOWN -> {
                if (mag < c.quietRate) {
                    if (rearmQuietSinceNs < 0) rearmQuietSinceNs = timestampNs
                } else rearmQuietSinceNs = -1L
                val sinceStart = (timestampNs - cooldownStartNs) / 1e6f
                val quietOk = rearmQuietSinceNs >= 0 && (timestampNs - rearmQuietSinceNs) / 1e6f >= c.rearmQuietMs
                if (sinceStart >= c.refractoryMs && quietOk) {
                    state = DetectorState.ARMED
                    preTheta.fill(0f); prePeak.fill(0f)
                }
            }
        }
        return events ?: emptyList()
    }

    private fun minDegFor(axis: Int): Float = when (axis) {
        RiderRates.FLIP -> config.flipMinDeg
        RiderRates.SHOVE -> config.shoveMinDeg
        else -> config.popMinDeg
    }

    private fun accumulate(rates: RiderRates, dt: Float, ts: Long, linearAccel: Float, accelNorm: Float) {
        samples++
        peakLin = max(peakLin, linearAccel)
        if (accelNorm >= 0f) {
            minAccel = min(minAccel, accelNorm)
            if (accelNorm < config.freeFallAccel) {
                if (freeFallSinceNs < 0) freeFallSinceNs = ts
                if ((ts - freeFallSinceNs) / 1e6f >= config.freeFallMs) freeFallDetected = true
            } else freeFallSinceNs = -1L
        }
        for (i in 0..2) {
            val r = rates[i]
            theta[i] += r * dt
            if (abs(theta[i]) > abs(exc[i])) exc[i] = theta[i]
            peak[i] = max(peak[i], abs(r))
            val s = if (r > config.signChangeRate) 1 else if (r < -config.signChangeRate) -1 else 0
            if (s != 0) {
                if (signState[i] != 0 && s != signState[i]) signChanges[i]++
                signState[i] = s
            }
        }
    }

    private fun features(durationMs: Float): TrickFeatures = TrickFeatures(
        flip = AxisFeature(exc[0] * MathUtil.RAD2DEG, peak[0], signChanges[0]),
        shove = AxisFeature(exc[1] * MathUtil.RAD2DEG, peak[1], signChanges[1]),
        pitch = AxisFeature(exc[2] * MathUtil.RAD2DEG, peak[2], signChanges[2]),
        durationMs = durationMs,
        sampleCount = samples,
        peakLinearAccel = peakLin,
        // Free fall only counts if sustained (freeFallDetected); otherwise report a safe value.
        minAccelNorm = if (freeFallDetected) minAccel else if (minAccel == Float.MAX_VALUE) -1f else max(minAccel, config.freeFallAccel),
    )

    private fun finalizeWindow(ts: Long, durationMs: Float, emit: (DetectorEvent) -> Unit) {
        val f = features(durationMs)
        when (val cl = TrickClassifier.classify(f, config)) {
            is Classification.Trick -> {
                val r = TrickResult(
                    trick = cl.id, confidence = cl.confidence, quality = cl.provisionalQuality,
                    landing = null, landed = true, features = f, timestampMs = ms(ts), simulated = simulated,
                )
                emit(DetectorEvent.Recognized(r))
                pending = r
                state = DetectorState.LANDING
                landingStartNs = ts
                landingQuietSinceNs = -1L
                landingRecentSum = 0f
                landingRecentN = 0
            }
            is Classification.Reject -> {
                emit(DetectorEvent.Rejected(cl.reason, f, ms(ts), simulated))
                enterCooldown(ts)
            }
        }
    }

    /** Landing = the wrist returns to the start pose and the phone settles (no penalty for the return stroke). */
    private fun evaluateLanding(p: TrickResult, settled: Boolean, ts: Long): TrickResult {
        var residual = 0f
        for (i in 0..2) {
            val minDeg = minDegFor(i) * MathUtil.DEG2RAD
            if (abs(exc[i]) >= minDeg) residual = max(residual, abs(theta[i]) / abs(exc[i]))
        }
        val residualNorm = MathUtil.clamp01(residual / 0.8f)
        val steadiness = if (settled) 1f - MathUtil.clamp01((landingRecentSum - 0.3f) / 2.0f) else 0.15f
        val landing = MathUtil.clamp01(0.6f * (1f - residualNorm) + 0.4f * steadiness)
        val landed = landing >= 0.15f
        val q = MathUtil.clamp01(0.75f * p.quality + 0.25f * landing)
        return p.copy(quality = q, landing = landing, landed = landed, timestampMs = ms(ts))
    }

    private fun enterCooldown(ts: Long) {
        state = DetectorState.COOLDOWN
        cooldownStartNs = ts
        rearmQuietSinceNs = -1L
    }

    private fun ms(ns: Long) = ns / 1_000_000
}
