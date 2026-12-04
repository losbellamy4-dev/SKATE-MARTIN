package com.skatemartin.engine

import com.skatemartin.engine.calibration.CalibrationIssue
import com.skatemartin.engine.calibration.CalibrationSession
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.detection.AxisFeature
import com.skatemartin.engine.detection.RejectReason
import com.skatemartin.engine.detection.TrickFeatures
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.detection.TrickResult
import com.skatemartin.engine.game.AchievementCatalog
import com.skatemartin.engine.game.ChallengeCatalog
import com.skatemartin.engine.game.ChallengeTracker
import com.skatemartin.engine.game.CustomizationCatalog
import com.skatemartin.engine.game.ProfileStats
import com.skatemartin.engine.game.Progression
import com.skatemartin.engine.game.SkateAttempt
import com.skatemartin.engine.game.SkateGame
import com.skatemartin.engine.game.SkateOutcome
import com.skatemartin.engine.game.SkatePhase
import com.skatemartin.engine.physics.AnimPhase
import com.skatemartin.engine.physics.BoardAnimator
import com.skatemartin.engine.scoring.ScoreEngine
import com.skatemartin.engine.scoring.ScoreEvent
import com.skatemartin.engine.scoring.ScoreFormula
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt
import kotlin.random.Random

class GameRulesTest {
    private val f0 = AxisFeature(0f, 0f, 0)
    private val features = TrickFeatures(f0, f0, f0, 200f, 20, 0f, 9.8f)
    private fun landed(t: TrickId, q: Float = 0.5f, ok: Boolean = true) =
        TrickResult(t, 0.9f, q, 0.8f, ok, features, 0L)

    // ---------------- scoring ----------------
    @Test
    fun singleTrickPointsFollowTheFormula() {
        val s = ScoreEngine()
        val ev = s.onLanded(landed(TrickId.KICKFLIP, 0.5f), 1000).filterIsInstance<ScoreEvent.TrickScored>().single()
        // 300 × (0.5 + 0.5) × 1.0 + 50 (new trick) = 350
        assertEquals(350, ev.scored.points)
        assertEquals(350, s.displayScore)
        s.tick(1000 + 2600)
        assertEquals(350, s.total)
    }

    @Test
    fun comboMultiplierFreshnessAndPerfect() {
        val s = ScoreEngine()
        s.onLanded(landed(TrickId.KICKFLIP, 0.5f), 0)                // 350
        s.onLanded(landed(TrickId.HEELFLIP, 0.9f), 1000)             // round(300×1.4×1.1)=462 + 50 = 512
        s.onLanded(landed(TrickId.KICKFLIP, 0.5f), 2000)             // 300×1.0×0.75 = 225 (repeat, no bonus)
        val combo = s.combo!!
        assertEquals(3, combo.size)
        assertEquals(350 + 512 + 225, combo.points)
        assertEquals(1f + 0.5f * 2 + 0.25f * 1, combo.multiplier, 1e-6f)
        val banked = s.tick(4600).filterIsInstance<ScoreEvent.ComboBanked>().single()
        assertEquals((1087 * 2.25f).roundToInt(), banked.banked)
        assertEquals(3, s.bestComboTricks)
    }

    @Test
    fun bailLosesMultiplierAndPenalizes() {
        val s = ScoreEngine()
        s.onLanded(landed(TrickId.OLLIE, 0.5f), 0)      // 100 + 50 = 150
        s.onLanded(landed(TrickId.SHUVIT, 0.5f), 500)   // 150 + 50 = 200
        val ev = s.onRejected(RejectReason.LOW_CONFIDENCE, 900).single() as ScoreEvent.Bailed
        assertEquals(350, ev.banked)
        assertEquals(100, ev.penalty)
        assertEquals(250, s.total)
        assertNull(s.combo)
        assertTrue(s.onRejected(RejectReason.WEAK, 1000).isEmpty())   // accidental motion: ignored
        val summary = s.finish(5000)
        assertEquals(3, summary.attempts)
        assertEquals(1, summary.bails)
        assertEquals(2f / 3f, summary.accuracy, 1e-6f)
    }

    @Test
    fun scoreNeverNegativeAndFailedLandingIsBail() {
        val s = ScoreEngine()
        s.onLanded(landed(TrickId.KICKFLIP, 0.2f, ok = false), 0)
        assertEquals(0, s.total)
        assertEquals(1, s.bails)
        assertEquals(0.25f, ScoreFormula.freshness(10), 1e-6f)
        assertEquals(8f, ScoreFormula.comboMultiplier(30, 17), 1e-6f)
    }

    // ---------------- S.K.A.T.E. ----------------
    @Test
    fun skateFullGameRules() {
        val g = SkateGame(listOf("Ana", "Leo"), word = "SK", lastLetterRetry = true)
        // Ana sets a kickflip, Leo misses → Leo gets "S".
        assertEquals(SkateOutcome.SET_TRICK, g.submit(SkateAttempt(TrickId.KICKFLIP, true)).outcome)
        assertEquals(1, g.state.activeIndex)
        assertEquals(SkateOutcome.MATCH_FAILED_LETTER, g.submit(SkateAttempt(TrickId.HEELFLIP, true)).outcome)
        assertEquals("S", g.state.lettersOf(1))
        assertEquals(0, g.state.activeIndex)
        // Ana fails to set → Leo becomes setter.
        assertEquals(SkateOutcome.SET_FAILED, g.submit(SkateAttempt(null, false)).outcome)
        assertEquals(1, g.state.setterIndex)
        // Leo sets, Ana matches → Leo sets again.
        g.submit(SkateAttempt(TrickId.SHUVIT, true))
        assertEquals(SkateOutcome.MATCHED, g.submit(SkateAttempt(TrickId.SHUVIT, true)).outcome)
        assertEquals(1, g.state.activeIndex)
        // Leo fails setting → Ana sets; Leo on last letter gets 2 attempts.
        g.submit(SkateAttempt(TrickId.OLLIE, false))
        g.submit(SkateAttempt(TrickId.IMPOSSIBLE, true))
        assertEquals(2, g.state.attemptsLeft)
        assertEquals(SkateOutcome.MATCH_FAILED_RETRY, g.submit(SkateAttempt(TrickId.OLLIE, true)).outcome)
        assertEquals(SkateOutcome.GAME_WON, g.submit(SkateAttempt(null, false)).outcome)
        assertEquals(SkatePhase.GAME_OVER, g.state.phase)
        assertEquals(0, g.state.winnerIndex)
        assertEquals(9, g.state.history.size)
    }

    // ---------------- progression, achievements, challenges, customization ----------------
    @Test
    fun levelsAndXp() {
        assertEquals(0, Progression.xpToReach(1))
        assertEquals(250, Progression.xpToReach(2))
        assertEquals(750, Progression.xpToReach(3))
        assertEquals(1500, Progression.xpToReach(4))
        assertEquals(1, Progression.levelForXp(249))
        assertEquals(2, Progression.levelForXp(250))
        assertEquals(3, Progression.levelForXp(750))
        assertEquals(0.5f, Progression.progressInLevel(500), 1e-6f)
    }

    @Test
    fun simulatedSessionsDoNotSetRecords() {
        val s = ScoreEngine()
        s.onLanded(landed(TrickId.KICKFLIP).copy(simulated = true), 0)
        val sum = s.finish(3000)
        assertTrue(sum.simulated)
        val stats = ProfileStats().withSession(sum, Progression.sessionXp(sum))
        assertEquals(0, stats.bestScore)
        // Simulated tricks are practice only: no landed-trick stats, no achievements.
        assertEquals(0, stats.tricksLanded)
        assertEquals(0, stats.totalScore)
        assertTrue(stats.trickCounts.isEmpty())
        assertEquals(1, stats.sessions)
        assertEquals(1, stats.simulatedSessions)
        assertTrue(AchievementCatalog.newlyUnlocked(stats).isEmpty())
        assertEquals((sum.score / 20 + 5) / 4, stats.xp)
    }

    @Test
    fun achievementsAndUnlocks() {
        val stats = ProfileStats(tricksLanded = 1, xp = 800)
        val ids = AchievementCatalog.newlyUnlocked(stats).map { it.id }
        assertTrue("first_trick" in ids)
        assertFalse("tricks_50" in ids)
        val dots = CustomizationCatalog.item("gfx_dots")!!
        assertTrue(CustomizationCatalog.isUnlocked(dots, stats))           // level 3 ≥ 2
        val gold = CustomizationCatalog.item("trucks_gold")!!
        assertFalse(CustomizationCatalog.isUnlocked(gold, stats))
    }

    @Test
    fun sequenceChallenge() {
        val tracker = ChallengeTracker(ChallengeCatalog.byId("flip_sequence")!!)
        val s = ScoreEngine()
        fun land(t: TrickId, ms: Long) = s.onLanded(landed(t), ms).forEach { tracker.onScoreEvent(it, s.displayScore) }
        land(TrickId.KICKFLIP, 0)
        land(TrickId.SHUVIT, 500)         // breaks the sequence
        land(TrickId.KICKFLIP, 1000)
        land(TrickId.HEELFLIP, 1500)
        assertFalse(tracker.completed)
        land(TrickId.VARIAL_KICKFLIP, 2000)
        assertTrue(tracker.completed)
        assertEquals(1f, tracker.progress, 1e-6f)
    }

    // ---------------- calibration ----------------
    @Test
    fun calibrationDetectsStillnessAndMissingSensors() {
        val rnd = Random(1)
        fun frames(noise: Float) = (0..160).map {
            SensorFrame(
                it * 10_000_000L,
                Vec3(0.01f + rnd.nextFloat() * noise, -0.02f, 0.005f),
                Vec3(0f, 0.5f, 9.79f),
            )
        }
        val still = CalibrationSession().apply { frames(0.01f).forEach { add(it) } }
        assertTrue(still.isComplete)
        val r = still.result()
        assertTrue(r.issues.toString(), r.ok)
        assertEquals(0.015f, r.gyroBias.x, 0.01f)
        assertTrue(r.sampleRateHz in 90f..110f)

        val moving = CalibrationSession().apply { frames(1.5f).forEach { add(it) } }
        assertTrue(CalibrationIssue.NOT_STILL in moving.result().issues)

        val noGyro = CalibrationSession(hasGyroscope = false).apply { frames(0f).forEach { add(it) } }
        assertFalse(noGyro.result().ok)
    }

    // ---------------- board animation ----------------
    @Test
    fun boardAnimatorHopsFlipsAndReturnsToBase() {
        val a = BoardAnimator(Stance.REGULAR)
        val start = a.update(0, Quat.IDENTITY)
        assertEquals(AnimPhase.RIDING, start.phase)
        a.onPop(100)
        a.onRecognized(TrickId.KICKFLIP, 250)
        val mid = a.update(450, null)
        assertEquals(AnimPhase.AIR, mid.phase)
        assertTrue(mid.height > 0.3f)
        var p = mid
        var t = 450L
        while (t < 2000) { t += 16; p = a.update(t, Quat.IDENTITY) }
        assertEquals(AnimPhase.RIDING, p.phase)
        assertEquals(0f, p.height, 1e-6f)
        // Back to the stance base orientation (nose to the left for regular).
        val base = Quat.fromAxisAngleDeg(Vec3.Y, 180f)
        assertTrue(kotlin.math.abs(p.rotation.dot(base)) > 0.999f)
    }
}
