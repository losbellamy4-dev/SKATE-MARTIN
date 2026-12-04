package com.skatemartin.engine.game

import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.scoring.ScoreEvent

sealed class ChallengeGoal {
    data class ReachScore(val points: Int) : ChallengeGoal()
    data class LandTrick(val trick: TrickId, val count: Int) : ChallengeGoal()
    data class Sequence(val tricks: List<TrickId>) : ChallengeGoal()
    data class ComboTricks(val tricks: Int) : ChallengeGoal()
    data class PerfectTricks(val count: Int) : ChallengeGoal()
    data object LandAllRequired : ChallengeGoal()
    data object BeatPersonalBest : ChallengeGoal()
    data class DistinctTricks(val count: Int) : ChallengeGoal()
}

data class ChallengeDef(
    val id: String,
    val titleEs: String,
    val descriptionEs: String,
    val goal: ChallengeGoal,
    val timeLimitSec: Int?,
    val rewardXp: Int,
    val tier: Int,
)

object ChallengeCatalog {
    val all: List<ChallengeDef> = listOf(
        ChallengeDef("first_pop", "Primer pop", "Aterriza 3 Ollies.", ChallengeGoal.LandTrick(TrickId.OLLIE, 3), null, 50, 1),
        ChallengeDef("kickflip_5", "Flip a flip", "Aterriza 5 Kickflips.", ChallengeGoal.LandTrick(TrickId.KICKFLIP, 5), null, 100, 1),
        ChallengeDef("heelflip_5", "Talones de oro", "Aterriza 5 Heelflips.", ChallengeGoal.LandTrick(TrickId.HEELFLIP, 5), null, 100, 1),
        ChallengeDef("shove_pair", "Ida y vuelta", "Shuvit seguido de Frontside Shuvit.", ChallengeGoal.Sequence(listOf(TrickId.SHUVIT, TrickId.FS_SHUVIT)), null, 120, 1),
        ChallengeDef("score_2k", "Sprint 2K", "Consigue 2.000 puntos en 60 segundos.", ChallengeGoal.ReachScore(2000), 60, 150, 2),
        ChallengeDef("combo_3", "Encadena", "Haz un combo de 3 trucos.", ChallengeGoal.ComboTricks(3), null, 150, 2),
        ChallengeDef("flip_sequence", "Secuencia flip", "Kickflip → Heelflip → Varial Kickflip.", ChallengeGoal.Sequence(listOf(TrickId.KICKFLIP, TrickId.HEELFLIP, TrickId.VARIAL_KICKFLIP)), null, 200, 2),
        ChallengeDef("perfect_3", "Estilo puro", "Aterriza 3 trucos con calidad Perfecto.", ChallengeGoal.PerfectTricks(3), null, 200, 2),
        ChallengeDef("variety_6", "Repertorio", "Aterriza 6 trucos diferentes en una sesión.", ChallengeGoal.DistinctTricks(6), 120, 220, 3),
        ChallengeDef("laser", "Rayo láser", "Aterriza un Laser Flip.", ChallengeGoal.LandTrick(TrickId.LASER_FLIP, 1), null, 250, 3),
        ChallengeDef("impossible", "Lo imposible", "Aterriza un Impossible.", ChallengeGoal.LandTrick(TrickId.IMPOSSIBLE, 1), null, 250, 3),
        ChallengeDef("hardflip_3", "Duro de pelar", "Aterriza 3 Hardflips.", ChallengeGoal.LandTrick(TrickId.HARDFLIP, 3), null, 250, 3),
        ChallengeDef("combo_6", "Línea larga", "Haz un combo de 6 trucos.", ChallengeGoal.ComboTricks(6), null, 350, 4),
        ChallengeDef("all_required", "Los ocho", "Aterriza los 8 trucos básicos en una sesión.", ChallengeGoal.LandAllRequired, null, 400, 4),
        ChallengeDef("score_10k", "Maratón 10K", "Consigue 10.000 puntos en 120 segundos.", ChallengeGoal.ReachScore(10000), 120, 400, 4),
        ChallengeDef("beat_record", "Supérate", "Bate tu récord personal de puntuación.", ChallengeGoal.BeatPersonalBest, 90, 300, 4),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

/** Tracks one challenge during a session from score events. */
class ChallengeTracker(val def: ChallengeDef, private val personalBest: Int = 0) {
    var completed = false
        private set
    var failed = false
        private set
    private var count = 0
    private var seqIndex = 0
    private val landedSet = HashSet<TrickId>()
    private var bestComboSize = 0
    private var lastScore = 0

    private val targetScore: Int
        get() = when (val g = def.goal) {
            is ChallengeGoal.ReachScore -> g.points
            ChallengeGoal.BeatPersonalBest -> if (personalBest > 0) personalBest + 1 else 1000
            else -> 0
        }

    val progress: Float
        get() = when (val g = def.goal) {
            is ChallengeGoal.ReachScore, ChallengeGoal.BeatPersonalBest -> (lastScore.toFloat() / targetScore).coerceIn(0f, 1f)
            is ChallengeGoal.LandTrick -> (count.toFloat() / g.count).coerceIn(0f, 1f)
            is ChallengeGoal.Sequence -> seqIndex.toFloat() / g.tricks.size
            is ChallengeGoal.ComboTricks -> (bestComboSize.toFloat() / g.tricks).coerceIn(0f, 1f)
            is ChallengeGoal.PerfectTricks -> (count.toFloat() / g.count).coerceIn(0f, 1f)
            ChallengeGoal.LandAllRequired -> landedSet.count { it.required }.toFloat() / TrickId.requiredTricks.size
            is ChallengeGoal.DistinctTricks -> (landedSet.size.toFloat() / g.count).coerceIn(0f, 1f)
        }.let { if (completed) 1f else it }

    val progressTextEs: String
        get() = when (val g = def.goal) {
            is ChallengeGoal.ReachScore, ChallengeGoal.BeatPersonalBest -> "$lastScore / $targetScore pts"
            is ChallengeGoal.LandTrick -> "$count / ${g.count} ${g.trick.displayName}"
            is ChallengeGoal.Sequence -> "Paso $seqIndex / ${g.tricks.size}: siguiente ${g.tricks.getOrNull(seqIndex)?.displayName ?: "✓"}"
            is ChallengeGoal.ComboTricks -> "Mejor combo: $bestComboSize / ${g.tricks}"
            is ChallengeGoal.PerfectTricks -> "$count / ${g.count} perfectos"
            ChallengeGoal.LandAllRequired -> "${landedSet.count { it.required }} / ${TrickId.requiredTricks.size} básicos"
            is ChallengeGoal.DistinctTricks -> "${landedSet.size} / ${g.count} distintos"
        }

    /** @param displayScore current HUD score (banked + combo). Returns true if the challenge just completed. */
    fun onScoreEvent(e: ScoreEvent, displayScore: Int): Boolean {
        if (completed || failed) return false
        lastScore = displayScore
        when (e) {
            is ScoreEvent.TrickScored -> {
                val t = e.scored.trick
                landedSet += t
                bestComboSize = maxOf(bestComboSize, e.combo.size)
                when (val g = def.goal) {
                    is ChallengeGoal.LandTrick -> if (t == g.trick) count++
                    is ChallengeGoal.PerfectTricks -> if (e.scored.perfect) count++
                    is ChallengeGoal.Sequence -> {
                        seqIndex = when {
                            t == g.tricks[seqIndex] -> seqIndex + 1
                            t == g.tricks[0] -> 1
                            else -> 0
                        }
                    }
                    else -> Unit
                }
            }
            is ScoreEvent.Bailed -> if (def.goal is ChallengeGoal.Sequence) seqIndex = 0
            is ScoreEvent.ComboBanked -> Unit
        }
        return checkDone()
    }

    fun onScoreChanged(displayScore: Int): Boolean {
        if (completed || failed) return false
        lastScore = displayScore
        return checkDone()
    }

    fun onTimeUp() {
        if (!completed) failed = true
    }

    private fun checkDone(): Boolean {
        val done = when (val g = def.goal) {
            is ChallengeGoal.ReachScore, ChallengeGoal.BeatPersonalBest -> lastScore >= targetScore
            is ChallengeGoal.LandTrick -> count >= g.count
            is ChallengeGoal.Sequence -> seqIndex >= g.tricks.size
            is ChallengeGoal.ComboTricks -> bestComboSize >= g.tricks
            is ChallengeGoal.PerfectTricks -> count >= g.count
            ChallengeGoal.LandAllRequired -> TrickId.requiredTricks.all { it in landedSet }
            is ChallengeGoal.DistinctTricks -> landedSet.size >= g.count
        }
        if (done) completed = true
        return done
    }
}
