package com.skatemartin.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.game.GameMode
import com.skatemartin.app.ui.components.Card
import com.skatemartin.app.ui.components.ProgressBar
import com.skatemartin.app.ui.components.ScreenScaffold
import com.skatemartin.app.ui.components.SectionTitle
import com.skatemartin.app.ui.components.StatTile
import com.skatemartin.app.ui.components.TagChip
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.AchievementCatalog
import com.skatemartin.engine.game.Progression
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Skate.colors
    val p by vm.profile.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    ScreenScaffold("Estadísticas", onBack) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Nivel", "${p.level}", Modifier.weight(1f), accent = true)
                    StatTile("XP", "${p.xp}", Modifier.weight(1f))
                    StatTile("Sesiones", "${p.sessions}", Modifier.weight(1f))
                    StatTile("Tiempo", "${p.playTimeMs / 60000} min", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Mejor puntuación", "${p.bestScore}", Modifier.weight(1f), accent = true)
                    StatTile("Mejor combo", "${p.bestComboTricks} (${p.bestComboPoints})", Modifier.weight(1f))
                    StatTile("Mejor truco", "${p.bestTrickPoints}", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Aterrizados", "${p.tricksLanded}", Modifier.weight(1f))
                    StatTile("Intentos", "${p.attempts}", Modifier.weight(1f))
                    StatTile("Precisión", "${(p.accuracy * 100).toInt()}%", Modifier.weight(1f))
                    StatTile("Perfectos", "${p.perfectCount}", Modifier.weight(1f))
                }
                Text(
                    "Las sesiones en modo simulación (${p.simulatedSessions}) sólo suman tiempo y XP reducida: no cuentan como trucos reales.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 8.dp),
                )
                SectionTitle("Trucos (sensores reales)")
                val max = (p.trickCounts.values.maxOrNull() ?: 0).coerceAtLeast(1)
                TrickId.entries.forEach { t ->
                    val n = p.trickCounts[t] ?: 0
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.displayName, style = MaterialTheme.typography.bodyMedium, color = if (n > 0) c.text else c.muted, modifier = Modifier.width(150.dp))
                        ProgressBar(n.toFloat() / max, Modifier.weight(1f), height = 8.dp)
                        Text("$n", style = MaterialTheme.typography.labelLarge, color = c.text, modifier = Modifier.width(48.dp).padding(start = 8.dp))
                    }
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                SectionTitle("Historial reciente")
                if (sessions.isEmpty()) Text("Aún no hay sesiones.", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                sessions.forEach { s ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val mode = runCatching { GameMode.valueOf(s.mode).labelEs }.getOrDefault(s.mode)
                            Text(mode.uppercase(), style = MaterialTheme.typography.labelLarge, color = c.text, modifier = Modifier.weight(1f))
                            if (s.simulated) TagChip("Simulado", c.warn)
                            if (s.challengeCompleted) { Spacer(Modifier.width(4.dp)); TagChip("Desafío", c.good) }
                        }
                        Row {
                            Text("${s.score} pts · ${s.tricksLanded} ${if (s.tricksLanded == 1) "truco" else "trucos"} · combo ${s.bestComboTricks}", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                            Text(fmt.format(Date(s.startedAt)), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AchievementsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Skate.colors
    val p by vm.profile.collectAsStateWithLifecycle()
    ScreenScaffold("Logros", onBack, actions = {
        Text("${p.achievements.size}/${AchievementCatalog.all.size}", style = MaterialTheme.typography.titleLarge, color = c.accent)
    }) {
        Text("Nivel ${p.level} · ${Progression.titleForLevel(p.level)}", style = MaterialTheme.typography.titleMedium, color = c.muted)
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(columns = GridCells.Adaptive(240.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(AchievementCatalog.all) { a ->
                val unlocked = a.id in p.achievements
                val progress = a.progress(p)
                Card(highlight = unlocked) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (unlocked) Icons.Filled.Star else Icons.Filled.Lock, null, tint = if (unlocked) c.accent else c.muted, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(a.titleEs.uppercase(), style = MaterialTheme.typography.titleLarge, color = if (unlocked) c.text else c.muted)
                    }
                    Text(a.descriptionEs, style = MaterialTheme.typography.bodySmall, color = c.muted)
                    Spacer(Modifier.height(6.dp))
                    ProgressBar(if (unlocked) 1f else progress, color = if (unlocked) c.good else c.accent)
                    Text(if (unlocked) "Desbloqueado" else "${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = c.muted)
                }
            }
        }
    }
}
