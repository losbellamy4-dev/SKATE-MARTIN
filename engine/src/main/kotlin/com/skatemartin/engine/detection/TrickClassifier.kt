package com.skatemartin.engine.detection

import com.skatemartin.engine.core.MathUtil
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

sealed class Classification {
    data class Trick(val id: TrickId, val confidence: Float, val provisionalQuality: Float) : Classification()
    data class Reject(val reason: RejectReason) : Classification()
}

/**
 * Pure, stateless classifier: TrickFeatures → trick id (+ confidence & provisional quality).
 * Implements the rule table of docs/ENGINE_SPEC.md §5. Never invents a trick: if no axis
 * clearly exceeds its threshold the window is rejected.
 */
object TrickClassifier {

    fun classify(f: TrickFeatures, c: DetectorConfig): Classification {
        if (f.minAccelNorm < c.freeFallAccel && f.minAccelNorm >= 0f) return Classification.Reject(RejectReason.FREE_FALL)
        if (f.durationMs < c.minDurationMs) return Classification.Reject(RejectReason.TOO_SHORT)
        if (f.durationMs > c.maxDurationMs) return Classification.Reject(RejectReason.TOO_LONG)
        for (i in 0..2) if (f[i].signChanges >= c.shakeSignChanges) return Classification.Reject(RejectReason.SHAKE)

        val exF = f.flip.excursionDeg
        val exS = f.shove.excursionDeg
        val exP = f.pitch.excursionDeg
        val rF = abs(exF) / c.flipMinDeg
        val rS = abs(exS) / c.shoveMinDeg
        val rP = abs(exP) / c.impossibleMinDeg
        val rPop = abs(exP) / c.popMinDeg

        val flipOn = abs(exF) >= c.flipMinDeg && f.flip.peakRate >= c.flipPeakRate
        val shoveOn = abs(exS) >= c.shoveMinDeg && f.shove.peakRate >= c.shovePeakRate
        val impOn = abs(exP) >= c.impossibleMinDeg && f.pitch.peakRate >= c.impossiblePeakRate &&
            rP >= c.impossibleDominance * max(rF, rS)
        val popOn = abs(exP) >= c.popMinDeg && f.pitch.peakRate >= c.popPeakRate

        val is360 = abs(exS) >= c.shove360Deg
        val id: TrickId = when {
            impOn -> TrickId.IMPOSSIBLE
            flipOn && shoveOn -> {
                val kick = exF > 0f
                val bs = exS > 0f
                when {
                    kick && bs -> if (is360) TrickId.TRE_FLIP else TrickId.VARIAL_KICKFLIP
                    kick && !bs -> TrickId.HARDFLIP
                    !kick && !bs -> if (is360) TrickId.LASER_FLIP else TrickId.VARIAL_HEELFLIP
                    else -> TrickId.INWARD_HEELFLIP
                }
            }
            flipOn -> {
                val dbl = abs(exF) >= c.doubleFlipDeg
                if (exF > 0f) (if (dbl) TrickId.DOUBLE_KICKFLIP else TrickId.KICKFLIP)
                else (if (dbl) TrickId.DOUBLE_HEELFLIP else TrickId.HEELFLIP)
            }
            shoveOn -> if (exS > 0f) (if (is360) TrickId.SHUVIT_360 else TrickId.SHUVIT)
            else (if (is360) TrickId.FS_SHUVIT_360 else TrickId.FS_SHUVIT)
            popOn -> if (exP > 0f) TrickId.OLLIE else TrickId.NOLLIE
            else -> return Classification.Reject(RejectReason.WEAK)
        }

        // ---- confidence: distance of every axis to its decision boundary ----
        val margins = ArrayList<Float>(4)
        val activeRatios = ArrayList<Float>(3)
        val inactiveRatios = ArrayList<Float>(3)
        var mainPeak = 0f
        var mainMinPeak = 1f
        var mainRatio = -1f
        fun active(ratio: Float, peak: Float, minPeak: Float) {
            margins += ratio - 1f; activeRatios += ratio
            if (ratio > mainRatio) { mainRatio = ratio; mainPeak = peak; mainMinPeak = minPeak }
        }
        fun inactive(ratio: Float, weight: Float = 1f) {
            margins += 1f - ratio; inactiveRatios += ratio * weight
        }
        when (id) {
            TrickId.IMPOSSIBLE -> {
                active(rP, f.pitch.peakRate, c.impossiblePeakRate)
                margins += rP / (c.impossibleDominance * max(max(rF, rS), 1e-3f)) - 1f
                inactiveRatios += rF; inactiveRatios += rS
            }
            TrickId.OLLIE, TrickId.NOLLIE -> {
                active(rPop, f.pitch.peakRate, c.popPeakRate)
                inactive(rF); inactive(rS); inactive(rP, 0.5f)
            }
            else -> {
                if (flipOn) active(rF, f.flip.peakRate, c.flipPeakRate) else inactive(rF)
                if (shoveOn) active(rS, f.shove.peakRate, c.shovePeakRate) else inactive(rS)
                inactive(rP, 0.5f)
            }
        }
        val minMargin = margins.minOrNull() ?: 0f
        var confidence = 0.5f + 0.5f * MathUtil.clamp01(minMargin / 0.5f)
        val activeSignChanges = when (id) {
            TrickId.IMPOSSIBLE, TrickId.OLLIE, TrickId.NOLLIE -> f.pitch.signChanges
            else -> max(if (flipOn) f.flip.signChanges else 0, if (shoveOn) f.shove.signChanges else 0)
        }
        if (activeSignChanges >= 2) confidence *= 0.8f
        if (confidence < c.minConfidence) return Classification.Reject(RejectReason.LOW_CONFIDENCE)

        // ---- provisional execution quality ----
        val sumActive = activeRatios.sum().coerceAtLeast(1e-3f)
        val clarity = 1f - MathUtil.clamp01(inactiveRatios.sum() / sumActive)
        val meanActive = activeRatios.average().toFloat()
        val commitment = MathUtil.clamp01(0.4f + 0.6f * (min(meanActive, 3f) - 1f))
        val snap = MathUtil.clamp01(mainPeak / (2f * mainMinPeak))
        val q0 = MathUtil.clamp01(0.35f * clarity + 0.35f * commitment + 0.30f * snap)
        return Classification.Trick(id, confidence, q0)
    }
}
