package com.skatemartin.engine.game

import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.scoring.SessionSummary
import kotlin.math.max

/** Persistent player statistics (stored locally by the app; sync-ready plain data). */
data class ProfileStats(
    val sessions: Int = 0,
    val totalScore: Long = 0,
    val bestScore: Int = 0,
    val bestComboPoints: Int = 0,
    val bestComboTricks: Int = 0,
    val bestTrickPoints: Int = 0,
    val tricksLanded: Int = 0,
    val attempts: Int = 0,
    val bails: Int = 0,
    val perfectCount: Int = 0,
    val trickCounts: Map<TrickId, Int> = emptyMap(),
    val challengesCompleted: Set<String> = emptySet(),
    val achievements: Set<String> = emptySet(),
    val skateGames: Int = 0,
    val xp: Int = 0,
    val playTimeMs: Long = 0,
    val calibrations: Int = 0,
    /** Sessions played with the motion simulator (they never count towards records or achievements). */
    val simulatedSessions: Int = 0,
) {
    val distinctTricks: Int get() = trickCounts.count { it.value > 0 }
    val accuracy: Float get() = if (attempts == 0) 0f else tricksLanded.toFloat() / attempts
    val level: Int get() = Progression.levelForXp(xp)
    val requiredTricksLanded: Int get() = TrickId.requiredTricks.count { (trickCounts[it] ?: 0) > 0 }

    /**
     * Real-sensor sessions update every statistic. Simulated sessions (motion simulator) only add
     * play time, session count and their reduced XP: they never count as landed tricks, records,
     * achievements or challenges, so simulation is never presented as real skill.
     */
    fun withSession(s: SessionSummary, xpGained: Int): ProfileStats {
        if (s.simulated) {
            return copy(
                sessions = sessions + 1,
                simulatedSessions = simulatedSessions + 1,
                xp = xp + xpGained,
                playTimeMs = playTimeMs + s.durationMs,
            )
        }
        val counts = trickCounts.toMutableMap()
        for ((k, v) in s.trickCounts) counts[k] = (counts[k] ?: 0) + v
        return copy(
            sessions = sessions + 1,
            totalScore = totalScore + s.score,
            bestScore = max(bestScore, s.score),
            bestComboPoints = max(bestComboPoints, s.bestComboPoints),
            bestComboTricks = max(bestComboTricks, s.bestComboTricks),
            bestTrickPoints = max(bestTrickPoints, s.bestTrick?.points ?: 0),
            tricksLanded = tricksLanded + s.tricksLanded,
            attempts = attempts + s.attempts,
            bails = bails + s.bails,
            perfectCount = perfectCount + s.perfectCount,
            trickCounts = counts,
            xp = xp + xpGained,
            playTimeMs = playTimeMs + s.durationMs,
        )
    }
}

object Progression {
    /** Cumulative XP needed to reach [level] (level 1 = 0 XP): 250·(L−1)·L/2. */
    fun xpToReach(level: Int): Int = if (level <= 1) 0 else 250 * (level - 1) * level / 2

    fun levelForXp(xp: Int): Int {
        var l = 1
        while (xpToReach(l + 1) <= xp) l++
        return l
    }

    /** Progress 0..1 inside the current level. */
    fun progressInLevel(xp: Int): Float {
        val l = levelForXp(xp)
        val a = xpToReach(l)
        val b = xpToReach(l + 1)
        return ((xp - a).toFloat() / (b - a)).coerceIn(0f, 1f)
    }

    /** XP of a session (simulated sessions give 25 % so practice is rewarded but not farmed). */
    fun sessionXp(s: SessionSummary, challengeXp: Int = 0): Int {
        val base = s.score / 20 + 5 * s.tricksLanded
        return (if (s.simulated) base / 4 else base) + challengeXp
    }

    fun titleForLevel(level: Int): String = when {
        level >= 20 -> "Leyenda"
        level >= 12 -> "Pro"
        level >= 8 -> "Amateur"
        level >= 5 -> "Local"
        level >= 3 -> "Callejero"
        else -> "Novato"
    }
}
