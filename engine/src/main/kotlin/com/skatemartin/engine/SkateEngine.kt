package com.skatemartin.engine

import com.skatemartin.engine.calibration.CalibrationResult
import com.skatemartin.engine.calibration.CalibrationSession
import com.skatemartin.engine.core.AxisMapper
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.SampleRateEstimator
import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.detection.DetectorConfig
import com.skatemartin.engine.detection.DetectorEvent
import com.skatemartin.engine.detection.DetectorState
import com.skatemartin.engine.detection.TrickDetector
import com.skatemartin.engine.fusion.OrientationFilter
import com.skatemartin.engine.motion.MotionInterpreter
import com.skatemartin.engine.motion.MotionSnapshot

/** User/device settings that affect the control pipeline. */
data class EngineSettings(
    val stance: Stance = Stance.REGULAR,
    val screenRotation: ScreenRotation = ScreenRotation.ROT_90,
    val invertFlip: Boolean = false,
    val invertShove: Boolean = false,
    /** Visual tilt sensitivity for the 3D board (0.5..2). */
    val sensitivity: Float = 1f,
    /** Angle threshold scale: 0.7 = easier, 1.3 = stricter. */
    val difficulty: Float = 1f,
    val detector: DetectorConfig = DetectorConfig(),
)

data class EngineOutput(val events: List<DetectorEvent>, val snapshot: MotionSnapshot)

/**
 * Facade of the whole control pipeline: bias removal → fusion → axis mapping →
 * motion interpretation → trick detection. One instance per game screen; call [process]
 * for every synchronized sensor frame (or simulated frame) from a single thread.
 */
class SkateEngine(settings: EngineSettings = EngineSettings()) {
    var settings: EngineSettings = settings
        set(value) {
            field = value
            mapper = mapperFor(value)
            detector.config = value.detector.withDifficulty(value.difficulty)
        }

    var mapper: AxisMapper = mapperFor(settings)
        private set
    val filter = OrientationFilter()
    val detector = TrickDetector(settings.detector.withDifficulty(settings.difficulty))
    val interpreter = MotionInterpreter()
    val sampleRate = SampleRateEstimator()

    var calibration: CalibrationResult? = null
        private set
    var lastSnapshot: MotionSnapshot = MotionSnapshot.EMPTY
        private set
    var orientation: Quat = Quat.IDENTITY
        private set
    private var relativeDevice: Quat = Quat.IDENTITY

    val detectorState: DetectorState get() = detector.state

    private fun mapperFor(s: EngineSettings) = AxisMapper(s.screenRotation, s.stance, s.invertFlip, s.invertShove)

    fun newCalibrationSession(durationMs: Long = 1500, hasGyroscope: Boolean = true, hasAccelerometer: Boolean = true) =
        CalibrationSession(durationMs, hasGyroscope, hasAccelerometer)

    fun applyCalibration(result: CalibrationResult) {
        calibration = result
        filter.reset(result.referenceOrientation)
        orientation = result.referenceOrientation
        relativeDevice = Quat.IDENTITY
        detector.reset()
        interpreter.reset()
    }

    fun reset() {
        detector.reset()
        interpreter.reset()
        sampleRate.reset()
    }

    /**
     * Starts a sensor-trace recording (com.skatemartin.engine.trace) from a state that
     * [restoreTraceStart] rebuilds exactly on another engine: detector, interpreter and rate estimator
     * are reset and the orientation filter keeps its current orientation with a fresh time base.
     * Returns that orientation (null if the filter was never initialised), to store in the trace.
     */
    fun beginTrace(): Quat? {
        reset()
        val start = if (filter.initialized) filter.q else null
        filter.reset(start)
        return start
    }

    /** Rebuilds on this (fresh) engine the state captured by [beginTrace] when a trace was recorded. */
    fun restoreTraceStart(calibration: CalibrationResult?, filterStart: Quat?) {
        if (calibration != null) applyCalibration(calibration)
        reset()
        filter.reset(filterStart)
    }

    fun process(frame: SensorFrame, simulated: Boolean = false): EngineOutput {
        sampleRate.add(frame.timestampNs)
        val cal = calibration
        val gyro = if (simulated || cal == null) frame.gyro else frame.gyro - cal.gyroBias
        val q = frame.rotation?.normalized() ?: filter.update(gyro, frame.accel, frame.timestampNs)
        orientation = q
        val ref = cal?.referenceOrientation ?: Quat.IDENTITY
        relativeDevice = (ref.conjugate() * q).normalized()
        val gravity = filter.gravityDevice(q)
        val linear = frame.accel - gravity
        val rates = mapper.deviceToRider(gyro)
        val snap = interpreter.update(
            frame.timestampNs,
            mapper.rotationDeviceToScreen(relativeDevice),
            mapper.deviceToScreen(gyro),
            rates,
            mapper.deviceToScreen(linear),
        )
        lastSnapshot = snap
        detector.simulated = simulated
        val events = detector.process(frame.timestampNs, rates, linear.length(), frame.accel.length())
        return EngineOutput(events, snap)
    }

    /** Phone rotation since calibration, expressed in the 3D world frame (feed to BoardAnimator.update). */
    fun relativeWorldRotation(): Quat = mapper.rotationDeviceToWorld(relativeDevice)

    /** Gravity direction measured right now in device frame (for UI hints). */
    fun gravityDevice(): Vec3 = filter.gravityDevice(orientation)
}
