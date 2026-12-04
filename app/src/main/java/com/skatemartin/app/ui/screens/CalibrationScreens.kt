package com.skatemartin.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.game.GameMode
import com.skatemartin.app.game.HudMessage
import com.skatemartin.app.render.BoardView
import com.skatemartin.app.render.CameraMode
import com.skatemartin.app.ui.components.InfoRow
import com.skatemartin.app.ui.components.ProgressBar
import com.skatemartin.app.ui.components.ScreenScaffold
import com.skatemartin.app.ui.components.SectionTitle
import com.skatemartin.app.ui.components.SkateButton
import com.skatemartin.app.ui.components.TagChip
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.calibration.CalibrationResult
import com.skatemartin.engine.detection.DetectorState
import com.skatemartin.engine.detection.TrickId
import java.io.File
import kotlin.math.abs

private enum class CalStep { INTRO, CAPTURE, RESULT }

@Composable
fun CalibrationScreen(vm: AppViewModel, onBack: () -> Unit, onContinue: () -> Unit, onTest: () -> Unit) {
    val c = Skate.colors
    val cal by vm.game.calibration.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var step by remember { mutableStateOf(CalStep.INTRO) }
    var sawCapturing by remember { mutableStateOf(false) }
    val avail = vm.sensorAvailability
    val sessionActive = vm.game.state.collectAsStateWithLifecycle().value.running

    LaunchedEffect(cal, step) {
        if (step == CalStep.CAPTURE) {
            if (cal.capturing) sawCapturing = true
            if (sawCapturing && !cal.capturing && cal.result != null) step = CalStep.RESULT
        }
    }

    fun start() {
        sawCapturing = false
        step = CalStep.CAPTURE
        vm.game.startCalibration { r -> vm.onCalibrated(r) }
    }

    ScreenScaffold("Calibración", onBack) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                when (step) {
                    CalStep.INTRO -> {
                        Text("1 · POSTURA CÓMODA", style = MaterialTheme.typography.labelMedium, color = c.accent)
                        Text(
                            "Siéntate o ponte de pie, sujeta el móvil con las dos manos en horizontal, en plano y con la pantalla hacia arriba, " +
                                "a la altura del pecho. Esa será tu posición de referencia: los trucos se miden respecto a ella.",
                            style = MaterialTheme.typography.bodyLarge, color = c.text,
                        )
                        SectionTitle("2 · Comprobación de sensores")
                        SensorCheck("Giroscopio", avail.gyroscope, avail.gyroName ?: "no disponible")
                        SensorCheck("Acelerómetro", avail.accelerometer, if (avail.accelerometer) "disponible" else "no disponible")
                        SensorCheck("Vector de rotación (fusión)", avail.gameRotationVector, if (avail.gameRotationVector) "se usará para la orientación" else "se usará el filtro propio")
                        if (avail.gyroMaxRateHz > 0) InfoRow("Frecuencia máxima del giroscopio", "${avail.gyroMaxRateHz.toInt()} Hz")
                        InfoRow("Postura", settings.stance.labelEs)
                        Spacer(Modifier.height(12.dp))
                        if (!avail.canPlayWithSensors) {
                            Text(
                                "Este dispositivo no tiene los sensores necesarios. Puedes jugar en modo simulación (los trucos se generan con botones y se marcan como SIMULADO).",
                                style = MaterialTheme.typography.bodyMedium, color = c.warn,
                            )
                        } else {
                            Text(
                                "Omitir usa valores por defecto (sin corrección de deriva): el reconocimiento será menos preciso.",
                                style = MaterialTheme.typography.bodySmall, color = c.muted,
                            )
                        }
                    }
                    CalStep.CAPTURE -> {
                        Text("MANTÉN EL MÓVIL QUIETO", style = MaterialTheme.typography.displaySmall, color = c.text)
                        Spacer(Modifier.height(8.dp))
                        Text("Capturando referencia, deriva del giroscopio y ruido de los sensores…", style = MaterialTheme.typography.bodyLarge, color = c.muted)
                        Spacer(Modifier.height(16.dp))
                        Text("ESTABILIDAD", style = MaterialTheme.typography.labelMedium, color = c.muted)
                        ProgressBar(cal.stillness, color = if (cal.stillness > 0.6f) c.good else c.warn, height = 12.dp)
                    }
                    CalStep.RESULT -> {
                        val r = cal.result ?: CalibrationResult.NEUTRAL
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (r.ok) Icons.Filled.CheckCircle else Icons.Filled.Close, null, tint = if (r.ok) c.good else c.bad, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (r.ok) "CALIBRADO" else "NO SE PUDO CALIBRAR", style = MaterialTheme.typography.displaySmall, color = c.text)
                        }
                        Spacer(Modifier.height(8.dp))
                        r.issues.forEach { issue ->
                            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Warning, null, tint = if (issue.blocking) c.bad else c.warn, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(issue.messageEs, style = MaterialTheme.typography.bodyMedium, color = c.text)
                            }
                        }
                        SectionTitle("Medidas")
                        InfoRow("Frecuencia real", "${r.sampleRateHz.toInt()} Hz")
                        InfoRow("Muestras", "${r.sampleCount}")
                        InfoRow("Ruido giroscopio", "%.3f rad/s".format(r.gyroNoise))
                        InfoRow("Ruido acelerómetro", "%.2f m/s²".format(r.accelNoise))
                        InfoRow("Deriva corregida", "%.3f rad/s".format(r.gyroBias.length()))
                        InfoRow("Inclinación respecto a plano", "${abs(r.tiltFromFlatDeg).toInt()}°")
                    }
                }
            }
            Spacer(Modifier.width(24.dp))
            // Right pane: progress ring + the step's actions, always visible (the left column may scroll).
            BoxWithConstraints(Modifier.weight(0.8f).fillMaxHeight()) {
            val paneHeight = maxHeight
            Column(
                // Centred when it fits, scrollable on very short screens.
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = paneHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CaptureRing(progress = if (step == CalStep.CAPTURE) cal.progress else if (step == CalStep.RESULT) 1f else 0f, ok = step != CalStep.RESULT || cal.result?.ok == true)
                Spacer(Modifier.height(14.dp))
                val full = Modifier.fillMaxWidth()
                when (step) {
                    CalStep.INTRO -> if (!avail.canPlayWithSensors) {
                        SkateButton("Usar modo simulación", {
                            vm.updateSettings { it.copy(simulation = true) }
                            vm.game.useNeutralCalibration()
                            onContinue()
                        }, modifier = full)
                    } else {
                        SkateButton("Capturar referencia", { start() }, modifier = full)
                        Spacer(Modifier.height(8.dp))
                        SkateButton("Omitir", { vm.game.useNeutralCalibration(); onContinue() }, primary = false, modifier = full)
                    }
                    CalStep.CAPTURE -> Unit
                    CalStep.RESULT -> {
                        val r = cal.result ?: CalibrationResult.NEUTRAL
                        SkateButton("Continuar", onContinue, enabled = r.ok, modifier = full)
                        Spacer(Modifier.height(8.dp))
                        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SkateButton("Repetir", { start() }, primary = false, modifier = Modifier.weight(1f))
                            if (!sessionActive && r.ok) SkateButton("Probar sensores", onTest, primary = false, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun SensorCheck(name: String, ok: Boolean, detail: String) {
    val c = Skate.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Close, null, tint = if (ok) c.good else c.bad, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(name, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
        Text(detail, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

@Composable
private fun CaptureRing(progress: Float, ok: Boolean) {
    val c = Skate.colors
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(170.dp)) {
            val stroke = 18f
            drawArc(c.surface2, 0f, 360f, false, Offset(stroke, stroke), Size(size.width - 2 * stroke, size.height - 2 * stroke), style = Stroke(stroke))
            drawArc(if (ok) c.accent else c.bad, -90f, 360f * progress, false, Offset(stroke, stroke), Size(size.width - 2 * stroke, size.height - 2 * stroke), style = Stroke(stroke, cap = StrokeCap.Round))
            // Phone silhouette (flat, landscape) in the middle.
            val w = size.width * 0.46f; val h = w * 0.5f
            drawRoundRect(c.text, Offset((size.width - w) / 2, (size.height - h) / 2), Size(w, h), androidx.compose.ui.geometry.CornerRadius(14f, 14f), style = Stroke(5f))
        }
        Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.headlineSmall, color = c.text, modifier = Modifier.padding(top = 86.dp))
    }
}

/** Live sensor/detector visualisation: verifies calibration and the recognition pipeline without scoring. */
@Composable
fun SensorTestScreen(vm: AppViewModel, onBack: () -> Unit, onRecalibrate: () -> Unit) {
    val c = Skate.colors
    val st by vm.game.state.collectAsStateWithLifecycle()
    val loadout by vm.loadout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    // Sensors run only while this screen is resumed: leaving the app (or starting to navigate away)
    // stops them, so they never keep sampling at 200 Hz in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> vm.game.startMonitor()
                Lifecycle.Event.ON_PAUSE -> vm.game.stopMonitor()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            vm.game.stopMonitor()
        }
    }
    var log by remember { mutableStateOf(listOf<HudMessage>()) }
    LaunchedEffect(st.message?.id) { st.message?.let { m -> log = (listOf(m) + log).take(6) } }
    val rec by vm.game.recorder.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var shareError by remember { mutableStateOf<String?>(null) }

    ScreenScaffold("Prueba de sensores", onBack, actions = {
        SkateButton(
            if (rec.recording) "Parar y guardar" else "Grabar traza",
            { if (rec.recording) vm.game.stopRecording() else vm.game.startRecording() },
            modifier = Modifier.testTag("rec-toggle"), primary = rec.recording, compact = true,
            enabled = rec.recording || (st.running && st.mode == GameMode.MONITOR),
        )
        Spacer(Modifier.width(8.dp))
        SkateButton("Recalibrar", onRecalibrate, primary = false, compact = true)
    }) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1.1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))) {
                BoardView(vm.game::pose, loadout, settings.stance, Modifier.fillMaxSize(), CameraMode.GAME)
                Column(Modifier.align(Alignment.TopStart).padding(10.dp)) {
                    TagChip(detectorLabel(st.detectorState), detectorColor(st.detectorState))
                    if (st.simulation) { Spacer(Modifier.height(4.dp)); TagChip("SIMULACIÓN", c.warn) }
                    if (rec.recording) { Spacer(Modifier.height(4.dp)); TagChip("● GRABANDO ${rec.elapsedMs / 1000} s", c.bad) }
                }
                if (st.simulation && st.mode == GameMode.MONITOR) {
                    LazyRow(Modifier.align(Alignment.BottomCenter).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TrickId.entries) { t ->
                            SkateButton(
                                t.displayName, { vm.game.simulateTrick(t) }, modifier = Modifier.testTag("sim-${t.name}"),
                                compact = true, primary = false, enabled = !st.simulating,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                SectionTitle("Grabación de trazas")
                Text(
                    "Guarda los datos crudos de los sensores (CSV) para medir y ajustar el reconocimiento en un " +
                        "ordenador. Elige el truco que vas a repetir y pulsa GRABAR TRAZA.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                LazyRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        SkateButton(
                            "Libre", { vm.game.setRecordingLabel(null) }, modifier = Modifier.testTag("rec-label-none"),
                            primary = rec.label == null, enabled = !rec.recording, compact = true,
                        )
                    }
                    items(TrickId.entries) { t ->
                        SkateButton(
                            t.displayName, { vm.game.setRecordingLabel(t) }, modifier = Modifier.testTag("rec-label-${t.name}"),
                            primary = rec.label == t, enabled = !rec.recording, compact = true,
                        )
                    }
                }
                if (rec.recording) {
                    InfoRow(
                        "Grabando: ${rec.label?.displayName ?: "libre"}",
                        "${rec.elapsedMs / 1000} s · ${rec.frames} muestras · ${rec.tricks} ${if (rec.tricks == 1) "truco" else "trucos"}",
                        valueColor = c.bad,
                    )
                }
                rec.savedPath?.let { path ->
                    InfoRow("Última traza", File(path).name)
                    rec.savedSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted) }
                    Spacer(Modifier.height(4.dp))
                    SkateButton(
                        "Compartir traza",
                        {
                            shareError = runCatching {
                                context.startActivity(Intent.createChooser(vm.traceShareIntent(path), "Compartir traza de sensores"))
                            }.exceptionOrNull()?.let { "No se pudo compartir: ${it.message}" }
                        },
                        modifier = Modifier.testTag("rec-share"), primary = false, compact = true,
                    )
                }
                (rec.error ?: shareError)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.warn) }
                SectionTitle("Ventana del detector (°)")
                AxisBar("Flip (eje largo)", st.liveAnglesDeg.getOrElse(0) { 0f }, 180f)
                AxisBar("Shove (giro en plano)", st.liveAnglesDeg.getOrElse(1) { 0f }, 180f)
                AxisBar("Pitch (punta/cola)", st.liveAnglesDeg.getOrElse(2) { 0f }, 90f)
                SectionTitle("Orientación relativa a la calibración")
                InfoRow("Inclinación derecha", "%.0f°".format(st.snapshot.tiltRightDeg))
                InfoRow("Inclinación adelante", "%.0f°".format(st.snapshot.tiltForwardDeg))
                InfoRow("Giro (yaw)", "%.0f°".format(st.snapshot.yawDeg))
                InfoRow("Velocidad angular", "%.1f rad/s".format(st.snapshot.angularSpeed))
                InfoRow("Ruido / temblor", "%.3f rad/s".format(st.snapshot.noiseLevel))
                InfoRow("Frecuencia", if (st.sampleRateHz > 0) "${st.sampleRateHz.toInt()} Hz" else "—")
                Text(
                    st.snapshot.primitives.joinToString(" · ") { it.labelEs }.ifEmpty { "—" },
                    style = MaterialTheme.typography.bodySmall, color = c.accent, modifier = Modifier.padding(vertical = 4.dp),
                )
                SectionTitle("Último reconocimiento")
                val f = st.lastFeatures
                InfoRow("Truco", st.lastRecognized ?: "—")
                if (f != null) {
                    InfoRow("Excursión flip / shove / pitch", "%.0f° / %.0f° / %.0f°".format(f.flip.excursionDeg, f.shove.excursionDeg, f.pitch.excursionDeg))
                    InfoRow("Duración", "${f.durationMs.toInt()} ms")
                }
                SectionTitle("Eventos")
                log.forEach { m -> Text("• ${m.text}", style = MaterialTheme.typography.bodySmall, color = c.text) }
                if (log.isEmpty()) Text("Haz un truco con giros cortos de muñeca y vuelve a plano.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
    }
}

@Composable
private fun AxisBar(label: String, valueDeg: Float, maxDeg: Float) {
    val c = Skate.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.weight(1f))
            Text("%.0f°".format(valueDeg), style = MaterialTheme.typography.labelLarge, color = c.text)
        }
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            drawRect(c.surface2)
            val mid = size.width / 2
            val w = (valueDeg / maxDeg).coerceIn(-1f, 1f) * mid
            drawRect(if (w >= 0) c.accent else c.accent2, topLeft = Offset(if (w >= 0) mid else mid + w, 0f), size = Size(abs(w), size.height))
            drawRect(Color.White.copy(alpha = 0.5f), topLeft = Offset(mid - 1f, 0f), size = Size(2f, size.height))
        }
    }
}

fun detectorLabel(s: DetectorState) = when (s) {
    DetectorState.ARMED -> "Listo"
    DetectorState.ACTIVE -> "Movimiento"
    DetectorState.LANDING -> "Aterrizaje"
    DetectorState.COOLDOWN -> "Recuperando"
}

@Composable
fun detectorColor(s: DetectorState): Color {
    val c = Skate.colors
    return when (s) {
        DetectorState.ARMED -> c.good
        DetectorState.ACTIVE -> c.accent
        DetectorState.LANDING -> c.accent2
        DetectorState.COOLDOWN -> c.muted
    }
}
