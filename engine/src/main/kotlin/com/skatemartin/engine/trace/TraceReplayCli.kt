package com.skatemartin.engine.trace

import com.skatemartin.engine.EngineSettings
import com.skatemartin.engine.SkateEngine
import com.skatemartin.engine.calibration.CalibrationResult
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.detection.DetectorConfig
import com.skatemartin.engine.detection.RejectReason
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.sim.MotionSimulator
import java.io.File
import java.util.Locale
import kotlin.system.exitProcess

/*
 * Command-line replay of sensor traces (docs/TRACES.md):
 *
 *   ./gradlew :engine:replayTraces -Ptraces=carpeta_o_fichero.csv
 *   ./gradlew :engine:replayTraces -Ptraces=trazas/ -Pdetector=flipMinDeg=50,startRate=3.5 -Pdifficulty=0.9
 *   ./gradlew :engine:replayTraces -PwriteSample=docs/traces/ejemplo-simulado.csv
 *
 * For each trace it prints what the engine recognizes, landings, bails, discarded windows, the hit
 * rate for the intended trick (labeled traces) and whether the replay took exactly the decisions the
 * recording engine took (phone or browser). With -Pdetector / -Pdifficulty it shows how other
 * thresholds would behave on the same real data.
 */

private val ES: Locale = Locale.forLanguageTag("es-ES")

fun main(args: Array<String>) {
    var detector = DetectorConfig()
    var difficulty: Float? = null
    var sample: String? = null
    val paths = ArrayList<String>()
    var i = 0
    try {
        while (i < args.size) {
            when (val a = args[i]) {
                "--detector" -> detector = detectorWith(args.getOrNull(++i) ?: error("falta el valor de --detector"))
                "--difficulty" -> difficulty = args.getOrNull(++i)?.toFloatOrNull() ?: error("--difficulty necesita un número")
                "--write-sample" -> sample = args.getOrNull(++i) ?: error("falta la ruta de --write-sample")
                "-h", "--help" -> { println(USAGE); return }
                else -> paths += a
            }
            i++
        }
    } catch (e: IllegalArgumentException) {
        System.err.println(e.message); System.err.println(USAGE); exitProcess(2)
    } catch (e: IllegalStateException) {
        System.err.println(e.message); System.err.println(USAGE); exitProcess(2)
    }

    sample?.let { path ->
        val f = File(path)
        f.absoluteFile.parentFile?.mkdirs()
        f.writeText(TraceFormat.toText(TraceSamples.simulatedSample()))
        println("Traza de ejemplo SIMULADA escrita en ${f.path}")
        if (paths.isEmpty()) return
    }

    val files = paths.flatMap { p ->
        val f = File(p)
        when {
            f.isDirectory -> f.walk().maxDepth(3).filter { it.isFile && it.extension.equals("csv", true) }.sortedBy { it.path }.toList()
            f.isFile -> listOf(f)
            else -> { System.err.println("No existe: $p"); emptyList() }
        }
    }
    if (files.isEmpty()) {
        System.err.println("No hay trazas que reproducir.\n$USAGE"); exitProcess(2)
    }
    var errors = 0
    val reports = ArrayList<ReplayReport>()
    for (f in files) {
        try {
            val trace = TraceFormat.parse(f.readText())
            val r = TraceReplay.replay(trace, detector, difficulty ?: trace.header.difficulty)
            reports += r
            print(describe(f.path, r))
        } catch (e: TraceFormatException) {
            errors++
            println("== ${f.path} ==\nERROR: ${e.message}\n")
        }
    }
    if (reports.size > 1) print(summary(reports))
    if (errors > 0) exitProcess(1)
}

private const val USAGE = """Uso: replayTraces <traza.csv | carpeta>... [--detector clave=valor,...] [--difficulty x] [--write-sample ruta.csv]
  --detector    cambia umbrales de DetectorConfig, p. ej. flipMinDeg=50,startRate=3.5
  --difficulty  escala de los umbrales de ángulo (por defecto, la de la grabación)
Con Gradle: ./gradlew :engine:replayTraces -Ptraces=ruta [-Pdetector=...] [-Pdifficulty=...] [-PwriteSample=ruta]
            (sin -Ptraces reproduce las trazas de ejemplo de docs/traces)"""

private fun pct(a: Int, b: Int) = if (b == 0) "—" else String.format(ES, "%.0f %%", 100.0 * a / b)

private fun names(list: List<TrickId>) = list.joinToString(", ") { it.displayName }.ifEmpty { "ninguno" }

private fun counts(m: Map<*, Int>, label: (Any?) -> String) =
    m.entries.sortedByDescending { it.value }.joinToString(", ") { "${label(it.key)}×${it.value}" }

fun describe(name: String, r: ReplayReport): String = buildString {
    val h = r.trace.header
    append("== ").append(name).append(" ==\n")
    append("origen ${h.source.ifEmpty { "?" }}").append(if (h.device.isNotBlank()) " · ${h.device}" else "")
    append(if (h.simulated) " · SIMULADO (no es reconocimiento real)" else " · sensores reales")
    append(" · etiqueta ${h.label?.displayName ?: "ninguna"}\n")
    append(String.format(ES, "%d muestras · %.1f s · %.0f Hz · postura %s · rotación %d° · calibración %s\n",
        r.trace.frames.size, r.trace.durationMs / 1000.0, r.trace.rateHz, h.stance.labelEs, h.screenRotation.degrees,
        if (h.calibration == null) "ninguna" else "sí"))
    append("reconocidos (${r.recognized.size}): ${names(r.recognized)}\n")
    append("aterrizados ${r.landed} · bails ${r.bails} · descartados: ${counts(r.discarded) { (it as RejectReason).name }.ifEmpty { "ninguno" }}\n")
    h.label?.let { l ->
        val confused = r.recognized.filter { it != l }.groupingBy { it }.eachCount()
        append("etiqueta ${l.displayName}: ${r.labelHits} de ${r.attempts} intentos reconocidos como ${l.displayName} (${pct(r.labelHits, r.attempts)})")
        if (confused.isNotEmpty()) append(" · confundido con: ${counts(confused) { (it as TrickId).displayName }}")
        append('\n')
    }
    append("decisiones al grabar vs reproducción: ")
    append(
        when (r.matchesRecording) {
            null -> "el fichero no trae los eventos de la grabación"
            true -> "idénticas (${r.trace.recordedEvents.size} eventos)"
            false -> {
                val phone = r.trace.recordedEvents.filter { it.kind == TraceEvent.RECOGNIZED }.mapNotNull { it.trick }
                "DISTINTAS · al grabar: ${names(phone)} · ahora: ${names(r.recognized)}"
            }
        },
    )
    append("\n\n")
}

/** Totals per intended trick over all labeled traces (hit rate and confusions). */
fun summary(reports: List<ReplayReport>): String = buildString {
    append("== RESUMEN (${reports.size} trazas) ==\n")
    val byLabel = reports.filter { it.trace.header.label != null }.groupBy { it.trace.header.label!! }
    for ((label, rs) in byLabel.entries.sortedBy { it.key.ordinal }) {
        val hits = rs.sumOf { it.labelHits }
        val attempts = rs.sumOf { it.attempts }
        val confused = rs.flatMap { r -> r.recognized.filter { it != label } }.groupingBy { it }.eachCount()
        val discarded = rs.flatMap { r -> r.discarded.entries.flatMap { e -> List(e.value) { e.key } } }.groupingBy { it }.eachCount()
        append("${label.displayName}: $hits de $attempts (${pct(hits, attempts)})")
        if (confused.isNotEmpty()) append(" · confundido con: ${counts(confused) { (it as TrickId).displayName }}")
        if (discarded.isNotEmpty()) append(" · descartados: ${counts(discarded) { (it as RejectReason).name }}")
        append('\n')
    }
    val unlabeled = reports.count { it.trace.header.label == null }
    if (unlabeled > 0) append("sin etiqueta: $unlabeled trazas, ${reports.filter { it.trace.header.label == null }.sumOf { it.recognized.size }} trucos reconocidos\n")
    val differ = reports.count { it.matchesRecording == false }
    if (differ > 0) append("$differ trazas con decisiones distintas a las de la grabación (umbrales cambiados, otra versión del motor o traza de otro motor: web ↔ JVM)\n")
}

/** Applies "key=value,key=value" overrides to [base] (field names of [DetectorConfig]). */
fun detectorWith(spec: String, base: DetectorConfig = DetectorConfig()): DetectorConfig {
    var c = base
    for (part in spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
        val kv = part.split('=', limit = 2)
        require(kv.size == 2) { "se esperaba clave=valor en «$part»" }
        val k = kv[0].trim()
        val v = kv[1].trim().toFloatOrNull() ?: throw IllegalArgumentException("valor no numérico para $k: «${kv[1]}»")
        c = when (k) {
            "startRate" -> c.copy(startRate = v)
            "quietRate" -> c.copy(quietRate = v)
            "quietTimeMs" -> c.copy(quietTimeMs = v)
            "minDurationMs" -> c.copy(minDurationMs = v)
            "maxDurationMs" -> c.copy(maxDurationMs = v)
            "flipMinDeg" -> c.copy(flipMinDeg = v)
            "flipPeakRate" -> c.copy(flipPeakRate = v)
            "doubleFlipDeg" -> c.copy(doubleFlipDeg = v)
            "shoveMinDeg" -> c.copy(shoveMinDeg = v)
            "shovePeakRate" -> c.copy(shovePeakRate = v)
            "shove360Deg" -> c.copy(shove360Deg = v)
            "popMinDeg" -> c.copy(popMinDeg = v)
            "popPeakRate" -> c.copy(popPeakRate = v)
            "impossibleMinDeg" -> c.copy(impossibleMinDeg = v)
            "impossiblePeakRate" -> c.copy(impossiblePeakRate = v)
            "impossibleDominance" -> c.copy(impossibleDominance = v)
            "shakeSignChanges" -> c.copy(shakeSignChanges = v.toInt())
            "signChangeRate" -> c.copy(signChangeRate = v)
            "peakPassedRatio" -> c.copy(peakPassedRatio = v)
            "peakPassedMs" -> c.copy(peakPassedMs = v)
            "refractoryMs" -> c.copy(refractoryMs = v)
            "rearmQuietMs" -> c.copy(rearmQuietMs = v)
            "landingQuietMs" -> c.copy(landingQuietMs = v)
            "landingMaxMs" -> c.copy(landingMaxMs = v)
            "minConfidence" -> c.copy(minConfidence = v)
            "freeFallAccel" -> c.copy(freeFallAccel = v)
            "freeFallMs" -> c.copy(freeFallMs = v)
            else -> throw IllegalArgumentException("parámetro de detector desconocido: «$k» (ver DetectorConfig)")
        }
    }
    return c
}

/** Deterministic SIMULATED sample trace (docs/traces/ejemplo-simulado.csv). Never real sensor data. */
object TraceSamples {
    val SAMPLE_TRICKS = listOf(TrickId.KICKFLIP, TrickId.HEELFLIP, TrickId.SHUVIT, TrickId.VARIAL_KICKFLIP)

    fun simulatedSample(): SensorTrace {
        val engine = SkateEngine(EngineSettings())
        engine.applyCalibration(CalibrationResult.NEUTRAL)
        val start = engine.beginTrace()
        val sim = MotionSimulator(2026)
        val frames = ArrayList<SensorFrame>()
        var t = 1_000_000_000L
        for (trick in SAMPLE_TRICKS) {
            val g = sim.generate(trick, engine.mapper, startNs = t, sampleRateHz = 100f, leadInMs = 300f, tailMs = 600f)
            frames += g
            t = g.last().timestampNs + 10_000_000L
        }
        val events = frames.flatMap { f -> engine.process(f, simulated = true).events.map { TraceEvent.of(it) } }
        val header = TraceHeader.of(engine.settings, "jvm-sim", CalibrationResult.NEUTRAL, start, simulated = true)
        return SensorTrace(header, frames, events)
    }
}
