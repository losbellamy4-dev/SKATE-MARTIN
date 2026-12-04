package com.skatemartin.engine

import com.skatemartin.engine.calibration.CalibrationResult
import com.skatemartin.engine.calibration.CalibrationSession
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.detection.TrickId.FS_SHUVIT
import com.skatemartin.engine.detection.TrickId.HARDFLIP
import com.skatemartin.engine.detection.TrickId.HEELFLIP
import com.skatemartin.engine.detection.TrickId.IMPOSSIBLE
import com.skatemartin.engine.detection.TrickId.KICKFLIP
import com.skatemartin.engine.detection.TrickId.OLLIE
import com.skatemartin.engine.detection.TrickId.SHUVIT
import com.skatemartin.engine.detection.TrickId.VARIAL_KICKFLIP
import com.skatemartin.engine.sim.MotionSimulator
import com.skatemartin.engine.trace.SensorTrace
import com.skatemartin.engine.trace.TraceEvent
import com.skatemartin.engine.trace.TraceFormat
import com.skatemartin.engine.trace.TraceFormatException
import com.skatemartin.engine.trace.TraceHeader
import com.skatemartin.engine.trace.TraceReplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.random.Random

/**
 * Sensor traces (docs/TRACES.md): the CSV round trip is exact and a replay on a fresh engine takes
 * exactly the decisions the live engine took while recording (the guarantee that makes traces
 * recorded on real phones useful for tuning). Frames here are SIMULATED; real traces come from phones.
 */
class TraceTest {

    private val settings = EngineSettings(stance = Stance.GOOFY, screenRotation = ScreenRotation.ROT_270, difficulty = 1.05f)
    private val bias = Vec3(0.021f, -0.013f, 0.008f)

    /** Real calibration over 1.6 s of still, slightly tilted frames that carry a gyro bias. */
    private fun calibrate(engine: SkateEngine, startNs: Long): CalibrationResult {
        val rnd = Random(5)
        val tilt = Quat.fromAxisAngleDeg(Vec3.X, 8f)
        val gravity = tilt.conjugate().rotate(Vec3(0f, 0f, 9.80665f))
        val s = CalibrationSession()
        var i = 0
        while (!s.isComplete) {
            s.add(SensorFrame(startNs + i * 5_000_000L, bias + Vec3(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) * 0.004f, gravity))
            i++
        }
        val r = s.result()
        assertTrue(r.issues.toString(), r.ok)
        engine.applyCalibration(r)
        return r
    }

    /** Chained simulated gestures at 200 Hz with the same gyro bias a real phone would add. */
    private fun gestures(engine: SkateEngine, tricks: List<TrickId>, startNs: Long, withRotation: Boolean, seed: Long): List<SensorFrame> {
        val sim = MotionSimulator(seed)
        val out = ArrayList<SensorFrame>()
        var t = startNs
        for (trick in tricks) {
            val g = sim.generate(trick, engine.mapper, startNs = t, sampleRateHz = 200f, leadInMs = 250f, tailMs = 700f)
            out += g.map { f ->
                val withBias = f.copy(gyro = f.gyro + bias)
                if (withRotation) withBias.copy(rotation = Quat.fromAxisAngleDeg(Vec3.Z, (f.timestampNs % 7_000_000L) / 1e6f)) else withBias
            }
            t = g.last().timestampNs + 5_000_000L
        }
        return out
    }

    /** Orientation estimate after each recorded frame, live (the filter state is not visible in events). */
    private val liveOrientations = ArrayList<Quat>()

    private fun recordLive(engine: SkateEngine, frames: List<SensorFrame>, cal: CalibrationResult?, label: TrickId? = null): SensorTrace {
        val start = engine.beginTrace()
        liveOrientations.clear()
        val events = frames.flatMap { f ->
            engine.process(f, simulated = false).events.map { TraceEvent.of(it) }.also { liveOrientations += engine.orientation }
        }
        val header = TraceHeader.of(engine.settings, "jvm-test", cal, start, simulated = false, label = label, device = "JVM\ntest, device", created = "2026-12-04T00:00:00Z")
        return SensorTrace(header, frames, events)
    }

    @Test
    fun csvRoundTripIsExactAndReplayMatchesTheLiveEngine() {
        for (withRotation in listOf(false, true)) {
            val engine = SkateEngine(settings)
            val cal = calibrate(engine, 1_000_000_000L)
            val tricks = listOf(KICKFLIP, HEELFLIP, SHUVIT, VARIAL_KICKFLIP, OLLIE, IMPOSSIBLE)
            val frames = gestures(engine, tricks, 3_000_000_000L, withRotation, seed = 11)
            val live = recordLive(engine, frames, cal, label = KICKFLIP)

            val liveTricks = live.recordedEvents.filter { it.kind == TraceEvent.RECOGNIZED }.map { it.trick }
            assertEquals("rotation=$withRotation", tricks, liveTricks)

            val text = TraceFormat.toText(live)
            val parsed = TraceFormat.parse(text)
            assertEquals(live.frames, parsed.frames)
            assertEquals(live.header.copy(device = "JVM test, device"), parsed.header)
            assertEquals(live.recordedEvents.map { it.key }, parsed.recordedEvents.map { it.key })
            assertTrue(parsed.eventsRecorded)

            val replayed = ArrayList<Quat>()
            val report = TraceReplay.replay(parsed) { replayed += it.orientation }
            assertEquals(liveOrientations, replayed)
            assertEquals(live.recordedEvents.map { it.key }, report.events.map { it.key })
            assertEquals(live.recordedEvents.map { it.value }, report.events.map { it.value })
            assertEquals(true, report.matchesRecording)
            assertEquals(tricks, report.recognized)
            assertEquals(1, report.labelHits)
            assertEquals(tricks.size, report.attempts)
            assertEquals(0, report.bails)
        }
    }

    @Test
    fun recordingThatStartsInTheMiddleOfASessionReplaysExactly() {
        val engine = SkateEngine(settings)
        val cal = calibrate(engine, 1_000_000_000L)
        val before = gestures(engine, listOf(HEELFLIP, SHUVIT), 3_000_000_000L, withRotation = false, seed = 3)
        before.forEach { engine.process(it) }            // the filter has moved away from the calibration pose
        val after = gestures(engine, listOf(KICKFLIP, VARIAL_KICKFLIP), before.last().timestampNs + 5_000_000L, false, seed = 4)
        val live = recordLive(engine, after, cal)
        assertNotNull(live.header.filterStart)
        val replayed = ArrayList<Quat>()
        val report = TraceReplay.replay(TraceFormat.parse(TraceFormat.toText(live))) { replayed += it.orientation }
        assertEquals(true, report.matchesRecording)
        assertEquals(live.recordedEvents.map { it.value }, report.events.map { it.value })   // bit-exact, not just the same tricks
        assertEquals(liveOrientations, replayed)                                             // same filter state, frame by frame
        assertEquals(listOf(KICKFLIP, VARIAL_KICKFLIP), report.recognized)
    }

    @Test
    fun replayDetectsWhenOtherThresholdsChangeTheDecisions() {
        val engine = SkateEngine(settings)
        val cal = calibrate(engine, 1_000_000_000L)
        val live = recordLive(engine, gestures(engine, listOf(KICKFLIP, SHUVIT), 3_000_000_000L, false, seed = 8), cal)
        val strict = TraceReplay.replay(live, difficulty = 3f)    // angle thresholds ×3: nothing is a trick
        assertEquals(false, strict.matchesRecording)
        assertTrue(strict.recognized.isEmpty())
    }

    @Test
    fun writerIgnoresTheSpanishDecimalCommaAndUncalibratedTracesRoundTrip() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("es-ES"))
            val engine = SkateEngine(settings)                        // never calibrated: cal=none
            val frames = gestures(engine, listOf(KICKFLIP), 1_000_000_000L, withRotation = false, seed = 2)
            val live = recordLive(engine, frames, cal = null)
            val text = TraceFormat.toText(live)
            assertTrue(text.lines().none { it.startsWith("# event") && Regex("""\d,\d{3}$""").containsMatchIn(it) })
            assertTrue("# cal=none" in text.lines())
            val parsed = TraceFormat.parse(text)
            assertNull(parsed.header.calibration)
            assertEquals(true, TraceReplay.replay(parsed).matchesRecording)
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test
    fun handWrittenAndWebStyleTracesParse() {
        // Starts with a UTF-8 BOM (some editors add one); numbers as JavaScript writes them.
        val text = "\uFEFF" + """
            # skatemartin-trace v1
            # source=web
            # label=HEELFLIP
            # simulated=false
            # stance=GOOFY
            # screenRotation=-90
            # someFutureKey=whatever
            t_ns,gx,gy,gz,ax,ay,az,qw,qx,qy,qz

            1000000,0.001,-2e-7,1e-3,0.1,0.2,9.8
            6000000,0.002,0,0,0.1,0.2,9.8,,,,
            11000000,0.003,0,0,0.1,0.2,9.8,1,0,0,0
        """.trimIndent()
        val t = TraceFormat.parse(text)
        assertEquals("web", t.header.source)
        assertEquals(HEELFLIP, t.header.label)
        assertEquals(Stance.GOOFY, t.header.stance)
        assertEquals(ScreenRotation.ROT_270, t.header.screenRotation)
        assertNull(t.header.calibration)
        assertEquals(3, t.frames.size)
        assertEquals(-2e-7f, t.frames[0].gyro.y)
        assertNull(t.frames[1].rotation)
        assertEquals(Quat(1f, 0f, 0f, 0f), t.frames[2].rotation)
        assertFalse(t.eventsRecorded)
        assertNull(TraceReplay.replay(t).matchesRecording)
        assertEquals(10L, t.durationMs)
        assertEquals(200f, t.rateHz, 0.01f)
    }

    @Test
    fun malformedTracesAreRejectedWithTheLineNumber() {
        val head = TraceFormat.MAGIC + "\n" + TraceFormat.COLUMNS + "\n"
        val bad = mapOf(
            "t_ns,gx\n1,2,3" to "skatemartin-trace",                          // no magic line
            "# skatemartin-trace v9\n" to "versión",
            head + "1,2,3,4,5,6" to "línea 3",                                // 6 columns
            head + "1,0,0,0,0,0,x" to "az no numérico",
            head + "1.5,0,0,0,0,0,9.8" to "t_ns",
            head + "1,0,0,0,0,0,9.8,1,0,,0" to "cuaternión incompleto",
            head + "20,0,0,0,0,0,9.8\n10,0,0,0,0,0,9.8" to "línea 4: el tiempo retrocede",
            "" to "vacía",
        )
        for ((text, expected) in bad) {
            try {
                TraceFormat.parse(text)
                fail("should reject: $text")
            } catch (e: TraceFormatException) {
                assertTrue("«${e.message}» should mention «$expected»", e.message!!.contains(expected))
            }
        }
    }

    /** Quaternions are stored w,x,y,z (the web writer converts from its [x,y,z,w] arrays). */
    @Test
    fun quaternionsAreStoredWxyz() {
        val text = TraceFormat.MAGIC + "\n# cal.reference=0.5,0.1,0.2,0.3\n# filterStart=0.9,0.1,0.2,0.3\n" +
            TraceFormat.COLUMNS + "\n1,0,0,0,0,0,9.8,0.5,0.1,0.2,0.3\n"
        val t = TraceFormat.parse(text)
        val q = Quat(w = 0.5f, x = 0.1f, y = 0.2f, z = 0.3f)
        assertEquals(q, t.header.calibration!!.referenceOrientation)
        assertEquals(Quat(w = 0.9f, x = 0.1f, y = 0.2f, z = 0.3f), t.header.filterStart)
        assertEquals(q, t.frames[0].rotation)
        val back = TraceFormat.toText(t)
        assertTrue(back, "# cal.reference=0.5,0.1,0.2,0.3" in back.lines())
        assertTrue(back, "1,0.0,0.0,0.0,0.0,0.0,9.8,0.5,0.1,0.2,0.3" in back.lines())
    }

    /**
     * The sample written by the WEB engine (tools/write-web-sample-trace.mjs, SIMULATED) is read and
     * replayed here too. JavaScript computes in doubles and the JVM engine in floats: the same tricks,
     * not necessarily bit-identical decisions (within one engine the replay is exact).
     */
    @Test
    fun webSampleTraceReplaysOnTheJvmEngine() {
        val file = File("../docs/traces/ejemplo-simulado-web.csv")
        assertTrue("missing ${file.absolutePath}", file.isFile)
        val t = TraceFormat.parse(file.readText())
        assertTrue("the sample must be marked as simulated", t.header.simulated)
        assertEquals("web-sim", t.header.source)
        assertNotNull(t.header.calibration)
        assertNotNull(t.header.filterStart)
        assertEquals(listOf(OLLIE, KICKFLIP, FS_SHUVIT, HARDFLIP), TraceReplay.replay(t).recognized)
    }

    /** The sample trace shipped in docs/traces/ stays valid and keeps replaying as documented. */
    @Test
    fun shippedSampleTraceIsValid() {
        val file = File("../docs/traces/ejemplo-simulado.csv")
        assertTrue("missing ${file.absolutePath}", file.isFile)
        val t = TraceFormat.parse(file.readText())
        assertTrue("the sample must be marked as simulated", t.header.simulated)
        assertEquals("jvm-sim", t.header.source)
        val r = TraceReplay.replay(t)
        assertEquals(true, r.matchesRecording)
        assertEquals(listOf(KICKFLIP, HEELFLIP, SHUVIT, VARIAL_KICKFLIP), r.recognized)
    }
}
