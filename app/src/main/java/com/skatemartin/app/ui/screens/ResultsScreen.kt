package com.skatemartin.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.ResultUi
import com.skatemartin.app.game.GameMode
import com.skatemartin.app.ui.components.Card
import com.skatemartin.app.ui.components.InfoRow
import com.skatemartin.app.ui.components.LetterRow
import com.skatemartin.app.ui.components.ProgressBar
import com.skatemartin.app.ui.components.SectionTitle
import com.skatemartin.app.ui.components.SkateButton
import com.skatemartin.app.ui.components.StatTile
import com.skatemartin.app.ui.components.TagChip
import com.skatemartin.app.ui.theme.Condensed
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.game.Progression

@Composable
fun ResultsScreen(vm: AppViewModel, onAgain: () -> Unit, onHome: () -> Unit, onStats: () -> Unit) {
    val c = Skate.colors
    val result by vm.result.collectAsStateWithLifecycle()
    val r = result
    if (r == null) {
        Box(Modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = c.accent) }
        return
    }
    Row(Modifier.fillMaxSize().background(c.bg).padding(20.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Text(r.mode.labelEs.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.muted)
            if (r.mode == GameMode.SKATE && r.skate != null) SkateResult(r) else ScoreHeadline(r)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.newRecord) TagChip("Nuevo récord", c.accent)
                if (r.simulated) TagChip("Simulado · no cuenta para récords ni logros", c.warn)
                r.challenge?.let { ch -> TagChip(if (r.challengeCompleted) "Desafío completado: ${ch.titleEs}" else "Desafío no completado", if (r.challengeCompleted) c.good else c.bad) }
            }
            Spacer(Modifier.height(12.dp))
            val s = r.summary
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Trucos", "${s.tricksLanded}", Modifier.weight(1f))
                StatTile("Precisión", "${(s.accuracy * 100).toInt()}%", Modifier.weight(1f))
                StatTile("Mejor combo", "${s.bestComboTricks}", Modifier.weight(1f))
                StatTile("Perfectos", "${s.perfectCount}", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Bails", "${s.bails}", Modifier.weight(1f))
                StatTile("Distintos", "${s.distinctTricks}", Modifier.weight(1f))
                StatTile("Calidad media", "${(s.averageQuality * 100).toInt()}%", Modifier.weight(1f))
                StatTile("Duración", "${s.durationMs / 1000} s", Modifier.weight(1f))
            }
            s.bestTrick?.let { b ->
                SectionTitle("Mejor truco")
                Text("${b.trick.displayName} · +${b.points} · ${b.result.qualityLabel.labelEs}", style = MaterialTheme.typography.titleMedium, color = c.text)
            }
            if (s.trickCounts.isNotEmpty()) {
                SectionTitle("Trucos aterrizados")
                s.trickCounts.entries.sortedByDescending { it.value }.forEach { (t, n) -> InfoRow(t.displayName, "×$n") }
            }
        }
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(0.8f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Card(Modifier.fillMaxWidth()) {
                Text("+${r.xpGained} XP", fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 34.sp, color = c.accent)
                val progress = remember { Animatable(0f) }
                LaunchedEffect(r) { progress.animateTo(Progression.progressInLevel(r.xpAfter), tween(900, easing = FastOutSlowInEasing)) }
                Text("Nivel ${r.levelAfter} · ${Progression.titleForLevel(r.levelAfter)}", style = MaterialTheme.typography.titleMedium, color = c.text)
                Spacer(Modifier.height(6.dp))
                ProgressBar(progress.value)
                if (r.levelAfter > r.levelBefore) {
                    Spacer(Modifier.height(6.dp))
                    TagChip("¡Subes a nivel ${r.levelAfter}!", c.good)
                }
            }
            if (r.newAchievements.isNotEmpty()) {
                SectionTitle("Logros desbloqueados")
                r.newAchievements.forEach { a -> Text("★ ${a.titleEs} — ${a.descriptionEs}", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.padding(vertical = 2.dp)) }
            }
            if (r.newUnlocks.isNotEmpty()) {
                SectionTitle("Nuevos objetos")
                r.newUnlocks.forEach { i -> Text("• ${i.category.labelEs}: ${i.nameEs}", style = MaterialTheme.typography.bodyMedium, color = c.text) }
            }
            Spacer(Modifier.height(16.dp))
            SkateButton("Otra vez", onAgain, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            SkateButton("Estadísticas", onStats, primary = false, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            SkateButton("Inicio", onHome, primary = false, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ScoreHeadline(r: ResultUi) {
    val c = Skate.colors
    val anim = remember { Animatable(0f) }
    LaunchedEffect(r) { anim.animateTo(r.summary.score.toFloat(), tween(1100, easing = FastOutSlowInEasing)) }
    Text("%,d".format(anim.value.toInt()).replace(',', '.'), fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 72.sp, lineHeight = 72.sp, color = c.text)
    if (!r.simulated && r.previousBest > 0 && !r.newRecord) {
        Text("Récord personal: ${r.previousBest}", style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}

@Composable
private fun SkateResult(r: ResultUi) {
    val c = Skate.colors
    val s = r.skate ?: return
    val winner = s.winnerIndex?.let { s.players[it].name }
    Text(if (winner != null) "¡GANA ${winner.uppercase()}!" else "PARTIDA SIN TERMINAR", fontFamily = Condensed, fontWeight = FontWeight.Black, fontSize = 48.sp, color = c.text)
    Spacer(Modifier.height(8.dp))
    s.players.forEach { p ->
        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.width(140.dp))
            LetterRow(s.word, p.letters)
        }
    }
    SectionTitle("Historial")
    s.history.takeLast(12).forEach { h ->
        Text(
            "T${h.turn} · ${s.players[h.playerIndex].name} (${h.role.labelEs}) · ${h.attempt.trick?.displayName ?: "fallo"} → ${h.outcome.labelEs}",
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    }
}
