package com.skatemartin.engine.calibration

import com.skatemartin.engine.core.MathUtil
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Vec3
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt

enum class CalibrationIssue(val blocking: Boolean, val messageEs: String) {
    NO_GYROSCOPE(true, "Este dispositivo no tiene giroscopio: sólo podrás jugar en modo simulación."),
    NO_ACCELEROMETER(true, "No se detecta acelerómetro."),
    TOO_FEW_SAMPLES(true, "No llegan suficientes datos de los sensores. Inténtalo de nuevo."),
    NOT_STILL(true, "Mantén el móvil quieto durante la calibración."),
    BAD_GRAVITY(true, "La lectura de gravedad es anómala: apoya los codos y repite."),
    LOW_SAMPLE_RATE(false, "Frecuencia de muestreo baja: el reconocimiento puede ser menos preciso."),
    NOT_FLAT(false, "Sujeta el móvil más plano, como una tabla (pantalla hacia arriba)."),
}

/** Output of a calibration: gyro bias, reference orientation and sensor health checks. */
data class CalibrationResult(
    val gyroBias: Vec3,
    val referenceOrientation: Quat,
    val gravityDevice: Vec3,
    val sampleRateHz: Float,
    val gyroNoise: Float,
    val accelNoise: Float,
    val tiltFromFlatDeg: Float,
    val sampleCount: Int,
    val issues: List<CalibrationIssue>,
) {
    val ok: Boolean get() = issues.none { it.blocking }
    val warnings: List<CalibrationIssue> get() = issues.filter { !it.blocking }

    companion object {
        /** Neutral calibration used for simulation mode / before calibrating. */
        val NEUTRAL = CalibrationResult(
            gyroBias = Vec3.ZERO, referenceOrientation = Quat.IDENTITY,
            gravityDevice = Vec3(0f, 0f, MathUtil.G), sampleRateHz = 100f,
            gyroNoise = 0f, accelNoise = 0f, tiltFromFlatDeg = 0f, sampleCount = 0, issues = emptyList(),
        )
    }
}

/**
 * Collects frames while the user holds the phone still in a comfortable position,
 * then computes [CalibrationResult]. Steps (docs/ENGINE_SPEC.md §3):
 * 1) comfortable pose, 2) capture reference, 3) axes, 4) sensor checks, 5) recalibrate anytime.
 */
class CalibrationSession(
    val durationMs: Long = 1500,
    val hasGyroscope: Boolean = true,
    val hasAccelerometer: Boolean = true,
    val maxGyroStd: Float = 0.08f,
    val maxAccelStd: Float = 0.6f,
    val minRateHz: Float = 40f,
) {
    private val frames = ArrayList<SensorFrame>(512)

    fun add(frame: SensorFrame) {
        frames += frame
    }

    val elapsedMs: Long
        get() = if (frames.size < 2) 0 else (frames.last().timestampNs - frames.first().timestampNs) / 1_000_000

    val progress: Float get() = MathUtil.clamp01(elapsedMs.toFloat() / durationMs)
    val isComplete: Boolean get() = elapsedMs >= durationMs

    /** Live stillness indicator for the UI (std of gyro magnitude over the frames so far). */
    val currentGyroStd: Float get() = gyroStd(frames.takeLast(60))

    fun result(): CalibrationResult {
        val issues = ArrayList<CalibrationIssue>()
        if (!hasGyroscope) issues += CalibrationIssue.NO_GYROSCOPE
        if (!hasAccelerometer) issues += CalibrationIssue.NO_ACCELEROMETER
        if (frames.size < 20) {
            issues += CalibrationIssue.TOO_FEW_SAMPLES
            return CalibrationResult(
                Vec3.ZERO, Quat.IDENTITY, Vec3(0f, 0f, MathUtil.G), 0f, 0f, 0f, 0f, frames.size, issues.distinct(),
            )
        }
        val n = frames.size.toFloat()
        var gSum = Vec3.ZERO
        var aSum = Vec3.ZERO
        for (f in frames) { gSum += f.gyro; aSum += f.accel }
        val bias = gSum / n
        val aMean = aSum / n
        var gVar = 0f
        var aVar = 0f
        for (f in frames) {
            val dg = f.gyro - bias; gVar += dg dot dg
            val da = f.accel - aMean; aVar += da dot da
        }
        val gStd = sqrt(gVar / n)
        val aStd = sqrt(aVar / n)
        val spanS = (frames.last().timestampNs - frames.first().timestampNs) / 1e9f
        val rate = if (spanS > 0f) (frames.size - 1) / spanS else 0f
        val aNorm = aMean.length()
        if (gStd > maxGyroStd || aStd > maxAccelStd) issues += CalibrationIssue.NOT_STILL
        if (abs(aNorm - MathUtil.G) > 1.5f) issues += CalibrationIssue.BAD_GRAVITY
        if (rate < minRateHz) issues += CalibrationIssue.LOW_SAMPLE_RATE
        val tilt = if (aNorm > 1e-3f) acos(MathUtil.clamp((aMean / aNorm) dot Vec3.Z, -1f, 1f)) * MathUtil.RAD2DEG else 90f
        if (tilt > 60f) issues += CalibrationIssue.NOT_FLAT
        val reference = frames.last().rotation?.normalized()
            ?: if (aNorm > 1e-3f) Quat.fromTo(aMean / aNorm, Vec3.Z) else Quat.IDENTITY
        return CalibrationResult(
            gyroBias = if (hasGyroscope) bias else Vec3.ZERO,
            referenceOrientation = reference,
            gravityDevice = aMean,
            sampleRateHz = rate,
            gyroNoise = gStd,
            accelNoise = aStd,
            tiltFromFlatDeg = tilt,
            sampleCount = frames.size,
            issues = issues.distinct(),
        )
    }

    private fun gyroStd(list: List<SensorFrame>): Float {
        if (list.size < 2) return 0f
        var m = Vec3.ZERO
        for (f in list) m += f.gyro
        m /= list.size.toFloat()
        var v = 0f
        for (f in list) { val d = f.gyro - m; v += d dot d }
        return sqrt(v / list.size)
    }
}
