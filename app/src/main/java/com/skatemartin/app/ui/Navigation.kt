package com.skatemartin.app.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.skatemartin.app.AppViewModel
import com.skatemartin.app.game.GameMode
import com.skatemartin.app.game.SessionConfig
import com.skatemartin.app.ui.screens.AchievementsScreen
import com.skatemartin.app.ui.screens.CalibrationScreen
import com.skatemartin.app.ui.screens.ChallengesScreen
import com.skatemartin.app.ui.screens.CustomizeScreen
import com.skatemartin.app.ui.screens.GameScreen
import com.skatemartin.app.ui.screens.HomeScreen
import com.skatemartin.app.ui.screens.ModeSelectScreen
import com.skatemartin.app.ui.screens.ResultsScreen
import com.skatemartin.app.ui.screens.SensorTestScreen
import com.skatemartin.app.ui.screens.SettingsScreen
import com.skatemartin.app.ui.screens.SkateSetupScreen
import com.skatemartin.app.ui.screens.SplashScreen
import com.skatemartin.app.ui.screens.StatsScreen
import com.skatemartin.app.ui.screens.TrickDetailScreen
import com.skatemartin.app.ui.screens.TrickIndexScreen
import com.skatemartin.app.ui.screens.TutorialScreen
import com.skatemartin.app.ui.theme.Skate
import com.skatemartin.engine.detection.TrickId

object Routes {
    const val SPLASH = "splash"
    const val TUTORIAL = "tutorial"
    const val HOME = "home"
    const val MODES = "modes"
    const val CHALLENGES = "challenges"
    const val SKATE_SETUP = "skate_setup"
    const val CALIBRATION = "calibration?next={next}"
    const val SENSOR_TEST = "sensor_test"
    const val GAME = "game"
    const val RESULTS = "results"
    const val STATS = "stats"
    const val TRICKS = "tricks"
    const val TRICK = "trick/{id}"
    const val ACHIEVEMENTS = "achievements"
    const val CUSTOMIZE = "customize"
    const val SETTINGS = "settings"

    fun calibration(next: String) = "calibration?next=$next"
    fun trick(t: TrickId) = "trick/${t.name}"
}

/**
 * True when the current destination is settled (RESUMED), i.e. not in the middle of a transition. User taps that
 * arrive during a transition (double taps) are ignored, so a screen is never opened twice and a double "back"
 * can never pop the root destination and leave an empty screen.
 */
fun NavHostController.isSettled(): Boolean = currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED

/** User-initiated navigation (ignored during transitions). */
fun NavHostController.go(route: String, builder: NavOptionsBuilder.() -> Unit = {}) {
    if (isSettled()) navigate(route, builder)
}

/** User-initiated "back" (ignored during transitions; never pops the root destination). */
fun NavHostController.back() {
    if (isSettled() && previousBackStackEntry != null) popBackStack()
}

/** Starts a session, going through calibration first when real sensors are used and not calibrated. */
fun NavHostController.play(vm: AppViewModel, cfg: SessionConfig) {
    if (!isSettled()) return
    vm.prepareSession(cfg)
    if (vm.needsCalibration()) navigate(Routes.calibration("game")) else navigate(Routes.GAME)
}

@Composable
fun SkateNavHost(vm: AppViewModel) {
    val nav = rememberNavController()
    Box(Modifier.fillMaxSize().background(Skate.colors.bg)) {
        NavHost(
            navController = nav,
            startDestination = Routes.SPLASH,
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(160)) },
        ) {
            composable(Routes.SPLASH) {
                SplashScreen(onDone = {
                    // onDone can come from the timer and from a tap: navigate only once.
                    if (nav.currentBackStackEntry?.destination?.route == Routes.SPLASH) {
                        val next = if (vm.settings.value.tutorialSeen) Routes.HOME else Routes.TUTORIAL
                        nav.navigate(next) { popUpTo(Routes.SPLASH) { inclusive = true } }
                    }
                })
            }
            composable(Routes.TUTORIAL) {
                TutorialScreen(vm, onFinish = onFinish@{ calibrate ->
                    if (!nav.isSettled()) return@onFinish
                    vm.updateSettings { it.copy(tutorialSeen = true) }
                    val wasFirstRun = nav.previousBackStackEntry == null
                    if (wasFirstRun) nav.navigate(Routes.HOME) { popUpTo(Routes.TUTORIAL) { inclusive = true } } else nav.popBackStack()
                    if (calibrate) nav.navigate(Routes.calibration("back"))
                })
            }
            composable(Routes.HOME) {
                HomeScreen(
                    vm,
                    onPlay = { nav.go(Routes.MODES) },
                    onQuickPlay = { nav.play(vm, SessionConfig(GameMode.FREE)) },
                    onNavigate = { nav.go(it) },
                )
            }
            composable(Routes.MODES) {
                ModeSelectScreen(
                    vm,
                    onBack = { nav.back() },
                    onStart = { cfg -> nav.play(vm, cfg) },
                    onChallenges = { nav.go(Routes.CHALLENGES) },
                    onSkate = { nav.go(Routes.SKATE_SETUP) },
                    onSensorTest = { nav.go(Routes.SENSOR_TEST) },
                )
            }
            composable(Routes.CHALLENGES) {
                ChallengesScreen(vm, onBack = { nav.back() }, onStart = { cfg -> nav.play(vm, cfg) })
            }
            composable(Routes.SKATE_SETUP) {
                SkateSetupScreen(vm, onBack = { nav.back() }, onStart = { cfg -> nav.play(vm, cfg) })
            }
            composable(
                Routes.CALIBRATION,
                arguments = listOf(navArgument("next") { type = NavType.StringType; defaultValue = "back" }),
            ) { entry ->
                val next = entry.arguments?.getString("next") ?: "back"
                CalibrationScreen(
                    vm,
                    onBack = { nav.back() },
                    onContinue = {
                        if (next == "game") nav.go(Routes.GAME) { popUpTo(Routes.CALIBRATION) { inclusive = true } } else nav.back()
                    },
                    onTest = { nav.go(Routes.SENSOR_TEST) },
                )
            }
            composable(Routes.SENSOR_TEST) {
                SensorTestScreen(vm, onBack = { nav.back() }, onRecalibrate = { nav.go(Routes.calibration("back")) })
            }
            composable(Routes.GAME) {
                GameScreen(
                    vm,
                    onFinished = { nav.navigate(Routes.RESULTS) { popUpTo(Routes.GAME) { inclusive = true } } },
                    onExit = { nav.back() },
                    onRecalibrate = { nav.go(Routes.calibration("back")) },
                )
            }
            composable(Routes.RESULTS) {
                ResultsScreen(
                    vm,
                    onAgain = { nav.go(Routes.GAME) { popUpTo(Routes.RESULTS) { inclusive = true } } },
                    onHome = { if (nav.isSettled() && !nav.popBackStack(Routes.HOME, inclusive = false)) nav.navigate(Routes.HOME) },
                    onStats = { nav.go(Routes.STATS) },
                )
            }
            composable(Routes.STATS) { StatsScreen(vm, onBack = { nav.back() }) }
            composable(Routes.TRICKS) { TrickIndexScreen(vm, onBack = { nav.back() }, onOpen = { nav.go(Routes.trick(it)) }) }
            composable(Routes.TRICK, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val trick = TrickId.byName(entry.arguments?.getString("id") ?: "") ?: TrickId.OLLIE
                TrickDetailScreen(
                    vm, trick,
                    onBack = { nav.back() },
                    onTrain = { nav.play(vm, SessionConfig(GameMode.TRAINING, trainingTarget = trick)) },
                )
            }
            composable(Routes.ACHIEVEMENTS) { AchievementsScreen(vm, onBack = { nav.back() }) }
            composable(Routes.CUSTOMIZE) { CustomizeScreen(vm, onBack = { nav.back() }) }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    vm,
                    onBack = { nav.back() },
                    onCalibrate = { nav.go(Routes.calibration("back")) },
                    onTutorial = { nav.go(Routes.TUTORIAL) },
                    onSensorTest = { nav.go(Routes.SENSOR_TEST) },
                )
            }
        }
    }
}
