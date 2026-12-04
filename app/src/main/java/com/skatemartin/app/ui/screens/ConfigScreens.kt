package com.skatemartin.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.BuildConfig
import com.skatemartin.app.render.BoardView
import com.skatemartin.app.render.CameraMode
import com.skatemartin.app.ui.components.Card
import com.skatemartin.app.ui.components.ItemSwatch
import com.skatemartin.app.ui.components.ScreenScaffold
import com.skatemartin.app.ui.components.SectionTitle
import com.skatemartin.app.ui.components.SettingSlider
import com.skatemartin.app.ui.components.SettingSwitch
import com.skatemartin.app.ui.components.SkateButton
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.CustomCategory
import com.skatemartin.engine.game.CustomizationCatalog

@Composable
fun CustomizeScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Skate.colors
    val loadout by vm.loadout.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var category by rememberSaveable { mutableStateOf(CustomCategory.DECK_GRAPHIC) }
    LaunchedEffect(Unit) { vm.demo.setTricks(listOf(TrickId.KICKFLIP, TrickId.SHUVIT_360), SystemClock.elapsedRealtime(), immediate = false) }
    ScreenScaffold("Personalizar", onBack) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))) {
                BoardView(vm.demo::pose, loadout, settings.stance, Modifier.fillMaxSize(), CameraMode.SPIN)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1.1f).fillMaxHeight()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CustomCategory.entries) { cat ->
                        val sel = cat == category
                        Box(
                            Modifier.clip(RoundedCornerShape(10.dp)).background(if (sel) c.accent else c.surface).clickable { category = cat }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) { Text(cat.labelEs, style = MaterialTheme.typography.labelLarge, color = if (sel) c.onAccent else c.text) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(columns = GridCells.Adaptive(130.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CustomizationCatalog.byCategory(category)) { item ->
                        val unlocked = CustomizationCatalog.isUnlocked(item, profile)
                        val selected = loadout.idFor(category) == item.id
                        Column(
                            Modifier.clip(RoundedCornerShape(14.dp)).background(c.surface)
                                .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.surface2, RoundedCornerShape(14.dp))
                                .clickable(enabled = unlocked) { vm.select(item) }.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                ItemSwatch(item, Modifier.fillMaxWidth().height(54.dp))
                                if (!unlocked) Icon(Icons.Filled.Lock, "Bloqueado", tint = c.text, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(item.nameEs, style = MaterialTheme.typography.labelLarge, color = if (unlocked) c.text else c.muted, maxLines = 1)
                            Text(if (unlocked) (if (selected) "Equipado" else "Disponible") else item.unlock.describeEs(), style = MaterialTheme.typography.labelSmall, color = if (selected) c.accent else c.muted, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit, onCalibrate: () -> Unit, onTutorial: () -> Unit, onSensorTest: () -> Unit) {
    val c = Skate.colors
    val s by vm.settings.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }
    var name by rememberSaveable(s.playerName) { mutableStateOf(s.playerName) }
    ScreenScaffold("Ajustes", onBack) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                SectionTitle("Control")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Postura", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                    Stance.entries.forEach { st ->
                        SkateButton(st.labelEs, { vm.updateSettings { it.copy(stance = st) } }, primary = s.stance == st, compact = true)
                    }
                }
                SettingSwitch("Invertir flips", "Intercambia Kickflip y Heelflip si tu forma de girar es la contraria.", s.invertFlip, { v -> vm.updateSettings { it.copy(invertFlip = v) } })
                SettingSwitch("Invertir shove", "Intercambia Shuvit y Frontside Shuvit.", s.invertShove, { v -> vm.updateSettings { it.copy(invertShove = v) } })
                SettingSlider("Sensibilidad de la tabla", "x${"%.1f".format(s.sensitivity)}", s.sensitivity, 0.5f..2f, 14) { v -> vm.updateSettings { it.copy(sensitivity = v) } }
                SettingSlider(
                    "Exigencia del reconocimiento", when {
                        s.difficulty < 0.9f -> "Fácil"
                        s.difficulty > 1.1f -> "Exigente"
                        else -> "Normal"
                    } + " (${"%.2f".format(s.difficulty)})",
                    s.difficulty, 0.7f..1.3f, 11,
                ) { v -> vm.updateSettings { it.copy(difficulty = v) } }
                Text("Fácil: umbrales de giro más bajos. Exigente: hace falta más giro y más limpieza.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                SettingSwitch(
                    "Modo simulación", "Juega sin mover el móvil: los trucos se generan con botones y se marcan como SIMULADO.",
                    s.simulation || !vm.sensorAvailability.canPlayWithSensors, { v -> vm.updateSettings { it.copy(simulation = v) } },
                    enabled = vm.sensorAvailability.canPlayWithSensors,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    SkateButton("Calibrar", onCalibrate, primary = false, compact = true)
                    SkateButton("Probar sensores", onSensorTest, primary = false, compact = true)
                    SkateButton("Tutorial", onTutorial, primary = false, compact = true)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                SectionTitle("Sonido y vibración")
                SettingSwitch("Efectos de sonido", "Sonidos sintetizados por la propia app.", s.sound, { v -> vm.updateSettings { it.copy(sound = v) } })
                SettingSwitch("Vibración", "Respuesta háptica al pop, aterrizaje y bails.", s.haptics, { v -> vm.updateSettings { it.copy(haptics = v) } })
                SectionTitle("Jugador")
                OutlinedTextField(
                    name, { name = it.take(16) }, label = { Text("Nombre") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth(),
                )
                SkateButton("Guardar nombre", { vm.updateSettings { it.copy(playerName = name.ifBlank { "Rider" }) } }, primary = false, compact = true, modifier = Modifier.padding(top = 6.dp))
                SectionTitle("Seguridad")
                Card(Modifier.fillMaxWidth()) {
                    Text(
                        "Juega siempre con el móvil sujeto en la mano y con movimientos pequeños de muñeca. No lances ni sueltes el teléfono: " +
                            "si se detecta caída libre el truco se anula. Juega en un espacio despejado.",
                        style = MaterialTheme.typography.bodySmall, color = c.text,
                    )
                }
                SectionTitle("Datos")
                SkateButton("Borrar progreso y ajustes", { confirmReset = true }, primary = false, compact = true)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Skate Martin ${BuildConfig.VERSION_NAME} · gráficos, sonidos y código originales. Todos los datos se guardan sólo en este dispositivo.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
            }
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("¿Borrar todo?") },
            text = { Text("Se borrarán estadísticas, logros, desafíos, personalización y ajustes. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { confirmReset = false; vm.resetProgress() }) { Text("Borrar", color = c.bad) } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancelar") } },
        )
    }
}
