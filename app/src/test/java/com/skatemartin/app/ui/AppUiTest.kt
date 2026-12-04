package com.skatemartin.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.MainActivity
import com.skatemartin.app.game.GameMode
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.AchievementCatalog
import com.skatemartin.engine.trace.TraceFormat
import com.skatemartin.engine.trace.TraceReplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/**
 * UI + navigation tests on the JVM (Robolectric, no emulator). The device has no sensors here, so the app runs in
 * simulation mode, and the 3D view uses its 2D fallback (there is no OpenGL on the JVM). Screenshots are written
 * to app/build/screenshots (rendered by Robolectric, not captured on a real phone).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land-xhdpi")
class AppUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val vm: AppViewModel get() = ViewModelProvider(rule.activity)[AppViewModel::class.java]

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun waitForText(text: String, timeoutMs: Long = 10_000, substring: Boolean = false) {
        try {
            rule.waitUntil(timeoutMs) { exists(text, substring) }
        } catch (e: Throwable) {
            runCatching { shot("fail_" + text.take(20).replace(Regex("[^A-Za-z0-9]"), "_")) }
            val tree = runCatching { rule.onRoot(useUnmergedTree = true).printToString(maxDepth = 30) }.getOrElse { "n/a: $it" }
            throw AssertionError("Text '$text' not shown within $timeoutMs ms. Semantics tree:\n$tree", e)
        }
    }

    private fun shot(name: String) {
        val dir = System.getProperty("skate.screenshots.dir") ?: return
        rule.waitForIdle()
        val bmp: Bitmap = try {
            rule.onRoot().captureToImage().asAndroidBitmap()
        } catch (e: Throwable) {
            val v = rule.activity.window.decorView
            Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Reaches Home from launch, whether or not the first-run tutorial is shown (state may persist between tests). */
    private fun goHome() {
        rule.waitUntil(10_000) { exists("SALTAR") || exists("SESIÓN RÁPIDA") }
        if (exists("SALTAR")) rule.onNodeWithText("SALTAR").performClick()
        waitForText("SESIÓN RÁPIDA")
    }

    private fun back() = rule.onNodeWithContentDescription("Volver").performClick()

    /** Polls a condition while advancing Robolectric's clock (the engine thread runs as the clock moves). */
    private fun waitFor(timeoutMs: Long = 5_000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond()) return true
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(2)
        }
        return cond()
    }

    @Test
    fun everyHomeButtonOpensItsScreenAndComesBack() {
        goHome()
        shot("03_home")

        // Button label (upper-case, as SkateButton renders it) → a text only the destination screen shows.
        val destinations = listOf(
            "TRUCOS" to "ÍNDICE DE TRUCOS",
            "ESTADÍSTICAS" to "SESIONES",
            "LOGROS" to "/${AchievementCatalog.all.size}",
            "PERSONALIZAR" to "Color de tabla",
            "CALIBRAR" to "CALIBRACIÓN",
        )
        for ((i, pair) in destinations.withIndex()) {
            val (button, title) = pair
            rule.onNodeWithText(button).performScrollTo().performClick()
            waitForText(title, substring = true)
            shot("%02d_%s".format(4 + i, listOf("trucos", "estadisticas", "logros", "personalizar", "calibracion")[i]))
            back()
            waitForText("SESIÓN RÁPIDA")
        }

        rule.onNodeWithContentDescription("Ajustes").performScrollTo().performClick()
        waitForText("AJUSTES")
        shot("09_ajustes")
        back()
        waitForText("SESIÓN RÁPIDA")

        rule.onNodeWithText("TUTORIAL").performScrollTo().performClick()
        waitForText("SALTAR")
        shot("02_tutorial_1")
        rule.onNodeWithText("SIGUIENTE").performClick()
        waitForText("2 / 6")
        shot("02_tutorial_2")
        rule.onNodeWithText("SALTAR").performClick()
        waitForText("SESIÓN RÁPIDA")
    }

    @Test
    fun modeSelectionLeadsToChallengesSkateSetupAndSensorTest() {
        goHome()
        rule.onNodeWithText("JUGAR").performClick()
        waitForText("ELIGE MODO")
        shot("10_modos")
        // Card titles are upper-case; the second value is a text only the destination screen shows.
        for ((card, unique, name) in listOf(
            Triple("DESAFÍOS", "NIVEL 1", "11_desafios"),
            Triple("S.K.A.T.E.", "S.K.A.T.E. LOCAL", "12_skate"),
            Triple("PRUEBA DE SENSORES", "Haz un truco con giros cortos de muñeca y vuelve a plano.", "13_prueba_sensores"),
        )) {
            rule.onNodeWithText(card).performScrollTo().performClick()
            waitForText(unique)
            shot(name)
            back()
            waitForText("ELIGE MODO")
        }
        back()
        waitForText("SESIÓN RÁPIDA")
    }

    @Test
    fun doubleBackTapDuringTransitionNeverLeavesAnEmptyScreen() {
        goHome()
        rule.onNodeWithText("ESTADÍSTICAS").performScrollTo().performClick()
        waitForText("SESIONES")
        rule.mainClock.autoAdvance = false
        back()
        rule.mainClock.advanceTimeBy(60) // mid-transition: the stats screen is still on top
        back()
        rule.mainClock.autoAdvance = true
        waitForText("SESIÓN RÁPIDA")
        rule.waitForIdle()
        assertTrue("Home must still be shown after a double back tap", exists("SESIÓN RÁPIDA"))
    }

    @Test
    fun simulatedQuickSessionRecognizesATrickAndShowsResults() {
        goHome()
        rule.onNodeWithText("SESIÓN RÁPIDA").performScrollTo().performClick()
        waitForText("OLLIE")
        shot("14_partida")

        rule.onNodeWithText("OLLIE").performClick()
        // The engine thread consumes the simulated frames as (Robolectric's) clock advances.
        var landed = false
        for (i in 0 until 400) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(2)
            if (vm.game.state.value.tricksLanded > 0) { landed = true; break }
        }
        assertTrue("the simulated Ollie must be recognized by the engine", landed)
        rule.waitForIdle()
        shot("15_partida_truco")
        assertTrue(vm.game.state.value.score > 0)

        rule.onNodeWithContentDescription("Pausa").performClick()
        waitForText("TERMINAR Y VER RESULTADOS")
        shot("16_pausa")
        rule.onNodeWithText("TERMINAR Y VER RESULTADOS").performClick()
        waitForText("OTRA VEZ", 20_000)
        shot("17_resultados")
        val r = vm.result.value
        assertTrue("result must exist and be marked simulated", r != null && r.simulated)
    }

    @Test
    fun sensorTestScreenStopsTheSensorMonitorWhenTheAppGoesToBackground() {
        goHome()
        rule.onNodeWithText("JUGAR").performClick()
        waitForText("ELIGE MODO")
        rule.onNodeWithText("PRUEBA DE SENSORES").performScrollTo().performClick()
        waitForText("Haz un truco con giros cortos de muñeca y vuelve a plano.")
        val monitoring = { vm.game.state.value.let { it.running && it.mode == GameMode.MONITOR } }
        assertTrue("the sensor monitor runs while the screen is shown", waitFor { monitoring() })

        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED) // app covered / going to background: ON_PAUSE
        assertTrue("ON_PAUSE must stop the monitor (and its sensors)", waitFor { !vm.game.state.value.running })

        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertTrue("ON_RESUME must restart the monitor", waitFor { monitoring() })
        back()
        assertTrue("leaving the screen stops the monitor", waitFor { !vm.game.state.value.running })
    }

    @Test
    fun sensorTestRecordsATraceThatReplaysExactlyAndSharesIt() {
        goHome()
        rule.onNodeWithText("JUGAR").performClick()
        waitForText("ELIGE MODO")
        rule.onNodeWithText("PRUEBA DE SENSORES").performScrollTo().performClick()
        waitForText("Haz un truco con giros cortos de muñeca y vuelve a plano.")
        assertTrue(waitFor { vm.game.state.value.let { it.running && it.mode == GameMode.MONITOR } })

        rule.onNodeWithTag("rec-label-OLLIE").performClick()
        assertTrue("label selected", waitFor { vm.game.recorder.value.label == TrickId.OLLIE })
        rule.onNodeWithTag("rec-toggle").performClick()
        assertTrue("recording starts", waitFor { vm.game.recorder.value.recording })
        rule.onNodeWithTag("sim-OLLIE").performClick()
        assertTrue("the simulated gesture plays", waitFor(10_000) { vm.game.state.value.simulating })
        assertTrue("…and finishes", waitFor(10_000) { !vm.game.state.value.simulating })
        shot("13b_prueba_sensores_grabando")
        rule.onNodeWithTag("rec-toggle").performClick()
        assertTrue("the trace is saved", waitFor(10_000) { vm.game.recorder.value.savedPath != null })

        // The CSV the app wrote replays on a fresh engine with exactly the app's decisions.
        val rec = vm.game.recorder.value
        val file = java.io.File(rec.savedPath!!)
        val trace = TraceFormat.parse(file.readText())
        assertEquals("android", trace.header.source)
        assertTrue("recorded in simulation mode: it must say so", trace.header.simulated)
        assertEquals(TrickId.OLLIE, trace.header.label)
        assertEquals(1, rec.tricks)
        val report = TraceReplay.replay(trace)
        assertEquals(listOf(TrickId.OLLIE), report.recognized)
        assertEquals("replay must take exactly the app's decisions", true, report.matchesRecording)
        rule.waitForIdle()
        shot("13c_prueba_sensores_traza_guardada")

        // Share sheet: ACTION_SEND of a content:// URI from our FileProvider, read permission granted.
        rule.onNodeWithTag("rec-share").performScrollTo().performClick()
        val chooser = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull(send)
        assertEquals(Intent.ACTION_SEND, send!!.action)
        assertEquals("text/csv", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)
        assertEquals("content", uri?.scheme)
        assertEquals("com.skatemartin.app.traces", uri?.authority)
        back()
        assertTrue("leaving the screen stops the monitor", waitFor { !vm.game.state.value.running })
    }
}
