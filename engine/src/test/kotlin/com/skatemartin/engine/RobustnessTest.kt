package com.skatemartin.engine

import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.detection.DetectorEvent
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.sim.MotionSimulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Robustness of the recognition pipeline with SIMULATED data: sensor rates seen on real devices
 * (browsers deliver ~60 Hz, phones 100–200 Hz, some 400 Hz) and tricks chained back to back as in
 * a combo. Still simulated: this does not prove real-world accuracy on a phone.
 */
class RobustnessTest {

    private fun describe(events: List<DetectorEvent>) = events.joinToString { e ->
        when (e) {
            is DetectorEvent.Recognized -> "R:${e.result.trick}"
            is DetectorEvent.Landed -> "L:${e.result.trick}/${e.result.landed}"
            is DetectorEvent.Rejected -> "X:${e.reason}"
            is DetectorEvent.Pop -> "P"
        }
    }

    @Test
    fun recognitionWorksAtTypicalDeviceSampleRates() {
        val failures = ArrayList<String>()
        var cases = 0
        for (hz in listOf(50f, 60f, 100f, 200f, 400f)) for (trick in TrickId.entries) for (seed in 1L..2L) {
            cases++
            val engine = SkateEngine(EngineSettings(stance = Stance.REGULAR, screenRotation = ScreenRotation.ROT_90))
            val frames = MotionSimulator(seed * 97 + trick.ordinal)
                .generate(trick, engine.mapper, startNs = 2_000_000_000L, sampleRateHz = hz)
            val events = frames.flatMap { engine.process(it, simulated = true).events }
            val recognized = events.filterIsInstance<DetectorEvent.Recognized>()
            val landed = events.filterIsInstance<DetectorEvent.Landed>()
            val ok = recognized.size == 1 && recognized[0].result.trick == trick &&
                landed.size == 1 && landed[0].result.landed
            if (!ok) failures += "$trick @${hz.toInt()}Hz seed=$seed -> ${describe(events)}"
        }
        assertEquals(5 * 17 * 2, cases)
        assertTrue("${failures.size}/$cases failed:\n" + failures.take(25).joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun chainedTricksAreEachRecognizedOnceInOrder() {
        val sequence = listOf(
            TrickId.KICKFLIP, TrickId.SHUVIT, TrickId.HEELFLIP, TrickId.VARIAL_KICKFLIP,
            TrickId.OLLIE, TrickId.HARDFLIP, TrickId.FS_SHUVIT, TrickId.IMPOSSIBLE, TrickId.LASER_FLIP,
        )
        for (stance in Stance.entries) for (seed in 1L..3L) {
            val engine = SkateEngine(EngineSettings(stance = stance, screenRotation = ScreenRotation.ROT_90))
            val sim = MotionSimulator(seed * 13)
            val frames = ArrayList<SensorFrame>()
            var t = 1_000_000_000L
            for (trick in sequence) {
                // Short pause between tricks (combo pace): 150 ms lead-in + 350 ms tail.
                val part = sim.generate(trick, engine.mapper, startNs = t, leadInMs = 150f, tailMs = 350f)
                frames += part
                t = part.last().timestampNs + 10_000_000L
            }
            val events = frames.flatMap { engine.process(it, simulated = true).events }
            val landedTricks = events.filterIsInstance<DetectorEvent.Landed>().filter { it.result.landed }.map { it.result.trick }
            assertEquals("$stance seed=$seed: ${describe(events)}", sequence, landedTricks)
            assertTrue(events.filterIsInstance<DetectorEvent.Rejected>().none { it.reason.isBail })
        }
    }

    /**
     * Two gestures with little stillness between them (stillness = time from the end of the first wrist
     * motion to the start of the second). After a trick the detector waits for the landing (100 ms quiet)
     * and a 250 ms cooldown, so a second gesture that starts too early may be ignored. Safety property:
     * it is never misread as another trick and never penalised. Usability property: with ≥ 400 ms of
     * stillness both tricks always count (measured threshold with simulated data: 340–380 ms).
     */
    @Test
    fun closelySpacedGesturesAreNeverMisreadAndCountWithA400msPause() {
        val pairs = listOf(
            TrickId.KICKFLIP to TrickId.HEELFLIP, TrickId.HEELFLIP to TrickId.KICKFLIP,
            TrickId.SHUVIT to TrickId.FS_SHUVIT, TrickId.OLLIE to TrickId.KICKFLIP,
            TrickId.VARIAL_KICKFLIP to TrickId.HARDFLIP, TrickId.IMPOSSIBLE to TrickId.LASER_FLIP,
        )
        for ((a, b) in pairs) for (stillMs in listOf(140, 200, 260, 320, 400, 450)) for (seed in 1L..3L) {
            val engine = SkateEngine(EngineSettings(stance = Stance.REGULAR, screenRotation = ScreenRotation.ROT_90))
            val sim = MotionSimulator(seed * 31 + a.ordinal)
            val first = sim.generate(a, engine.mapper, startNs = 1_000_000_000L, leadInMs = 150f, tailMs = 120f)
            val second = sim.generate(b, engine.mapper, startNs = first.last().timestampNs + 10_000_000L,
                leadInMs = (stillMs - 120).toFloat(), tailMs = 600f)
            val events = (first + second).flatMap { engine.process(it, simulated = true).events }
            val recognized = events.filterIsInstance<DetectorEvent.Recognized>().map { it.result.trick }
            val label = "$a->$b stillness=${stillMs}ms seed=$seed: ${describe(events)}"
            assertTrue(label, recognized == listOf(a) || recognized == listOf(a, b))
            assertTrue(label, events.filterIsInstance<DetectorEvent.Rejected>().none { it.reason.isBail })
            if (stillMs >= 400) assertEquals(label, listOf(a, b), recognized)
        }
    }
}
