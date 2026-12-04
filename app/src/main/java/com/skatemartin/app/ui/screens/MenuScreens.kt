package com.skatemartin.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.game.GameMode
import com.skatemartin.app.game.SessionConfig
import com.skatemartin.app.render.BoardView
import com.skatemartin.app.render.CameraMode
import com.skatemartin.app.ui.Routes
import com.skatemartin.app.ui.components.Card
import com.skatemartin.app.ui.components.ProgressBar
import com.skatemartin.app.ui.components.ScreenScaffold
import com.skatemartin.app.ui.components.SettingSwitch
import com.skatemartin.app.ui.components.SkateButton
import com.skatemartin.app.ui.components.TagChip
import com.skatemartin.app.ui.components.Wordmark
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.ChallengeCatalog
import com.skatemartin.engine.game.ChallengeGoal
import com.skatemartin.engine.game.Progression

@Composable
fun HomeScreen(vm: AppViewModel, onPlay: () -> Unit, onQuickPlay: () -> Unit, onNavigate: (String) -> Unit) {
    val c = Skate.colors
    val profile by vm.profile.collectAsStateWithLifecycle()
    val loadout by vm.loadout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        vm.demo.setTricks(listOf(TrickId.KICKFLIP, TrickId.SHUVIT_360, TrickId.HEELFLIP, TrickId.VARIAL_KICKFLIP, TrickId.LASER_FLIP), SystemClock.elapsedRealtime(), immediate = false)
    }
    val avail = vm.sensorAvailability
    Row(Modifier.fillMaxSize().background(c.bg)) {
        Column(
            Modifier.weight(0.95f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 28.dp, top = 16.dp, end = 12.dp, bottom = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Wordmark(big = true)
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.IconButton(onClick = { onNavigate(Routes.SETTINGS) }) {
                    Icon(Icons.Filled.Settings, contentDescription = "Ajustes", tint = c.text)
                }
            }
            Spacer(Modifier.height(10.dp))
            // Level / XP.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(c.surface2).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("NV ${profile.level}", style = MaterialTheme.typography.labelLarge, color = c.accent)
                }
                Spacer(Modifier.width(10.dp))
                Text("${settings.playerName} · ${Progression.titleForLevel(profile.level)}", style = MaterialTheme.typography.titleMedium, color = c.text)
            }
            Spacer(Modifier.height(8.dp))
            ProgressBar(Progression.progressInLevel(profile.xp), Modifier.width(320.dp))
            Text(
                "${profile.xp - Progression.xpToReach(profile.level)} / ${Progression.xpToReach(profile.level + 1) - Progression.xpToReach(profile.level)} XP",
                style = MaterialTheme.typography.labelSmall, color = c.muted,
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SkateButton("Jugar", onPlay, icon = Icons.Filled.PlayArrow, modifier = Modifier.weight(1f))
                SkateButton("Sesión rápida", onQuickPlay, primary = false, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            val items = listOf(
                "Trucos" to Routes.TRICKS, "Estadísticas" to Routes.STATS, "Logros" to Routes.ACHIEVEMENTS,
                "Personalizar" to Routes.CUSTOMIZE, "Calibrar" to Routes.calibration("back"), "Tutorial" to Routes.TUTORIAL,
            )
            items.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (label, route) -> SkateButton(label, { onNavigate(route) }, primary = false, compact = true, modifier = Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ok = avail.canPlayWithSensors && !settings.simulation
                TagChip(if (ok) "Sensores OK" else "Modo simulación", if (ok) c.good else c.warn)
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        !avail.gyroscope -> "Sin giroscopio: sólo simulación"
                        settings.simulation -> "Simulación activada en Ajustes"
                        else -> "Giroscopio${if (avail.gyroMaxRateHz > 0) " · hasta ${avail.gyroMaxRateHz.toInt()} Hz" else ""}" +
                            if (vm.game.isCalibrated) " · calibrado" else " · sin calibrar"
                    },
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
            }
        }
        Box(Modifier.weight(1.05f).fillMaxHeight()) {
            BoardView(vm.demo::pose, loadout, settings.stance, Modifier.fillMaxSize(), CameraMode.SHOWCASE)
        }
    }
}

private data class ModeCard(val title: String, val subtitle: String, val tag: String?, val action: () -> Unit)

@Composable
fun ModeSelectScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onStart: (SessionConfig) -> Unit,
    onChallenges: () -> Unit,
    onSkate: () -> Unit,
    onSensorTest: () -> Unit,
) {
    val c = Skate.colors
    val cards = listOf(
        ModeCard("Modo libre", "Sin límite de tiempo. Encadena trucos, sube el multiplicador y bate tu récord.", null) { onStart(SessionConfig(GameMode.FREE)) },
        ModeCard("Sesión 60 s", "Un minuto para conseguir la máxima puntuación.", "Récord") { onStart(SessionConfig(GameMode.TIMED, timeLimitSec = 60)) },
        ModeCard("Entrenamiento", "Elige un truco y practícalo con indicaciones y porcentaje de acierto.", null) { onStart(SessionConfig(GameMode.TRAINING, trainingTarget = TrickId.OLLIE)) },
        ModeCard("Desafíos", "${ChallengeCatalog.all.size} retos con objetivos, tiempo y recompensa de XP.", null, onChallenges),
        ModeCard("S.K.A.T.E.", "Dos jugadores, un móvil. Marca un truco; si tu rival falla, se lleva una letra.", "Local 2J", onSkate),
        ModeCard("Prueba de sensores", "Visualiza ejes, estado del detector y reconocimiento en directo (sin puntuar).", "Test", onSensorTest),
    )
    ScreenScaffold("Elige modo", onBack) {
        if (vm.useSimulation) {
            Text(
                "Modo simulación activo: los trucos se generan con botones y se marcan como SIMULADO (no cuentan para récords ni logros).",
                style = MaterialTheme.typography.bodySmall, color = c.warn, modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(250.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(cards) { card ->
                Card(Modifier.height(150.dp), onClick = card.action) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(card.title.uppercase(), style = MaterialTheme.typography.headlineSmall, color = c.text, modifier = Modifier.weight(1f))
                        card.tag?.let { TagChip(it, c.accent2) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(card.subtitle, style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.weight(1f))
                    Text("JUGAR →", style = MaterialTheme.typography.labelLarge, color = c.accent)
                }
            }
        }
    }
}

@Composable
fun ChallengesScreen(vm: AppViewModel, onBack: () -> Unit, onStart: (SessionConfig) -> Unit) {
    val c = Skate.colors
    val profile by vm.profile.collectAsStateWithLifecycle()
    ScreenScaffold("Desafíos", onBack, actions = {
        Text("${profile.challengesCompleted.size}/${ChallengeCatalog.all.size}", style = MaterialTheme.typography.titleLarge, color = c.accent)
    }) {
        LazyVerticalGrid(columns = GridCells.Adaptive(260.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(ChallengeCatalog.all) { ch ->
                val done = ch.id in profile.challengesCompleted
                val locked = ch.goal is ChallengeGoal.BeatPersonalBest && profile.bestScore == 0
                Card(Modifier.height(160.dp), highlight = done, onClick = if (locked) null else ({ onStart(SessionConfig(GameMode.CHALLENGE, challenge = ch)) })) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("NIVEL ${ch.tier}", style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.weight(1f))
                        if (done) Icon(Icons.Filled.CheckCircle, "Completado", tint = c.good)
                    }
                    Text(ch.titleEs.uppercase(), style = MaterialTheme.typography.headlineSmall, color = c.text)
                    Text(ch.descriptionEs, style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TagChip("+${ch.rewardXp} XP", c.accent)
                        Spacer(Modifier.width(6.dp))
                        ch.timeLimitSec?.let { TagChip("$it s", c.accent2, filled = false) }
                        Spacer(Modifier.weight(1f))
                        Text(if (locked) "Juega una sesión primero" else "EMPEZAR →", style = MaterialTheme.typography.labelLarge, color = if (locked) c.muted else c.accent)
                    }
                }
            }
        }
    }
}

@Composable
fun SkateSetupScreen(vm: AppViewModel, onBack: () -> Unit, onStart: (SessionConfig) -> Unit) {
    val c = Skate.colors
    val settings by vm.settings.collectAsStateWithLifecycle()
    var p1 by rememberSaveable { mutableStateOf(settings.playerName) }
    var p2 by rememberSaveable { mutableStateOf("Invitado") }
    var retry by rememberSaveable { mutableStateOf(true) }
    ScreenScaffold("S.K.A.T.E. local", onBack) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(
                    "Reglas: el jugador que marca hace un truco. Si lo aterriza, el rival debe igualarlo; si falla al igualarlo, " +
                        "se lleva una letra. Si el que marca falla, el turno pasa al otro. Pierde quien completa S-K-A-T-E. " +
                        "Comparte el móvil entre turnos: el juego espera a que pulses «Listo».",
                    style = MaterialTheme.typography.bodyMedium, color = c.muted,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(p1, { p1 = it.take(16) }, label = { Text("Jugador 1") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(p2, { p2 = it.take(16) }, label = { Text("Jugador 2") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                SettingSwitch("Última letra con 2 intentos", "Quien está a una letra de perder tiene un segundo intento para igualar.", retry, { retry = it })
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(0.7f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("S.K.A.T.E.", style = MaterialTheme.typography.displayMedium, color = c.accent)
                Spacer(Modifier.height(16.dp))
                SkateButton(
                    "Empezar partida",
                    { onStart(SessionConfig(GameMode.SKATE, skatePlayers = listOf(p1.ifBlank { "Jugador 1" }, p2.ifBlank { "Jugador 2" }), skateLastLetterRetry = retry)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
