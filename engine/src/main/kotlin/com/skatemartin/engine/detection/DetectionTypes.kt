package com.skatemartin.engine.detection

/** Configurable thresholds of the trick detector (defaults = docs/ENGINE_SPEC.md §4). */
data class DetectorConfig(
    val startRate: Float = 4.0f,
    val quietRate: Float = 1.5f,
    val quietTimeMs: Float = 70f,
    val minDurationMs: Float = 60f,
    val maxDurationMs: Float = 900f,
    val flipMinDeg: Float = 55f,
    val flipPeakRate: Float = 5.0f,
    val doubleFlipDeg: Float = 170f,
    val shoveMinDeg: Float = 45f,
    val shovePeakRate: Float = 4.0f,
    val shove360Deg: Float = 120f,
    val popMinDeg: Float = 20f,
    val popPeakRate: Float = 3.0f,
    val impossibleMinDeg: Float = 110f,
    val impossiblePeakRate: Float = 6.0f,
    val impossibleDominance: Float = 1.3f,
    val shakeSignChanges: Int = 4,
    val signChangeRate: Float = 2.0f,
    val peakPassedRatio: Float = 0.85f,
    val peakPassedMs: Float = 60f,
    val refractoryMs: Float = 250f,
    val rearmQuietMs: Float = 80f,
    val landingQuietMs: Float = 100f,
    val landingMaxMs: Float = 700f,
    val minConfidence: Float = 0.5f,
    /** |accel| below this (m/s²) means the phone is in free fall (it was released/thrown). */
    val freeFallAccel: Float = 3.0f,
    val freeFallMs: Float = 60f,
) {
    /** Scales angle thresholds: < 1 = easier (accessibility / "sensitivity" setting). */
    fun withDifficulty(scale: Float): DetectorConfig = copy(
        flipMinDeg = flipMinDeg * scale,
        shoveMinDeg = shoveMinDeg * scale,
        popMinDeg = popMinDeg * scale,
        impossibleMinDeg = impossibleMinDeg * scale,
        doubleFlipDeg = doubleFlipDeg * scale,
        shove360Deg = shove360Deg * scale,
    )
}

/** Per-axis features measured during a trick window. */
data class AxisFeature(
    /** Signed maximum excursion of the integrated angle, in degrees. */
    val excursionDeg: Float,
    /** Peak absolute angular rate (rad/s). */
    val peakRate: Float,
    /** Number of strong sign reversals (|rate| > signChangeRate on both sides). */
    val signChanges: Int,
)

/** Everything recorded for one movement window (initial/final orientation proxies, rates, timing). */
data class TrickFeatures(
    val flip: AxisFeature,
    val shove: AxisFeature,
    val pitch: AxisFeature,
    val durationMs: Float,
    val sampleCount: Int,
    val peakLinearAccel: Float,
    val minAccelNorm: Float,
) {
    operator fun get(i: Int): AxisFeature = when (i) { 0 -> flip; 1 -> shove; else -> pitch }
}

/** A recognized (or landed) trick with its confidence and execution quality. */
data class TrickResult(
    val trick: TrickId,
    val confidence: Float,
    val quality: Float,
    val landing: Float?,
    val landed: Boolean,
    val features: TrickFeatures,
    val timestampMs: Long,
    val simulated: Boolean = false,
) {
    val qualityLabel: QualityLabel get() = QualityLabel.of(quality)
}

enum class RejectReason(val messageEs: String, val isBail: Boolean) {
    TOO_SHORT("Movimiento demasiado corto", false),
    TOO_LONG("Movimiento demasiado largo", false),
    SHAKE("Vibración / sacudida ignorada", false),
    WEAK("Giro insuficiente", false),
    LOW_CONFIDENCE("Truco no reconocido con seguridad", true),
    FREE_FALL("¡No sueltes el móvil! Truco anulado", true),
}

enum class DetectorState { ARMED, ACTIVE, LANDING, COOLDOWN }

sealed class DetectorEvent {
    abstract val timestampMs: Long

    /** A movement window opened: immediate feedback (hop/pop sound/haptic). */
    data class Pop(override val timestampMs: Long, val simulated: Boolean = false) : DetectorEvent()

    /** Window closed and classified (provisional quality, before landing). */
    data class Recognized(val result: TrickResult) : DetectorEvent() {
        override val timestampMs: Long get() = result.timestampMs
    }

    /** Window closed without a valid trick. */
    data class Rejected(
        val reason: RejectReason,
        val features: TrickFeatures?,
        override val timestampMs: Long,
        val simulated: Boolean = false,
    ) : DetectorEvent()

    /** Landing evaluated: final quality. `result.landed == false` means bail on landing. */
    data class Landed(val result: TrickResult) : DetectorEvent() {
        override val timestampMs: Long get() = result.timestampMs
    }
}
