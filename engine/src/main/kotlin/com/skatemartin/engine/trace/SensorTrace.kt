package com.skatemartin.engine.trace

import com.skatemartin.engine.EngineSettings
import com.skatemartin.engine.SkateEngine
import com.skatemartin.engine.calibration.CalibrationIssue
import com.skatemartin.engine.calibration.CalibrationResult
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.detection.DetectorConfig
import com.skatemartin.engine.detection.DetectorEvent
import com.skatemartin.engine.detection.RejectReason
import com.skatemartin.engine.detection.TrickId
import java.util.Locale

/*
 * Raw sensor recordings ("traces"). The Android app and the web version write the SAME plain-text
 * CSV format (docs/TRACES.md); any trace can be replayed through [SkateEngine] on a computer, so the
 * recognition thresholds can be measured and tuned with REAL sensor data from many phones and people
 * instead of being guessed. A trace recorded on a phone replays bit-for-bit like it ran live
 * (see [SkateEngine.beginTrace] / [SkateEngine.restoreTraceStart]).
 */

/** Settings, calibration and context needed to replay a recording exactly. */
data class TraceHeader(
    /** Who wrote it: "android", "web" or "jvm-sim". */
    val source: String,
    /** Free-text phone model (no personal data). */
    val device: String = "",
    /** UTC ISO-8601 creation time. */
    val created: String = "",
    /** Trick the person intended to repeat during the recording (null = free / unlabeled). */
    val label: TrickId? = null,
    /** True if the frames came from the motion simulator: never counts as real recognition. */
    val simulated: Boolean = false,
    val stance: Stance = Stance.REGULAR,
    val screenRotation: ScreenRotation = ScreenRotation.ROT_90,
    val invertFlip: Boolean = false,
    val invertShove: Boolean = false,
    val sensitivity: Float = 1f,
    val difficulty: Float = 1f,
    /** Calibration in use when the recording started (null = none). */
    val calibration: CalibrationResult? = null,
    /** Orientation-filter state when the recording started (null = not initialised). */
    val filterStart: Quat? = null,
) {
    /** Engine settings of the recording; [detector] lets a replay try other thresholds. */
    fun engineSettings(detector: DetectorConfig = DetectorConfig(), difficulty: Float = this.difficulty) = EngineSettings(
        stance = stance, screenRotation = screenRotation, invertFlip = invertFlip, invertShove = invertShove,
        sensitivity = sensitivity, difficulty = difficulty, detector = detector,
    )

    companion object {
        fun of(
            settings: EngineSettings,
            source: String,
            calibration: CalibrationResult?,
            filterStart: Quat?,
            simulated: Boolean,
            label: TrickId? = null,
            device: String = "",
            created: String = "",
        ) = TraceHeader(
            source = source, device = device, created = created, label = label, simulated = simulated,
            stance = settings.stance, screenRotation = settings.screenRotation,
            invertFlip = settings.invertFlip, invertShove = settings.invertShove,
            sensitivity = settings.sensitivity, difficulty = settings.difficulty,
            calibration = calibration, filterStart = filterStart,
        )
    }
}

/** Compact record of one detector event, comparable between the phone and a replay. */
data class TraceEvent(
    val timestampMs: Long,
    val kind: String,
    /** Trick for [RECOGNIZED] / [LANDED]. */
    val trick: TrickId? = null,
    /** Reason for [REJECTED]. */
    val reason: RejectReason? = null,
    /** Landing outcome for [LANDED]. */
    val landed: Boolean? = null,
    /** Confidence (recognized) or quality (landed); informative, not part of [key]. */
    val value: Float? = null,
) {
    /** The decision itself (time, kind, trick/reason, landed), without informative floats. */
    val key: String get() = "$timestampMs,$kind,${trick?.name ?: reason?.name ?: ""},${landed ?: ""}"

    companion object {
        const val POP = "pop"
        const val RECOGNIZED = "recognized"
        const val REJECTED = "rejected"
        const val LANDED = "landed"

        fun of(e: DetectorEvent): TraceEvent = when (e) {
            is DetectorEvent.Pop -> TraceEvent(e.timestampMs, POP)
            is DetectorEvent.Recognized -> TraceEvent(e.timestampMs, RECOGNIZED, trick = e.result.trick, value = e.result.confidence)
            is DetectorEvent.Rejected -> TraceEvent(e.timestampMs, REJECTED, reason = e.reason)
            is DetectorEvent.Landed -> TraceEvent(e.timestampMs, LANDED, trick = e.result.trick, landed = e.result.landed, value = e.result.quality)
        }
    }
}

data class SensorTrace(
    val header: TraceHeader,
    val frames: List<SensorFrame>,
    /** Detector events seen live while recording. */
    val recordedEvents: List<TraceEvent> = emptyList(),
    /** False if the writer did not record live events (then [recordedEvents] means nothing). */
    val eventsRecorded: Boolean = true,
) {
    val durationMs: Long
        get() = if (frames.size < 2) 0L else (frames.last().timestampNs - frames.first().timestampNs) / 1_000_000L

    val rateHz: Float
        get() {
            if (frames.size < 2) return 0f
            val ns = frames.last().timestampNs - frames.first().timestampNs
            return if (ns <= 0L) 0f else (frames.size - 1) * 1e9f / ns
        }
}

class TraceFormatException(message: String, val line: Int = 0) :
    IllegalArgumentException(if (line > 0) "línea $line: $message" else message)

/** Reader/writer of the CSV trace format (docs/TRACES.md). Locale-independent: always '.' decimals. */
object TraceFormat {
    const val MAGIC = "# skatemartin-trace v1"
    const val COLUMNS = "t_ns,gx,gy,gz,ax,ay,az,qw,qx,qy,qz"
    private const val MAGIC_PREFIX = "# skatemartin-trace"

    // Float.toString() is locale-independent and round-trips exactly through String.toFloat().
    private fun f(v: Float) = v.toString()
    private fun v3(v: Vec3) = "${f(v.x)},${f(v.y)},${f(v.z)}"
    private fun q4(q: Quat) = "${f(q.w)},${f(q.x)},${f(q.y)},${f(q.z)}"
    private fun clean(s: String) = s.replace('\n', ' ').replace('\r', ' ').trim()

    fun headerLines(h: TraceHeader): List<String> = buildList {
        add(MAGIC)
        add("# source=${clean(h.source)}")
        if (h.device.isNotBlank()) add("# device=${clean(h.device)}")
        if (h.created.isNotBlank()) add("# created=${clean(h.created)}")
        add("# label=${h.label?.name ?: ""}")
        add("# simulated=${h.simulated}")
        add("# stance=${h.stance.name}")
        add("# screenRotation=${h.screenRotation.degrees}")
        add("# invertFlip=${h.invertFlip}")
        add("# invertShove=${h.invertShove}")
        add("# sensitivity=${f(h.sensitivity)}")
        add("# difficulty=${f(h.difficulty)}")
        val c = h.calibration
        if (c == null) {
            add("# cal=none")
        } else {
            add("# cal.gyroBias=${v3(c.gyroBias)}")
            add("# cal.reference=${q4(c.referenceOrientation)}")
            add("# cal.gravity=${v3(c.gravityDevice)}")
            add("# cal.sampleRateHz=${f(c.sampleRateHz)}")
            add("# cal.gyroNoise=${f(c.gyroNoise)}")
            add("# cal.accelNoise=${f(c.accelNoise)}")
            add("# cal.tiltFromFlatDeg=${f(c.tiltFromFlatDeg)}")
            add("# cal.sampleCount=${c.sampleCount}")
            add("# cal.issues=${c.issues.joinToString(",") { it.name }}")
        }
        add("# filterStart=${h.filterStart?.let { q4(it) } ?: "none"}")
        add(COLUMNS)
    }

    fun frameLine(fr: SensorFrame): String {
        val r = fr.rotation
        return "${fr.timestampNs},${v3(fr.gyro)},${v3(fr.accel)}," + (if (r == null) ",,," else q4(r))
    }

    fun eventLine(e: TraceEvent): String =
        "# event,${e.timestampMs},${e.kind},${e.trick?.name ?: e.reason?.name ?: ""},${e.landed ?: ""}," +
            (e.value?.let { String.format(Locale.ROOT, "%.3f", it) } ?: "")

    fun endLine(frames: Int, events: Int) = "# end,frames=$frames,events=$events"

    fun write(trace: SensorTrace, out: Appendable) {
        for (l in headerLines(trace.header)) out.append(l).append('\n')
        for (fr in trace.frames) out.append(frameLine(fr)).append('\n')
        if (trace.eventsRecorded) {
            for (e in trace.recordedEvents) out.append(eventLine(e)).append('\n')
            out.append(endLine(trace.frames.size, trace.recordedEvents.size)).append('\n')
        }
    }

    fun toText(trace: SensorTrace): String = buildString { write(trace, this) }

    fun parse(text: String): SensorTrace = parse(text.lineSequence())

    fun parse(lines: Sequence<String>): SensorTrace {
        val kv = HashMap<String, String>()
        val frames = ArrayList<SensorFrame>()
        val events = ArrayList<TraceEvent>()
        var sawMagic = false
        var sawEnd = false
        var lastNs = Long.MIN_VALUE
        var n = 0
        for (raw in lines) {
            n++
            val line = (if (n == 1) raw.removePrefix("﻿") else raw).trim()
            if (line.isEmpty()) continue
            if (!sawMagic) {
                if (line == MAGIC) { sawMagic = true; continue }
                if (line.startsWith(MAGIC_PREFIX)) throw TraceFormatException("versión de traza no soportada: «$line»", n)
                throw TraceFormatException("no es una traza de Skate Martin (falta «$MAGIC» al principio)", n)
            }
            if (line.startsWith("#")) {
                val body = line.removePrefix("#").trim()
                when {
                    body.startsWith("event,") -> events += parseEvent(body, n)
                    body.startsWith("end") -> sawEnd = true
                    body.contains('=') -> {
                        val i = body.indexOf('=')
                        kv[body.substring(0, i).trim()] = body.substring(i + 1).trim()
                    }
                }
                continue
            }
            if (line.startsWith("t_ns")) continue
            val frame = parseFrame(line, n)
            if (frame.timestampNs < lastNs) throw TraceFormatException("el tiempo retrocede (${frame.timestampNs} < $lastNs)", n)
            lastNs = frame.timestampNs
            frames += frame
        }
        if (!sawMagic) throw TraceFormatException("traza vacía")
        return SensorTrace(parseHeader(kv), frames, events, eventsRecorded = sawEnd || events.isNotEmpty())
    }

    private fun num(s: String, what: String, line: Int): Float =
        s.trim().toFloatOrNull() ?: throw TraceFormatException("$what no numérico: «$s»", line)

    private fun parseFrame(line: String, n: Int): SensorFrame {
        val p = line.split(',')
        if (p.size != 7 && p.size != 11) throw TraceFormatException("se esperaban 7 u 11 columnas ($COLUMNS) y hay ${p.size}", n)
        val t = p[0].trim().toLongOrNull() ?: throw TraceFormatException("t_ns no es un entero: «${p[0]}»", n)
        val g = Vec3(num(p[1], "gx", n), num(p[2], "gy", n), num(p[3], "gz", n))
        val a = Vec3(num(p[4], "ax", n), num(p[5], "ay", n), num(p[6], "az", n))
        var q: Quat? = null
        if (p.size == 11) {
            val qs = p.subList(7, 11).map { it.trim() }
            if (qs.all { it.isNotEmpty() }) {
                q = Quat(num(qs[0], "qw", n), num(qs[1], "qx", n), num(qs[2], "qy", n), num(qs[3], "qz", n))
            } else if (qs.any { it.isNotEmpty() }) {
                throw TraceFormatException("cuaternión incompleto (qw,qx,qy,qz: o los cuatro o ninguno)", n)
            }
        }
        return SensorFrame(t, g, a, q)
    }

    private fun parseEvent(body: String, n: Int): TraceEvent {
        val p = body.split(',')
        if (p.size < 3) throw TraceFormatException("evento incompleto: «$body»", n)
        val t = p[1].trim().toLongOrNull() ?: throw TraceFormatException("tiempo de evento no válido: «${p[1]}»", n)
        val kind = p[2].trim()
        val subject = p.getOrNull(3)?.trim().orEmpty()
        val trick = if (kind == TraceEvent.RECOGNIZED || kind == TraceEvent.LANDED) TrickId.entries.firstOrNull { it.name == subject } else null
        val reason = if (kind == TraceEvent.REJECTED) RejectReason.entries.firstOrNull { it.name == subject } else null
        val landed = p.getOrNull(4)?.trim()?.toBooleanStrictOrNull()
        val value = p.getOrNull(5)?.trim()?.toFloatOrNull()
        return TraceEvent(t, kind, trick, reason, landed, value)
    }

    private fun vec(s: String?, def: Vec3): Vec3 {
        val p = s?.split(',')?.mapNotNull { it.trim().toFloatOrNull() } ?: return def
        return if (p.size == 3) Vec3(p[0], p[1], p[2]) else def
    }

    private fun quat(s: String?): Quat? {
        val p = s?.split(',')?.mapNotNull { it.trim().toFloatOrNull() } ?: return null
        return if (p.size == 4) Quat(p[0], p[1], p[2], p[3]) else null
    }

    private fun parseHeader(kv: Map<String, String>): TraceHeader {
        val n = CalibrationResult.NEUTRAL
        val cal = if (kv.keys.none { it.startsWith("cal.") }) null else CalibrationResult(
            gyroBias = vec(kv["cal.gyroBias"], n.gyroBias),
            referenceOrientation = quat(kv["cal.reference"]) ?: n.referenceOrientation,
            gravityDevice = vec(kv["cal.gravity"], n.gravityDevice),
            sampleRateHz = kv["cal.sampleRateHz"]?.toFloatOrNull() ?: n.sampleRateHz,
            gyroNoise = kv["cal.gyroNoise"]?.toFloatOrNull() ?: n.gyroNoise,
            accelNoise = kv["cal.accelNoise"]?.toFloatOrNull() ?: n.accelNoise,
            tiltFromFlatDeg = kv["cal.tiltFromFlatDeg"]?.toFloatOrNull() ?: n.tiltFromFlatDeg,
            sampleCount = kv["cal.sampleCount"]?.toIntOrNull() ?: n.sampleCount,
            issues = kv["cal.issues"].orEmpty().split(',').mapNotNull { s -> CalibrationIssue.entries.firstOrNull { it.name == s.trim() } },
        )
        return TraceHeader(
            source = kv["source"].orEmpty(),
            device = kv["device"].orEmpty(),
            created = kv["created"].orEmpty(),
            label = kv["label"]?.let { l -> TrickId.entries.firstOrNull { it.name == l } },
            simulated = kv["simulated"]?.toBooleanStrictOrNull() ?: false,
            stance = kv["stance"]?.let { s -> Stance.entries.firstOrNull { it.name == s } } ?: Stance.REGULAR,
            screenRotation = kv["screenRotation"]?.toIntOrNull()?.let { ScreenRotation.fromDegrees(it) } ?: ScreenRotation.ROT_90,
            invertFlip = kv["invertFlip"]?.toBooleanStrictOrNull() ?: false,
            invertShove = kv["invertShove"]?.toBooleanStrictOrNull() ?: false,
            sensitivity = kv["sensitivity"]?.toFloatOrNull() ?: 1f,
            difficulty = kv["difficulty"]?.toFloatOrNull() ?: 1f,
            calibration = cal,
            filterStart = quat(kv["filterStart"]),
        )
    }
}

/** Result of replaying one trace through the engine. */
data class ReplayReport(val trace: SensorTrace, val events: List<TraceEvent>) {
    val recognized: List<TrickId> get() = events.filter { it.kind == TraceEvent.RECOGNIZED }.mapNotNull { it.trick }
    val landed: Int get() = events.count { it.kind == TraceEvent.LANDED && it.landed == true }

    /** Attempts that ended as a bail (failed landing, low confidence, free fall). */
    val bails: Int
        get() = events.count {
            (it.kind == TraceEvent.LANDED && it.landed == false) || (it.kind == TraceEvent.REJECTED && it.reason?.isBail == true)
        }

    /** Windows discarded without penalty (too short/long, shake, weak), by reason. */
    val discarded: Map<RejectReason, Int>
        get() = events.filter { it.kind == TraceEvent.REJECTED && it.reason?.isBail == false }
            .groupingBy { it.reason!! }.eachCount()

    /** Labeled traces: how many attempts were recognized as the intended trick. */
    val labelHits: Int get() = trace.header.label?.let { l -> recognized.count { it == l } } ?: 0

    /** Labeled traces: every recognized trick plus every low-confidence rejection counts as an attempt. */
    val attempts: Int
        get() = recognized.size + events.count { it.kind == TraceEvent.REJECTED && it.reason == RejectReason.LOW_CONFIDENCE }

    /** null = the writer did not record live events; true = the replay took exactly the phone's decisions. */
    val matchesRecording: Boolean?
        get() = if (!trace.eventsRecorded) null else trace.recordedEvents.map { it.key } == events.map { it.key }
}

object TraceReplay {
    /**
     * Replays [trace] on a fresh engine with the recording's settings and calibration.
     * [detector] / [difficulty] let a replay try other thresholds on the same real data;
     * [onFrame] sees the engine after every frame (orientation, snapshot...).
     */
    fun replay(
        trace: SensorTrace,
        detector: DetectorConfig = DetectorConfig(),
        difficulty: Float = trace.header.difficulty,
        onFrame: ((SkateEngine) -> Unit)? = null,
    ): ReplayReport {
        val engine = SkateEngine(trace.header.engineSettings(detector, difficulty))
        engine.restoreTraceStart(trace.header.calibration, trace.header.filterStart)
        val events = ArrayList<TraceEvent>()
        for (fr in trace.frames) {
            for (e in engine.process(fr, trace.header.simulated).events) events += TraceEvent.of(e)
            onFrame?.invoke(engine)
        }
        return ReplayReport(trace, events)
    }
}
