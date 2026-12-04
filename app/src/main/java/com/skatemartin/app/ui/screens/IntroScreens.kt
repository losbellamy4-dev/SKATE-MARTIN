package com.skatemartin.app.ui.screens

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.render.BoardView
import com.skatemartin.app.render.CameraMode
import com.skatemartin.app.ui.components.SkateButton
import com.skatemartin.app.ui.components.Wordmark
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.detection.TrickId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val c = Skate.colors
    val scale = remember { Animatable(0.85f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(450)) }
        scale.animateTo(1f, tween(650))
        delay(650)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(c.bg).clickable { onDone() }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.scale(scale.value).alpha(alpha.value)) {
            Wordmark()
            Spacer(Modifier.height(16.dp))
            Text("Tu móvil es la tabla", style = MaterialTheme.typography.titleMedium, color = c.muted)
        }
    }
}

private enum class Illustration { SAFETY, AXES, BOARD }

private data class TutorialPage(val title: String, val body: String, val illustration: Illustration, val demo: List<TrickId> = emptyList())

private val pages = listOf(
    TutorialPage(
        "Sujeta el móvil siempre",
        "Juega con el móvil bien sujeto en la mano (mejor con las dos). Los trucos se hacen con giros cortos de muñeca y " +
            "vuelta a la posición inicial. Nunca lances, sueltes ni atrapes el teléfono: si el juego detecta caída libre, " +
            "anula el truco. Juega lejos de bordes, escaleras y personas.",
        Illustration.SAFETY,
    ),
    TutorialPage(
        "Tu móvil es la tabla",
        "Sujétalo en horizontal, en plano y con la pantalla hacia arriba. El borde que tienes cerca es el lado de los " +
            "talones; el borde lejano, el de las puntas. En postura Regular la punta (nose) queda a la izquierda; en Goofy, " +
            "a la derecha (cámbialo en Ajustes). Antes de jugar, calibra tu postura cómoda.",
        Illustration.AXES,
    ),
    TutorialPage(
        "Ollie y Nollie",
        "Ollie: golpe corto de muñeca levantando la punta 25–40° y vuelta a plano. Nollie: lo mismo, pero levantando la cola.",
        Illustration.BOARD, listOf(TrickId.OLLIE, TrickId.NOLLIE),
    ),
    TutorialPage(
        "Flips",
        "Gira la muñeca sobre el eje largo del móvil y vuelve: si sube el borde cercano (talones) es Kickflip; si sube el " +
            "borde lejano (puntas), Heelflip. Basta con 55–150°: la tabla virtual completa la vuelta.",
        Illustration.BOARD, listOf(TrickId.KICKFLIP, TrickId.HEELFLIP),
    ),
    TutorialPage(
        "Shuvits",
        "Gira el móvil en plano, como un volante, y vuelve: la cola hacia ti es Shuvit (backside); la cola lejos de ti, " +
            "Frontside Shuvit. Combinado con un flip salen Varial, Hardflip o Laser Flip.",
        Illustration.BOARD, listOf(TrickId.SHUVIT, TrickId.FS_SHUVIT, TrickId.VARIAL_KICKFLIP),
    ),
    TutorialPage(
        "Combos y puntuación",
        "Encadena trucos en menos de 2,5 s para subir el multiplicador. La variedad y la limpieza suman; repetir el mismo " +
            "truco resta. Entre truco y truco vuelve a plano y quédate quieto casi medio segundo: el aterrizaje sale más " +
            "limpio y el siguiente truco cuenta (si empiezas antes, se ignora). Un bail pierde el combo.",
        Illustration.BOARD, listOf(TrickId.KICKFLIP, TrickId.SHUVIT_360, TrickId.HARDFLIP, TrickId.LASER_FLIP),
    ),
)

@Composable
fun TutorialScreen(vm: AppViewModel, onFinish: (calibrate: Boolean) -> Unit) {
    val c = Skate.colors
    val pager = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val loadout by vm.loadout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val page = pages[pager.currentPage]
    LaunchedEffect(pager.currentPage) { vm.demo.setTricks(page.demo, SystemClock.elapsedRealtime()) }

    Row(Modifier.fillMaxSize().background(c.bg).padding(20.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(c.surface), contentAlignment = Alignment.Center) {
            when (page.illustration) {
                Illustration.SAFETY -> SafetyIllustration(Modifier.fillMaxSize().padding(24.dp))
                Illustration.AXES -> AxesIllustration(settings.stance, Modifier.fillMaxSize().padding(24.dp))
                Illustration.BOARD -> BoardView(vm.demo::pose, loadout, settings.stance, Modifier.fillMaxSize(), CameraMode.SHOWCASE)
            }
        }
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { i ->
                val p = pages[i]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Text("${i + 1} / ${pages.size}", style = MaterialTheme.typography.labelMedium, color = c.accent)
                    Spacer(Modifier.height(6.dp))
                    Text(p.title.uppercase(), style = MaterialTheme.typography.displaySmall, color = c.text)
                    Spacer(Modifier.height(10.dp))
                    Text(p.body, style = MaterialTheme.typography.bodyLarge, color = c.text)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
                repeat(pages.size) { i ->
                    Box(Modifier.padding(3.dp).size(if (i == pager.currentPage) 10.dp else 7.dp).clip(CircleShape).background(if (i == pager.currentPage) c.accent else c.surface2))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SkateButton("Saltar", { onFinish(false) }, primary = false, compact = true)
                Spacer(Modifier.weight(1f))
                if (pager.currentPage > 0) SkateButton("Anterior", { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, primary = false, compact = true)
                if (pager.currentPage < pages.size - 1) {
                    SkateButton("Siguiente", { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, compact = true)
                } else {
                    SkateButton("Calibrar", { onFinish(true) }, compact = true)
                }
            }
        }
    }
}

@Composable
private fun SafetyIllustration(modifier: Modifier) {
    val c = Skate.colors
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width * 0.62f
            val h = w * 0.48f
            val tl = Offset((size.width - w) / 2, (size.height - h) / 2)
            drawRoundRect(c.text, tl, Size(w, h), CornerRadius(28f, 28f), style = Stroke(6f))
            drawRoundRect(c.surface2, tl + Offset(16f, 16f), Size(w - 32f, h - 32f), CornerRadius(14f, 14f))
            // Hands holding both ends.
            drawRoundRect(c.accent, tl + Offset(-22f, h * 0.18f), Size(44f, h * 0.64f), CornerRadius(22f, 22f))
            drawRoundRect(c.accent, tl + Offset(w - 22f, h * 0.18f), Size(44f, h * 0.64f), CornerRadius(22f, 22f))
            // Small wrist-rotation arc (allowed) …
            drawArc(c.good, -150f, 120f, false, tl + Offset(w * 0.2f, -h * 0.55f), Size(w * 0.6f, h * 0.6f), style = Stroke(8f, cap = StrokeCap.Round))
        }
        Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = c.warn, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Giros pequeños · nunca lo sueltes", style = MaterialTheme.typography.labelLarge, color = c.text)
            }
        }
    }
}

@Composable
private fun AxesIllustration(stance: Stance, modifier: Modifier) {
    val c = Skate.colors
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width * 0.7f
            val h = w * 0.46f
            val tl = Offset((size.width - w) / 2, (size.height - h) / 2)
            drawRoundRect(c.text, tl, Size(w, h), CornerRadius(26f, 26f), style = Stroke(6f))
            // Near edge (heels) highlighted, far edge (toes).
            drawLine(c.accent2, tl + Offset(30f, h), tl + Offset(w - 30f, h), strokeWidth = 12f, cap = StrokeCap.Round)
            drawLine(c.accent, tl + Offset(30f, 0f), tl + Offset(w - 30f, 0f), strokeWidth = 12f, cap = StrokeCap.Round)
            // Nose marker.
            val noseLeft = stance == Stance.REGULAR
            val nx = if (noseLeft) tl.x + 40f else tl.x + w - 40f
            drawCircle(c.accent, 16f, Offset(nx, tl.y + h / 2))
        }
        Text("Borde lejano = puntas (toe)", style = MaterialTheme.typography.labelLarge, color = c.accent, modifier = Modifier.align(Alignment.TopCenter))
        Text("Borde cercano = talones (heel)", style = MaterialTheme.typography.labelLarge, color = c.accent2, modifier = Modifier.align(Alignment.BottomCenter))
        Text(
            if (stance == Stance.REGULAR) "● Nose (Regular)" else "Nose (Goofy) ●",
            style = MaterialTheme.typography.labelMedium, color = c.text,
            modifier = Modifier.align(if (stance == Stance.REGULAR) Alignment.CenterStart else Alignment.CenterEnd),
        )
    }
}
