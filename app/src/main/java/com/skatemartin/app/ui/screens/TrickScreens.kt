package com.skatemartin.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.render.BoardView
import com.skatemartin.app.render.CameraMode
import com.skatemartin.app.ui.components.Card
import com.skatemartin.app.ui.components.DifficultyDots
import com.skatemartin.app.ui.components.InfoRow
import com.skatemartin.app.ui.components.ScreenScaffold
import com.skatemartin.app.ui.components.SectionTitle
import com.skatemartin.app.ui.components.SkateButton
import com.skatemartin.app.ui.components.TagChip
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.detection.TrickId

@Composable
fun TrickIndexScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (TrickId) -> Unit) {
    val c = Skate.colors
    val p by vm.profile.collectAsStateWithLifecycle()
    ScreenScaffold("Índice de trucos", onBack, actions = {
        Text("${p.distinctTricks}/${TrickId.entries.size}", style = MaterialTheme.typography.titleLarge, color = c.accent)
    }) {
        LazyVerticalGrid(columns = GridCells.Adaptive(220.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(TrickId.entries) { t ->
                val n = p.trickCounts[t] ?: 0
                Card(Modifier.height(130.dp), highlight = n > 0, onClick = { onOpen(t) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.displayName.uppercase(), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
                        if (t.required) TagChip("Básico", c.accent2, filled = false)
                    }
                    DifficultyDots(t.difficulty)
                    Spacer(Modifier.height(4.dp))
                    Text(t.descriptionEs, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.weight(1f), maxLines = 2)
                    Row {
                        Text("${t.basePoints} pts", style = MaterialTheme.typography.labelLarge, color = c.accent, modifier = Modifier.weight(1f))
                        Text(if (n > 0) "×$n" else "Sin aterrizar", style = MaterialTheme.typography.labelSmall, color = c.muted)
                    }
                }
            }
        }
    }
}

@Composable
fun TrickDetailScreen(vm: AppViewModel, trick: TrickId, onBack: () -> Unit, onTrain: () -> Unit) {
    val c = Skate.colors
    val p by vm.profile.collectAsStateWithLifecycle()
    val loadout by vm.loadout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    LaunchedEffect(trick) { vm.demo.setTricks(listOf(trick), SystemClock.elapsedRealtime()) }
    ScreenScaffold(trick.displayName, onBack) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1.1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))) {
                BoardView(vm.demo::pose, loadout, settings.stance, Modifier.fillMaxSize(), CameraMode.SHOWCASE)
                Text("Demo animada (no es una medición)", style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.align(Alignment.BottomCenter))
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DifficultyDots(trick.difficulty)
                    Spacer(Modifier.width(10.dp))
                    if (trick.required) TagChip("Truco básico", c.accent2)
                }
                SectionTitle("Qué hace la tabla")
                Text(trick.descriptionEs, style = MaterialTheme.typography.bodyLarge, color = c.text)
                SectionTitle("Movimiento con el móvil (sujeto en la mano)")
                Text(trick.gestureEs, style = MaterialTheme.typography.bodyLarge, color = c.text)
                SectionTitle("Firma de rotación")
                InfoRow("Vueltas de flip", if (trick.flips == 0) "0" else "${kotlin.math.abs(trick.flips)} ${if (trick.flips > 0) "(kickflip)" else "(heelflip)"}")
                InfoRow("Giro en plano (shove)", if (trick.shoveDeg == 0) "0°" else "${kotlin.math.abs(trick.shoveDeg)}° ${if (trick.shoveDeg > 0) "backside" else "frontside"}")
                InfoRow("Giro de punta/cola", if (trick.pitchDeg == 0) "0°" else "${trick.pitchDeg}°")
                InfoRow("Puntos base", "${trick.basePoints}")
                InfoRow("Aterrizados (reales)", "${p.trickCounts[trick] ?: 0}")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkateButton("Entrenar", onTrain)
                    SkateButton("Repetir demo", { vm.demo.play(trick, SystemClock.elapsedRealtime()) }, primary = false)
                }
            }
        }
    }
}
