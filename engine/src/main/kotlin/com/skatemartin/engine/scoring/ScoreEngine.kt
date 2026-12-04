package com.skatemartin.engine.scoring

import com.skatemartin.engine.detection.RejectReason
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.detection.TrickResult
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Scoring constants (docs/ENGINE_SPEC.md §6). */
data class ScoreConfig(
    val comboWindowMs: Long = 2500,
    val bailPenalty: Int = 100,
    val newTrickBonus: Int = 50,
    val maxComboMultiplier: Float = 8f,
    val freshnessDecay: Float = 0.75f,
    val freshnessMemory: Int = 5,
    val minFreshness: Float = 0.25f,
    val perfectThreshold: Float = 0.88f,
    val perfectBonus: Float = 1.10f,
)

data class ScoredTrick(
    val result: TrickResult,
    val points: Int,
    val qualityMultiplier: Float,
    val freshness: Float,
    val perfect: Boolean,
    val newTrickBonus: Int,
    val comboIndex: Int,
    val timestampMs: Long,
) {
    val trick: TrickId get() = result.trick
}

data class ComboState(val tricks: List<ScoredTrick>, val lastLandMs: Long) {
    val size: Int get() = tricks.size
    val points: Int get() = tricks.sumOf { it.points }
    val unique: Int get() = tricks.map { it.trick }.distinct().size
    val multiplier: Float get() = ScoreFormula.comboMultiplier(size, unique)
    val total: Int get() = (points * multiplier).roundToInt()
}

sealed class ScoreEvent {
    data class TrickScored(val scored: ScoredTrick, val combo: ComboState) : ScoreEvent()
    data class ComboBanked(val combo: ComboState, val banked: Int) : ScoreEvent()
    data class Bailed(val lostCombo: ComboState?, val banked: Int, val penalty: Int, val reasonEs: String) : ScoreEvent()
}

data class SessionSummary(
    val score: Int,
    val tricksLanded: Int,
    val attempts: Int,
    val bails: Int,
    val bestComboPoints: Int,
    val bestComboTricks: Int,
    val bestTrick: ScoredTrick?,
    val trickCounts: Map<TrickId, Int>,
    val perfectCount: Int,
    val averageQuality: Float,
    val durationMs: Long,
    val landed: List<ScoredTrick>,
    val simulated: Boolean,
) {
    val distinctTricks: Int get() = trickCounts.size
    val accuracy: Float get() = if (attempts == 0) 0f else tricksLanded.toFloat() / attempts
}

object ScoreFormula {
    fun comboMultiplier(n: Int, unique: Int, cap: Float = 8f): Float =
        if (n <= 0) 1f else min(cap, 1f + 0.5f * (n - 1) + 0.25f * (max(unique, 1) - 1))

    fun qualityMultiplier(q: Float): Float = 0.5f + q.coerceIn(0f, 1f)

    fun freshness(repeatsInMemory: Int, decay: Float = 0.75f, floor: Float = 0.25f): Float =
        max(floor, decay.pow(repeatsInMemory))
}

/**
 * Original scoring system: per-trick points from difficulty × execution quality × freshness,
 * combos with a multiplier, bail penalties, new-trick bonus and session records.
 * Times are in ms from any monotonic clock supplied by the caller (testable).
 */
class ScoreEngine(val config: ScoreConfig = ScoreConfig(), private val startMs: Long = 0L) {
    var total: Int = 0
        private set
    var combo: ComboState? = null
        private set
    var attempts = 0
        private set
    var bails = 0
        private set
    var bestComboPoints = 0
        private set
    var bestComboTricks = 0
        private set
    var bestTrick: ScoredTrick? = null
        private set
    private val landed = ArrayList<ScoredTrick>()
    private val recent = ArrayDeque<TrickId>()
    private val seenThisSession = HashSet<TrickId>()
    private var anySimulated = false
    private var lastMs = startMs

    /** Score shown in the HUD: banked total + current combo potential. */
    val displayScore: Int get() = total + (combo?.total ?: 0)

    fun onLanded(result: TrickResult, nowMs: Long): List<ScoreEvent> {
        lastMs = nowMs
        if (result.simulated) anySimulated = true
        if (!result.landed) return bail(nowMs, "Aterrizaje fallido")
        val out = ArrayList<ScoreEvent>(2)
        val c0 = combo
        if (c0 != null && nowMs - c0.lastLandMs > config.comboWindowMs) out += bank()
        attempts++
        val repeats = recent.count { it == result.trick }
        val fresh = ScoreFormula.freshness(repeats, config.freshnessDecay, config.minFreshness)
        val qm = ScoreFormula.qualityMultiplier(result.quality)
        val perfect = result.quality >= config.perfectThreshold
        val bonus = if (seenThisSession.add(result.trick)) config.newTrickBonus else 0
        val pts = (result.trick.basePoints * qm * fresh * (if (perfect) config.perfectBonus else 1f)).roundToInt() + bonus
        val prev = combo?.tricks ?: emptyList()
        val scored = ScoredTrick(result, pts, qm, fresh, perfect, bonus, prev.size + 1, nowMs)
        val newCombo = ComboState(prev + scored, nowMs)
        combo = newCombo
        landed += scored
        recent.addLast(result.trick)
        while (recent.size > config.freshnessMemory) recent.removeFirst()
        if (bestTrick == null || pts > bestTrick!!.points) bestTrick = scored
        out += ScoreEvent.TrickScored(scored, newCombo)
        return out
    }

    /** Detector rejections: only "bail" reasons are penalized; small/accidental motions are ignored. */
    fun onRejected(reason: RejectReason, nowMs: Long, simulated: Boolean = false): List<ScoreEvent> {
        lastMs = nowMs
        if (simulated) anySimulated = true
        return if (reason.isBail) bail(nowMs, reason.messageEs) else emptyList()
    }

    /** Call regularly (e.g., every frame) to bank combos whose window expired. */
    fun tick(nowMs: Long): List<ScoreEvent> {
        lastMs = nowMs
        val c = combo ?: return emptyList()
        return if (nowMs - c.lastLandMs > config.comboWindowMs) listOf(bank()) else emptyList()
    }

    /** Remaining fraction of the combo window (1 → just landed, 0 → about to bank). */
    fun comboTimeLeft(nowMs: Long): Float {
        val c = combo ?: return 0f
        return (1f - (nowMs - c.lastLandMs).toFloat() / config.comboWindowMs).coerceIn(0f, 1f)
    }

    fun finish(nowMs: Long): SessionSummary {
        if (combo != null) bank()
        val counts = landed.groupingBy { it.trick }.eachCount()
        return SessionSummary(
            score = total,
            tricksLanded = landed.size,
            attempts = attempts,
            bails = bails,
            bestComboPoints = bestComboPoints,
            bestComboTricks = bestComboTricks,
            bestTrick = bestTrick,
            trickCounts = counts,
            perfectCount = landed.count { it.perfect },
            averageQuality = if (landed.isEmpty()) 0f else landed.map { it.result.quality }.average().toFloat(),
            durationMs = max(0L, nowMs - startMs),
            landed = landed.toList(),
            simulated = anySimulated,
        )
    }

    private fun bank(): ScoreEvent.ComboBanked {
        val c = combo!!
        val banked = c.total
        total += banked
        if (banked > bestComboPoints) bestComboPoints = banked
        if (c.size > bestComboTricks) bestComboTricks = c.size
        combo = null
        return ScoreEvent.ComboBanked(c, banked)
    }

    private fun bail(nowMs: Long, reason: String): List<ScoreEvent> {
        attempts++
        bails++
        val c = combo
        val banked = c?.points ?: 0
        total += banked
        if (c != null && c.size > bestComboTricks) bestComboTricks = c.size
        val penalty = min(config.bailPenalty, total)
        total -= penalty
        combo = null
        return listOf(ScoreEvent.Bailed(c, banked, penalty, reason))
    }
}
