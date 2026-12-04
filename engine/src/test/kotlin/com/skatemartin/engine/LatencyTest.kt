package com.skatemartin.engine

import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.detection.DetectorEvent
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.sim.MotionSimulator
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Measures the engine's latency with SIMULATED gestures at 200 Hz:
 *  - algorithmic delay (sensor time) from the start of the wrist stroke to Pop / Recognized / Landed;
 *  - CPU time per processed sample on this JVM.
 * The numbers are printed (see the test report's standard output) and bounded by generous limits.
 * Real end-to-end latency on a phone (sensor HAL + rendering) is not measured here.
 */
class LatencyTest {

    @Test
    fun algorithmicAndCpuLatency() {
        val leadInMs = 200f
        val pops = ArrayList<Long>(); val recs = ArrayList<Long>(); val lands = ArrayList<Long>()
        var frames = 0L
        var cpuNs = 0L
        for (trick in TrickId.entries) for (seed in 1L..3L) {
            val engine = SkateEngine(EngineSettings(stance = Stance.REGULAR, screenRotation = ScreenRotation.ROT_90))
            val startNs = 1_000_000_000L
            val list: List<SensorFrame> = MotionSimulator(seed * 7 + trick.ordinal)
                .generate(trick, engine.mapper, startNs = startNs, sampleRateHz = 200f, leadInMs = leadInMs)
            val strokeStartMs = (startNs / 1_000_000L) + leadInMs.toLong()
            for (f in list) {
                val t0 = System.nanoTime()
                val out = engine.process(f, simulated = true)
                cpuNs += System.nanoTime() - t0
                frames++
                val tMs = f.timestampNs / 1_000_000L
                for (e in out.events) when (e) {
                    is DetectorEvent.Pop -> if (pops.size < recs.size + 1) pops += tMs - strokeStartMs
                    is DetectorEvent.Recognized -> recs += tMs - strokeStartMs
                    is DetectorEvent.Landed -> lands += tMs - strokeStartMs
                    else -> Unit
                }
            }
        }
        fun stats(name: String, v: List<Long>): String {
            val s = v.sorted()
            return "%s: median %d ms, p90 %d ms, max %d ms (n=%d)".format(name, s[s.size / 2], s[(s.size * 9) / 10], s.last(), s.size)
        }
        val perFrameUs = cpuNs / 1000.0 / frames
        println("LATENCY (simulated, 200 Hz, from stroke start)")
        println(stats("  pop (immediate feedback)", pops))
        println(stats("  recognized (trick animation starts)", recs))
        println(stats("  landed (score)", lands))
        println("  CPU per sample: %.1f µs (%d samples)".format(perFrameUs, frames))

        assertTrue(pops.isNotEmpty() && recs.isNotEmpty() && lands.isNotEmpty())
        // Generous bounds: the pop must be near-immediate, recognition well under half a second.
        assertTrue("pop median too slow", pops.sorted()[pops.size / 2] <= 120)
        assertTrue("recognition median too slow", recs.sorted()[recs.size / 2] <= 450)
        assertTrue("CPU per sample too high: $perFrameUs µs", perFrameUs < 500.0)
    }
}
