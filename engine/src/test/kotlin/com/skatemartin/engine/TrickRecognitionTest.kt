package com.skatemartin.engine

import com.skatemartin.engine.core.AxisMapper
import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.detection.DetectorEvent
import com.skatemartin.engine.detection.RejectReason
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.sim.MotionSimulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recognition tests with SIMULATED sensor sequences (MotionSimulator). They validate the pipeline
 * (axis mapping → detector → classifier → landing) — NOT real-world recognition on a phone.
 */
class TrickRecognitionTest {

    private fun run(frames: List<SensorFrame>, engine: SkateEngine): List<DetectorEvent> {
        val out = ArrayList<DetectorEvent>()
        for (f in frames) out += engine.process(f, simulated = true).events
        return out
    }

    private fun engineFor(stance: Stance, rot: ScreenRotation) =
        SkateEngine(EngineSettings(stance = stance, screenRotation = rot))

    @Test
    fun everyTrickIsRecognizedInBothStancesAndLandscapeOrientations() {
        val failures = ArrayList<String>()
        var cases = 0
        for (stance in Stance.entries) for (rot in listOf(ScreenRotation.ROT_90, ScreenRotation.ROT_270)) {
            for (trick in TrickId.entries) for (intensity in listOf(0.9f, 1.0f, 1.15f)) for (seed in 1L..3L) {
                cases++
                val engine = engineFor(stance, rot)
                val sim = MotionSimulator(seed * 31 + trick.ordinal)
                val frames = sim.generate(trick, engine.mapper, startNs = 1_000_000_000L, intensity = intensity)
                val events = run(frames, engine)
                val recognized = events.filterIsInstance<DetectorEvent.Recognized>()
                val landed = events.filterIsInstance<DetectorEvent.Landed>()
                val ok = recognized.size == 1 && recognized[0].result.trick == trick &&
                    landed.size == 1 && landed[0].result.landed && landed[0].result.trick == trick
                if (!ok) {
                    failures += "$trick $stance $rot x$intensity seed=$seed -> " +
                        events.joinToString { e ->
                            when (e) {
                                is DetectorEvent.Recognized -> "R:${e.result.trick}(${e.result.features.flip.excursionDeg.toInt()}," +
                                    "${e.result.features.shove.excursionDeg.toInt()},${e.result.features.pitch.excursionDeg.toInt()})"
                                is DetectorEvent.Landed -> "L:${e.result.trick}/${e.result.landed}/${"%.2f".format(e.result.landing)}"
                                is DetectorEvent.Rejected -> "X:${e.reason}"
                                is DetectorEvent.Pop -> "P"
                            }
                        }
                }
            }
        }
        assertEquals(17 * 2 * 2 * 3 * 3, cases)
        assertTrue("${failures.size}/$cases failed:\n" + failures.take(25).joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun recognizedTricksAreMarkedAsSimulated() {
        val engine = engineFor(Stance.REGULAR, ScreenRotation.ROT_90)
        val events = run(MotionSimulator(7).generate(TrickId.KICKFLIP, engine.mapper), engine)
        val landed = events.filterIsInstance<DetectorEvent.Landed>().single()
        assertTrue(landed.result.simulated)
        assertTrue(landed.result.confidence in 0.5f..1f)
        assertTrue(landed.result.quality in 0f..1f)
    }

    @Test
    fun idleJitterAndShakeNeverProduceTricks() {
        for (seed in 1L..5L) {
            val engine = engineFor(Stance.REGULAR, ScreenRotation.ROT_90)
            val sim = MotionSimulator(seed)
            val m = engine.mapper
            var t = 0L
            val frames = ArrayList<SensorFrame>()
            fun add(list: List<SensorFrame>) { frames += list; t = list.last().timestampNs + 10_000_000L }
            add(sim.idle(m, 3000f, t))
            add(sim.handJitter(m, 5000f, t))
            add(sim.shake(m, 2000f, t))
            add(sim.shake(m, 1500f, t, hz = 4f, amp = 14f))
            add(sim.idle(m, 1000f, t))
            val events = run(frames, engine)
            assertTrue("seed $seed: ${events.filter { it !is DetectorEvent.Pop }}", events.none { it is DetectorEvent.Recognized || it is DetectorEvent.Landed })
            // Rejections caused by accidental motion must never be bails.
            assertTrue(events.filterIsInstance<DetectorEvent.Rejected>().none { it.reason.isBail })
        }
    }

    @Test
    fun returnStrokeDoesNotCreateAnOppositeTrick() {
        val engine = engineFor(Stance.GOOFY, ScreenRotation.ROT_90)
        val sim = MotionSimulator(11)
        val seq = listOf(TrickId.KICKFLIP, TrickId.HEELFLIP, TrickId.SHUVIT, TrickId.VARIAL_KICKFLIP, TrickId.IMPOSSIBLE, TrickId.LASER_FLIP)
        val frames = ArrayList<SensorFrame>()
        var t = 0L
        for (trick in seq) {
            val f = sim.generate(trick, engine.mapper, startNs = t)
            frames += f
            t = f.last().timestampNs + 10_000_000L
        }
        val recognized = run(frames, engine).filterIsInstance<DetectorEvent.Recognized>().map { it.result.trick }
        assertEquals(seq, recognized)
    }

    @Test
    fun releasingThePhoneVoidsTheTrick() {
        val engine = engineFor(Stance.REGULAR, ScreenRotation.ROT_90)
        val frames = MotionSimulator(5).generate(TrickId.KICKFLIP, engine.mapper, startNs = 0L)
        // Simulate free fall (|a| ≈ 0) during 120 ms right after the stroke starts.
        val t0 = 200_000_000L + 40_000_000L
        val t1 = t0 + 120_000_000L
        val modified = frames.map { if (it.timestampNs in t0..t1) it.copy(accel = Vec3(0.1f, 0.2f, 0.3f)) else it }
        val events = run(modified, engine)
        assertTrue(events.any { it is DetectorEvent.Rejected && it.reason == RejectReason.FREE_FALL })
        assertTrue(events.none { it is DetectorEvent.Landed })
    }

    @Test
    fun timidGestureIsRejectedNotInvented() {
        val engine = engineFor(Stance.REGULAR, ScreenRotation.ROT_90)
        // 40 % of a kickflip gesture (≈38°) is below the 55° flip threshold.
        val events = run(MotionSimulator(3).generate(TrickId.KICKFLIP, engine.mapper, intensity = 0.4f), engine)
        assertTrue(events.none { it is DetectorEvent.Recognized && it.result.trick == TrickId.KICKFLIP })
    }

    @Test
    fun invertFlipSettingSwapsKickflipAndHeelflip() {
        val normal = engineFor(Stance.REGULAR, ScreenRotation.ROT_90)
        val frames = MotionSimulator(9).generate(TrickId.KICKFLIP, normal.mapper)
        val inverted = SkateEngine(EngineSettings(invertFlip = true))
        val r = run(frames, inverted).filterIsInstance<DetectorEvent.Recognized>().single()
        assertEquals(TrickId.HEELFLIP, r.result.trick)
    }

    @Test
    fun axisMapperRoundTripsAndKickflipSign() {
        for (rot in ScreenRotation.entries) for (st in Stance.entries) for (inv in listOf(false, true)) {
            val m = AxisMapper(rot, st, inv, !inv)
            val v = Vec3(0.3f, -1.2f, 2.5f)
            val back = m.screenToDevice(m.deviceToScreen(v))
            assertEquals(v.x, back.x, 1e-5f); assertEquals(v.y, back.y, 1e-5f); assertEquals(v.z, back.z, 1e-5f)
            val r = m.deviceToRider(v)
            val d = m.riderToDevice(r)
            assertEquals(v.x, d.x, 1e-5f); assertEquals(v.y, d.y, 1e-5f); assertEquals(v.z, d.z, 1e-5f)
        }
        // Landscape (device top on the left): rolling so the near edge rises = +ωy device = kickflip.
        val m = AxisMapper(ScreenRotation.ROT_90, Stance.REGULAR)
        assertTrue(m.deviceToRider(Vec3(0f, 3f, 0f)).flip > 0f)
        assertTrue(AxisMapper(ScreenRotation.ROT_90, Stance.GOOFY).deviceToRider(Vec3(0f, 3f, 0f)).flip > 0f)
    }
}
