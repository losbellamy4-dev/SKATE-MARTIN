package com.skatemartin.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.game.GameMode
import com.skatemartin.app.game.GameUiState
import com.skatemartin.app.game.HudMessage
import com.skatemartin.app.render.BoardView
import com.skatemartin.app.render.CameraMode
import com.skatemartin.app.ui.components.LetterRow
import com.skatemartin.app.ui.components.ProgressBar
import com.skatemartin.app.ui.components.SkateButton
import com.skatemartin.app.ui.components.TagChip
import com.skatemartin.app.ui.theme.Condensed
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.SkatePhase
import kotlinx.coroutines.delay

@Composable
fun GameScreen(vm: AppViewModel, onFinished: () -> Unit, onExit: () -> Unit, onRecalibrate: () -> Unit) {
    val c = Skate.colors
    val st by vm.game.state.collectAsStateWithLifecycle()
    val loadout by vm.loadout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var sawRunning by rememberSaveable { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }

    // Start once; when coming back from a mid-session recalibration the session is still alive.
    LaunchedEffect(Unit) { if (!vm.game.state.value.running) vm.startPendingSession() }
    LaunchedEffect(st.running) { if (st.running) sawRunning = true }
    LaunchedEffect(st.finished, sawRunning) { if (st.finished && sawRunning && !exiting) onFinished() }

    // Keep the screen on and lock the current landscape orientation while playing.
    val view = LocalView.current
    val activity = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        onDispose {
            view.keepScreenOn = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }
    // Pause (and release the sensors) when the app goes to background.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) vm.game.pause() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    BackHandler(enabled = st.running) { if (st.paused) vm.game.resume() else vm.game.pause() }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        BoardView(vm.game::pose, loadout, settings.stance, Modifier.fillMaxSize(), CameraMode.GAME)

        // ---------- Top HUD
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("%,d".format(st.score).replace(',', '.'), fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 46.sp, color = c.text, lineHeight = 46.sp)
                if (st.comboCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("COMBO ${st.comboCount}", style = MaterialTheme.typography.labelLarge, color = c.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("x${"%.2f".format(st.comboMultiplier)}", style = MaterialTheme.typography.titleLarge, color = c.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("+${st.comboPoints}", style = MaterialTheme.typography.labelLarge, color = c.muted)
                    }
                    ProgressBar(st.comboTimeLeft, Modifier.width(200.dp), height = 5.dp)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(st.mode.labelEs.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.muted)
                st.timeLeftMs?.let { ms ->
                    val s = (ms + 999) / 1000
                    Text("%d:%02d".format(s / 60, s % 60), fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 34.sp, color = if (s <= 10) c.bad else c.text)
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (st.simulation) TagChip("Simulación", c.warn)
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { vm.game.pause() }, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.surface.copy(alpha = 0.8f))) {
                    Icon(Icons.Filled.Menu, contentDescription = "Pausa", tint = c.text)
                }
            }
        }

        // ---------- Trick popup + messages (centre)
        Column(Modifier.align(Alignment.Center).padding(bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TrickPopupView(st)
            Spacer(Modifier.height(8.dp))
            HudMessageView(st.message)
        }

        // ---------- Mode panels (bottom)
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            when (st.mode) {
                GameMode.TRAINING -> TrainingPanel(st) { vm.game.setTrainingTarget(it) }
                GameMode.CHALLENGE -> ChallengePanel(st)
                GameMode.SKATE -> SkatePanel(st)
                else -> Unit
            }
            if (st.simulation && !st.skateWaiting) {
                Spacer(Modifier.height(6.dp))
                SimulationBar(st) { vm.game.simulateTrick(it) }
            }
        }

        // ---------- S.K.A.T.E. hand-over overlay
        if (st.mode == GameMode.SKATE && st.skateWaiting && st.running && !st.paused) {
            val s = st.skate
            Overlay {
                Text(st.skateLastOutcome ?: "", style = MaterialTheme.typography.titleLarge, color = c.accent, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                if (s != null) {
                    Text("TURNO DE ${s.activePlayer.name.uppercase()}", style = MaterialTheme.typography.displaySmall, color = c.text, textAlign = TextAlign.Center)
                    Text(
                        if (s.phase == SkatePhase.MATCH) "Iguala el ${s.targetTrick?.displayName ?: "truco"}" else "Marca un truco",
                        style = MaterialTheme.typography.titleMedium, color = c.muted,
                    )
                }
                Spacer(Modifier.height(16.dp))
                SkateButton("¡Listo!", { vm.game.skateReady() }, modifier = Modifier.width(220.dp))
            }
        }

        // ---------- Pause overlay
        if (st.paused) {
            Overlay {
                Text("PAUSA", style = MaterialTheme.typography.displayMedium, color = c.text)
                Spacer(Modifier.height(14.dp))
                SkateButton("Reanudar", { vm.game.resume() }, modifier = Modifier.width(260.dp))
                Spacer(Modifier.height(8.dp))
                if (!st.simulation) {
                    SkateButton("Recalibrar", onRecalibrate, primary = false, modifier = Modifier.width(260.dp))
                    Spacer(Modifier.height(8.dp))
                }
                SkateButton("Terminar y ver resultados", { vm.stopSession(save = true) }, primary = false, modifier = Modifier.width(260.dp))
                Spacer(Modifier.height(8.dp))
                SkateButton("Salir sin guardar", { exiting = true; vm.stopSession(save = false); onExit() }, primary = false, modifier = Modifier.width(260.dp))
            }
        }

        if (!st.running && !st.finished) {
            Text("Preparando…", style = MaterialTheme.typography.titleLarge, color = c.muted, modifier = Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun Overlay(content: @Composable () -> Unit) {
    val c = Skate.colors
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(22.dp)).background(c.surface).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content() }
    }
}

@Composable
private fun TrickPopupView(st: GameUiState) {
    val c = Skate.colors
    val p = st.popup
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(p?.id) {
        if (p != null) { visible = true; delay(1700); visible = false }
    }
    AnimatedVisibility(visible && p != null, enter = scaleIn(initialScale = 0.7f) + fadeIn(), exit = fadeOut()) {
        if (p != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.newTrick) { TagChip("Nuevo", c.accent2); Spacer(Modifier.width(6.dp)) }
                    if (p.simulated) TagChip("Simulado", c.warn)
                }
                Text(p.name.uppercase(), fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 52.sp, color = c.text, lineHeight = 52.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("+${p.points}", fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 30.sp, color = c.accent)
                    Spacer(Modifier.width(10.dp))
                    Text(p.qualityEs.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (p.perfect) c.good else c.muted)
                    Spacer(Modifier.width(10.dp))
                    Text("conf. ${(p.confidence * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = c.muted)
                }
            }
        }
    }
}

@Composable
private fun HudMessageView(m: HudMessage?) {
    val c = Skate.colors
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(m?.id) { if (m != null) { visible = true; delay(1600); visible = false } }
    AnimatedVisibility(visible && m != null, enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut()) {
        if (m != null) {
            val color = when (m.kind) {
                HudMessage.Kind.BAIL -> c.bad
                HudMessage.Kind.SAFETY -> c.warn
                HudMessage.Kind.SUCCESS -> c.good
                HudMessage.Kind.COMBO -> c.accent
                HudMessage.Kind.INFO -> c.surface2
            }
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(color).padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text(
                    m.text, style = MaterialTheme.typography.labelLarge,
                    color = if (m.kind == HudMessage.Kind.INFO) c.text else Color(0xFF0E0F12),
                )
            }
        }
    }
}

@Composable
private fun SimulationBar(st: GameUiState, onTrick: (TrickId) -> Unit) {
    val c = Skate.colors
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(c.surface.copy(alpha = 0.85f)).padding(8.dp)) {
        Text(
            "SIMULACIÓN · genera el movimiento del truco y lo pasa por el mismo motor de reconocimiento",
            style = MaterialTheme.typography.labelSmall, color = c.warn,
        )
        Spacer(Modifier.height(4.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(TrickId.entries) { t ->
                SkateButton(t.displayName, { onTrick(t) }, compact = true, primary = false, enabled = !st.simulating && !st.paused)
            }
        }
    }
}

@Composable
private fun TrainingPanel(st: GameUiState, onTarget: (TrickId) -> Unit) {
    val c = Skate.colors
    val target = st.trainingTarget
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(c.surface.copy(alpha = 0.85f)).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("OBJETIVO: ${target?.displayName?.uppercase() ?: "LIBRE"}", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
            val pct = if (st.trainingAttempts == 0) 0 else st.trainingSuccess * 100 / st.trainingAttempts
            Text("${st.trainingSuccess}/${st.trainingAttempts} · $pct%", style = MaterialTheme.typography.titleLarge, color = c.accent)
        }
        if (target != null) Text(target.gestureEs, style = MaterialTheme.typography.bodySmall, color = c.muted)
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(TrickId.entries) { t ->
                val sel = t == target
                Box(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (sel) c.accent else c.surface2).clickable { onTarget(t) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(t.displayName, style = MaterialTheme.typography.labelMedium, color = if (sel) c.onAccent else c.text) }
            }
        }
    }
}

@Composable
private fun ChallengePanel(st: GameUiState) {
    val c = Skate.colors
    val ch = st.challenge ?: return
    Column(Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(14.dp)).background(c.surface.copy(alpha = 0.85f)).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ch.titleEs.uppercase(), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
            when {
                st.challengeCompleted -> TagChip("Completado", c.good)
                st.challengeFailed -> TagChip("Fallado", c.bad)
            }
        }
        Text(ch.descriptionEs, style = MaterialTheme.typography.bodySmall, color = c.muted)
        Spacer(Modifier.height(6.dp))
        ProgressBar(st.challengeProgress, color = if (st.challengeCompleted) c.good else c.accent)
        Text(st.challengeText, style = MaterialTheme.typography.labelMedium, color = c.text)
    }
}

@Composable
private fun SkatePanel(st: GameUiState) {
    val c = Skate.colors
    val s = st.skate ?: return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        s.players.forEachIndexed { i, p ->
            val active = i == s.activeIndex && s.winnerIndex == null
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(c.surface.copy(alpha = 0.85f))
                    .then(if (active) Modifier.background(c.accent.copy(alpha = 0.12f)) else Modifier).padding(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name.uppercase(), style = MaterialTheme.typography.titleLarge, color = if (active) c.accent else c.text, modifier = Modifier.weight(1f))
                    if (active) TagChip(s.activeRole.labelEs, c.accent)
                    if (s.winnerIndex == i) TagChip("Gana", c.good)
                }
                Spacer(Modifier.height(4.dp))
                LetterRow(s.word, p.letters, active = active)
            }
        }
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(c.surface.copy(alpha = 0.85f)).padding(10.dp),
        ) {
            Text("TRUCO A IGUALAR", style = MaterialTheme.typography.labelSmall, color = c.muted)
            Text(s.targetTrick?.displayName?.uppercase() ?: "—", style = MaterialTheme.typography.titleLarge, color = c.text)
            if (s.phase == SkatePhase.MATCH) Text("Intentos: ${s.attemptsLeft}", style = MaterialTheme.typography.labelMedium, color = c.accent2)
            Text("Turno ${s.history.size + 1}", style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
    }
}
