package com.skatemartin.app.game

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import com.skatemartin.app.audio.Haptic
import com.skatemartin.app.audio.Haptics
import com.skatemartin.app.audio.Sfx
import com.skatemartin.app.audio.SoundFx
import com.skatemartin.app.data.AppSettings
import com.skatemartin.app.sensors.SensorController
import com.skatemartin.engine.EngineSettings
import com.skatemartin.engine.SkateEngine
import com.skatemartin.engine.calibration.CalibrationResult
import com.skatemartin.engine.calibration.CalibrationSession
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.detection.DetectorEvent
import com.skatemartin.engine.detection.DetectorState
import com.skatemartin.engine.detection.RejectReason
import com.skatemartin.engine.detection.TrickFeatures
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.ChallengeDef
import com.skatemartin.engine.game.ChallengeTracker
import com.skatemartin.engine.game.SkateAttempt
import com.skatemartin.engine.game.SkateGame
import com.skatemartin.engine.game.SkateOutcome
import com.skatemartin.engine.game.SkateState
import com.skatemartin.engine.motion.MotionSnapshot
import com.skatemartin.engine.physics.BoardAnimator
import com.skatemartin.engine.physics.BoardPose
import com.skatemartin.engine.scoring.ScoreEngine
import com.skatemartin.engine.scoring.ScoreEvent
import com.skatemartin.engine.scoring.SessionSummary
import com.skatemartin.engine.sim.MotionSimulator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class GameMode(val labelEs: String) {
    FREE("Modo libre"),
    TRAINING("Entrenamiento"),
    CHALLENGE("Desafío"),
    TIMED("Sesión 60 s"),
    SKATE("S.K.A.T.E."),
    MONITOR("Prueba de sensores"),
}

data class SessionConfig(
    val mode: GameMode,
    val trainingTarget: TrickId? = null,
    val challenge: ChallengeDef? = null,
    val personalBest: Int = 0,
    val skatePlayers: List<String> = listOf("Jugador 1", "Jugador 2"),
    val skateLastLetterRetry: Boolean = true,
    val timeLimitSec: Int? = null,
)

data class TrickPopup(
    val id: Long,
    val name: String,
    val points: Int,
    val qualityEs: String,
    val perfect: Boolean,
    val simulated: Boolean,
    val comboSize: Int,
    val newTrick: Boolean,
    val confidence: Float,
)

data class HudMessage(val id: Long, val text: String, val kind: Kind) {
    enum class Kind { BAIL, SAFETY, INFO, SUCCESS, COMBO }
}

data class CalibrationUi(
    val capturing: Boolean = false,
    val progress: Float = 0f,
    val stillness: Float = 0f,
    val result: CalibrationResult? = null,
)

data class GameUiState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val finished: Boolean = false,
    val mode: GameMode = GameMode.FREE,
    val simulation: Boolean = false,
    val simulating: Boolean = false,
    val score: Int = 0,
    val comboCount: Int = 0,
    val comboMultiplier: Float = 1f,
    val comboPoints: Int = 0,
    val comboTimeLeft: Float = 0f,
    val popup: TrickPopup? = null,
    val message: HudMessage? = null,
    val timeLeftMs: Long? = null,
    val snapshot: MotionSnapshot = MotionSnapshot.EMPTY,
    val detectorState: DetectorState = DetectorState.ARMED,
    val liveAnglesDeg: FloatArray = FloatArray(3),
    val sampleRateHz: Float = 0f,
    val lastFeatures: TrickFeatures? = null,
    val lastRecognized: String? = null,
    val trainingTarget: TrickId? = null,
    val trainingAttempts: Int = 0,
    val trainingSuccess: Int = 0,
    val challenge: ChallengeDef? = null,
    val challengeProgress: Float = 0f,
    val challengeText: String = "",
    val challengeCompleted: Boolean = false,
    val challengeFailed: Boolean = false,
    val skate: SkateState? = null,
    val skateWaiting: Boolean = false,
    val skateLastOutcome: String? = null,
    val tricksLanded: Int = 0,
)

/** Final result handed to the app layer for persistence and the results screen. */
data class SessionOutcome(
    val config: SessionConfig,
    val summary: SessionSummary,
    val challengeCompleted: Boolean,
    val skateState: SkateState?,
)

/**
 * Orchestrates one game: SensorController → SkateEngine → ScoreEngine / challenges / S.K.A.T.E. →
 * BoardAnimator + sound + haptics, publishing [GameUiState]. All engine work runs on ONE dedicated
 * high-priority thread ("skate-engine"); the GL thread only reads the board pose under a lock.
 */
class GameController(
    private val sensors: SensorController,
    private val sfx: SoundFx,
    private val haptics: Haptics,
) {
    private val thread = HandlerThread("skate-engine", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val scope = CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher())

    val engine = SkateEngine()
    private val animator = BoardAnimator()
    private val animLock = Any()
    @Volatile private var liveWorld: Quat? = null

    private var settings = AppSettings()
    private var rotation = ScreenRotation.ROT_90
    private var config = SessionConfig(GameMode.FREE)
    private var score = ScoreEngine()
    private var challenge: ChallengeTracker? = null
    private var skate: SkateGame? = null
    private var startMs = 0L
    private var pausedAtMs = 0L
    private var pausedTotalMs = 0L
    private var tickJob: Job? = null
    private var simJob: Job? = null
    private var lastUiNs = 0L
    private var idCounter = 0L
    private var calibrationSession: CalibrationSession? = null
    private var calibrationDone: ((CalibrationResult) -> Unit)? = null
    private val simulator = MotionSimulator(SystemClock.elapsedRealtime())
    private val rnd = Random(SystemClock.elapsedRealtime())

    private val _state = MutableStateFlow(GameUiState())
    val state: StateFlow<GameUiState> = _state.asStateFlow()
    private val _calibration = MutableStateFlow(CalibrationUi())
    val calibration: StateFlow<CalibrationUi> = _calibration.asStateFlow()

    val sensorAvailability get() = sensors.availability
    val isCalibrated: Boolean get() = engine.calibration != null

    private fun now() = SystemClock.elapsedRealtime()

    /** Called by the renderer on the GL thread every frame. */
    fun pose(nowMs: Long): BoardPose = synchronized(animLock) { animator.update(nowMs, liveWorld) }

    fun applySettings(s: AppSettings, screenRotation: ScreenRotation) = scope.launch {
        settings = s
        rotation = screenRotation
        engine.settings = EngineSettings(
            stance = s.stance, screenRotation = screenRotation, invertFlip = s.invertFlip,
            invertShove = s.invertShove, sensitivity = s.sensitivity, difficulty = s.difficulty,
        )
        synchronized(animLock) {
            animator.stance = s.stance
            animator.sensitivity = s.sensitivity
        }
        sfx.enabled = s.sound
        haptics.enabled = s.haptics
    }

    private val useSimulation: Boolean
        get() = settings.simulation || !sensors.availability.canPlayWithSensors

    // ------------------------------------------------------------------ calibration
    fun startCalibration(onDone: (CalibrationResult) -> Unit) = scope.launch {
        stopSensorsInternal()
        calibrationDone = onDone
        _calibration.value = CalibrationUi(capturing = true)
        if (!sensors.availability.canPlayWithSensors) {
            val r = CalibrationSession(hasGyroscope = sensors.availability.gyroscope, hasAccelerometer = sensors.availability.accelerometer).result()
            _calibration.value = CalibrationUi(result = r)
            onDone(r)
            return@launch
        }
        val session = engine.newCalibrationSession(1500, sensors.availability.gyroscope, sensors.availability.accelerometer)
        calibrationSession = session
        sensors.start(handler) { onFrame(it, false) }
        // Safety timeout: if no frames arrive, report TOO_FEW_SAMPLES (only for THIS capture).
        delay(4000)
        if (calibrationSession === session) finishCalibration(session)
    }

    /** Neutral calibration for simulation mode. */
    fun useNeutralCalibration() = scope.launch {
        engine.applyCalibration(CalibrationResult.NEUTRAL)
        _calibration.value = CalibrationUi(result = CalibrationResult.NEUTRAL)
    }

    private fun finishCalibration(cs: CalibrationSession) {
        calibrationSession = null
        val r = cs.result()
        if (r.ok) engine.applyCalibration(r)
        _calibration.value = CalibrationUi(result = r)
        stopSensorsInternal()
        calibrationDone?.invoke(r)
        calibrationDone = null
    }

    // ------------------------------------------------------------------ sessions
    fun startSession(cfg: SessionConfig) = scope.launch {
        stopSensorsInternal()
        simJob?.cancel()
        config = cfg
        score = ScoreEngine(startMs = now())
        challenge = cfg.challenge?.let { ChallengeTracker(it, cfg.personalBest) }
        skate = if (cfg.mode == GameMode.SKATE) SkateGame(cfg.skatePlayers, lastLetterRetry = cfg.skateLastLetterRetry) else null
        startMs = now()
        pausedTotalMs = 0
        engine.reset()
        if (engine.calibration == null) engine.applyCalibration(CalibrationResult.NEUTRAL)
        val limit = cfg.timeLimitSec ?: cfg.challenge?.timeLimitSec
        _state.value = GameUiState(
            running = true, mode = cfg.mode, simulation = useSimulation,
            timeLeftMs = limit?.let { it * 1000L },
            trainingTarget = cfg.trainingTarget,
            challenge = cfg.challenge,
            challengeText = challenge?.progressTextEs ?: "",
            skate = skate?.state,
        )
        if (!useSimulation) sensors.start(handler) { onFrame(it, false) }
        tickJob?.cancel()
        tickJob = scope.launch { tickLoop(limit) }
    }

    fun setTrainingTarget(t: TrickId?) = scope.launch {
        config = config.copy(trainingTarget = t)
        _state.update { it.copy(trainingTarget = t, trainingAttempts = 0, trainingSuccess = 0) }
    }

    fun pause() = scope.launch {
        if (!_state.value.running || _state.value.paused) return@launch
        pausedAtMs = now()
        stopSensorsInternal()
        simJob?.cancel()
        _state.update { it.copy(paused = true, simulating = false) }
    }

    fun resume() = scope.launch {
        if (!_state.value.paused) return@launch
        pausedTotalMs += now() - pausedAtMs
        engine.reset()
        if (!useSimulation) sensors.start(handler) { onFrame(it, false) }
        _state.update { it.copy(paused = false) }
    }

    /** S.K.A.T.E.: next player is holding the phone and ready. */
    fun skateReady() = scope.launch {
        engine.reset()
        _state.update { it.copy(skateWaiting = false, skateLastOutcome = null) }
    }

    /** Stops the session and returns the outcome (null if nothing was running). */
    fun stopSession(onResult: (SessionOutcome?) -> Unit) = scope.launch {
        val st = _state.value
        tickJob?.cancel(); simJob?.cancel()
        stopSensorsInternal()
        if (!st.running) {
            onResult(null); return@launch
        }
        val summary = score.finish(now())
        val outcome = SessionOutcome(config, summary, challenge?.completed == true, skate?.state)
        _state.update { it.copy(running = false, paused = false, finished = true, simulating = false) }
        onResult(outcome)
    }

    /** Sensor monitor for the calibration test screen (detection on, no scoring). */
    fun startMonitor() = scope.launch {
        stopSensorsInternal()
        config = SessionConfig(GameMode.MONITOR)
        score = ScoreEngine(startMs = now())
        engine.reset()
        _state.value = GameUiState(running = true, mode = GameMode.MONITOR, simulation = useSimulation)
        if (!useSimulation) sensors.start(handler) { onFrame(it, false) }
    }

    fun stopMonitor() = scope.launch {
        if (config.mode == GameMode.MONITOR) {
            stopSensorsInternal()
            simJob?.cancel()
            _state.value = GameUiState()
        }
    }

    // ------------------------------------------------------------------ simulation
    /** Feeds a simulated gesture through the SAME pipeline, in real time. Results are flagged SIMULADO. */
    fun simulateTrick(trick: TrickId, intensity: Float = 0.95f + rnd.nextFloat() * 0.2f) = scope.launch {
        val st = _state.value
        if (!st.running || st.paused || st.skateWaiting || simJob?.isActive == true) return@launch
        simJob = scope.launch {
            _state.update { it.copy(simulating = true) }
            val startNs = SystemClock.elapsedRealtimeNanos()
            val frames = simulator.generate(trick, engine.mapper, startNs = startNs, intensity = intensity)
            for (f in frames) {
                val waitMs = (f.timestampNs - SystemClock.elapsedRealtimeNanos()) / 1_000_000
                if (waitMs > 0) delay(waitMs)
                if (!isActive) break
                onFrame(f, true)
            }
            _state.update { it.copy(simulating = false) }
        }
    }

    // ------------------------------------------------------------------ frame pipeline (engine thread)
    private fun onFrame(frame: SensorFrame, simulated: Boolean) {
        calibrationSession?.let { cs ->
            cs.add(frame)
            _calibration.value = CalibrationUi(capturing = true, progress = cs.progress, stillness = (1f - cs.currentGyroStd / 0.2f).coerceIn(0f, 1f))
            if (cs.isComplete) finishCalibration(cs)
            return
        }
        val st = _state.value
        if (!st.running || st.paused) return
        val out = engine.process(frame, simulated)
        if (!simulated) liveWorld = engine.relativeWorldRotation()
        val ignoreEvents = st.skateWaiting
        if (!ignoreEvents) for (e in out.events) handleEvent(e)
        val nowNs = SystemClock.elapsedRealtimeNanos()
        if (nowNs - lastUiNs > 33_000_000L) {
            lastUiNs = nowNs
            _state.update {
                it.copy(
                    snapshot = out.snapshot,
                    detectorState = engine.detectorState,
                    liveAnglesDeg = engine.detector.liveAnglesDeg(),
                    sampleRateHz = engine.sampleRate.rateHz,
                )
            }
        }
    }

    private fun handleEvent(e: DetectorEvent) {
        val t = now()
        when (e) {
            is DetectorEvent.Pop -> {
                synchronized(animLock) { animator.onPop(t) }
                sfx.play(Sfx.POP); haptics.play(Haptic.POP)
            }
            is DetectorEvent.Recognized -> {
                synchronized(animLock) { animator.onRecognized(e.result.trick, t) }
                sfx.play(Sfx.FLIP)
                _state.update { it.copy(lastFeatures = e.result.features, lastRecognized = e.result.trick.displayName) }
            }
            is DetectorEvent.Rejected -> {
                synchronized(animLock) { animator.onRejected(t) }
                _state.update { it.copy(lastFeatures = e.features ?: it.lastFeatures) }
                if (e.reason == RejectReason.FREE_FALL) {
                    haptics.play(Haptic.WARNING)
                    message(e.reason.messageEs, HudMessage.Kind.SAFETY)
                }
                if (config.mode == GameMode.MONITOR) {
                    if (e.reason != RejectReason.FREE_FALL) message(e.reason.messageEs, HudMessage.Kind.INFO)
                    return
                }
                if (e.reason.isBail) {
                    if (config.mode == GameMode.TRAINING) _state.update { it.copy(trainingAttempts = it.trainingAttempts + 1) }
                    applyScore(score.onRejected(e.reason, t, e.simulated))
                    skateAttempt(SkateAttempt(null, false, 0f, e.simulated))
                } else if (e.reason != RejectReason.FREE_FALL) {
                    message(e.reason.messageEs, HudMessage.Kind.INFO)
                }
            }
            is DetectorEvent.Landed -> {
                val r = e.result
                synchronized(animLock) { animator.onLanded(r.landed, t) }
                if (config.mode == GameMode.MONITOR) {
                    message("${r.trick.displayName} · ${r.qualityLabel.labelEs}${if (r.simulated) " · SIMULADO" else ""}", HudMessage.Kind.INFO)
                    if (r.landed) sfx.play(Sfx.LAND)
                    return
                }
                if (r.landed) {
                    sfx.play(if (r.quality >= 0.88f) Sfx.PERFECT else Sfx.LAND)
                    haptics.play(if (r.quality >= 0.88f) Haptic.PERFECT else Haptic.LAND)
                }
                if (config.mode == GameMode.TRAINING) {
                    val target = config.trainingTarget
                    _state.update {
                        it.copy(
                            trainingAttempts = it.trainingAttempts + 1,
                            trainingSuccess = it.trainingSuccess + if (r.landed && (target == null || target == r.trick)) 1 else 0,
                        )
                    }
                }
                applyScore(score.onLanded(r, t))
                skateAttempt(SkateAttempt(r.trick, r.landed, r.quality, r.simulated))
            }
        }
    }

    private fun applyScore(events: List<ScoreEvent>) {
        for (ev in events) {
            when (ev) {
                is ScoreEvent.TrickScored -> {
                    val s = ev.scored
                    _state.update {
                        it.copy(
                            popup = TrickPopup(
                                ++idCounter, s.trick.displayName, s.points, s.result.qualityLabel.labelEs, s.perfect,
                                s.result.simulated, ev.combo.size, s.newTrickBonus > 0, s.result.confidence,
                            ),
                            tricksLanded = it.tricksLanded + 1,
                        )
                    }
                    if (ev.combo.size >= 2) { sfx.play(Sfx.COMBO); haptics.play(Haptic.COMBO) }
                }
                is ScoreEvent.ComboBanked -> if (ev.combo.size >= 2) {
                    message("COMBO x${"%.2f".format(ev.combo.multiplier)}  +${ev.banked}", HudMessage.Kind.COMBO)
                }
                is ScoreEvent.Bailed -> {
                    sfx.play(Sfx.BAIL); haptics.play(Haptic.BAIL)
                    message("BAIL · ${ev.reasonEs}${if (ev.penalty > 0) "  −${ev.penalty}" else ""}", HudMessage.Kind.BAIL)
                }
            }
            challenge?.let { c ->
                if (c.onScoreEvent(ev, score.displayScore)) onChallengeCompleted()
            }
        }
        publishScore()
    }

    private fun onChallengeCompleted() {
        sfx.play(Sfx.SUCCESS); haptics.play(Haptic.PERFECT)
        message("¡DESAFÍO COMPLETADO!", HudMessage.Kind.SUCCESS)
        scope.launch {
            delay(1800)
            if (_state.value.running && config.mode == GameMode.CHALLENGE) stopSession { o -> pendingOutcome?.invoke(o) }
        }
    }

    /** The app layer registers here to receive outcomes of sessions that end by themselves (timer/challenge). */
    @Volatile var pendingOutcome: ((SessionOutcome?) -> Unit)? = null

    private fun skateAttempt(a: SkateAttempt) {
        val g = skate ?: return
        if (g.state.winnerIndex != null) return
        val rec = g.submit(a)
        val outcomeText = when (rec.outcome) {
            SkateOutcome.SET_TRICK -> "${g.state.players[rec.playerIndex].name} marca ${rec.target?.displayName}"
            SkateOutcome.SET_FAILED -> "${g.state.players[rec.playerIndex].name} falla al marcar"
            SkateOutcome.MATCHED -> "${g.state.players[rec.playerIndex].name} lo iguala"
            SkateOutcome.MATCH_FAILED_RETRY -> "Fallo: queda un intento"
            SkateOutcome.MATCH_FAILED_LETTER -> "${g.state.players[rec.playerIndex].name} se lleva la ${rec.lettersAfter.last()}"
            SkateOutcome.GAME_WON -> "¡${g.state.players[g.state.winnerIndex ?: 0].name} gana!"
        }
        when (rec.outcome) {
            SkateOutcome.MATCH_FAILED_LETTER -> sfx.play(Sfx.LETTER)
            SkateOutcome.GAME_WON -> sfx.play(Sfx.SUCCESS)
            else -> Unit
        }
        _state.update { it.copy(skate = g.state, skateWaiting = rec.outcome != SkateOutcome.GAME_WON, skateLastOutcome = outcomeText) }
        if (rec.outcome == SkateOutcome.GAME_WON) {
            scope.launch {
                delay(1500)
                if (_state.value.running) stopSession { o -> pendingOutcome?.invoke(o) }
            }
        }
    }

    private fun publishScore() {
        val c = score.combo
        _state.update {
            it.copy(
                score = score.displayScore,
                comboCount = c?.size ?: 0,
                comboMultiplier = c?.multiplier ?: 1f,
                comboPoints = c?.points ?: 0,
                challengeProgress = challenge?.progress ?: 0f,
                challengeText = challenge?.progressTextEs ?: "",
                challengeCompleted = challenge?.completed == true,
                challengeFailed = challenge?.failed == true,
            )
        }
    }

    private fun message(text: String, kind: HudMessage.Kind) {
        _state.update { it.copy(message = HudMessage(++idCounter, text, kind)) }
    }

    private suspend fun tickLoop(limitSec: Int?) {
        while (scope.isActive) {
            delay(100)
            val st = _state.value
            if (!st.running) break
            if (st.paused) continue
            val t = now()
            val events = score.tick(t)
            if (events.isNotEmpty()) applyScore(events)
            challenge?.onScoreChanged(score.displayScore)?.let { if (it) onChallengeCompleted() }
            val left = limitSec?.let { it * 1000L - (t - startMs - pausedTotalMs) }
            _state.update { it.copy(comboTimeLeft = score.comboTimeLeft(t), timeLeftMs = left?.coerceAtLeast(0)) }
            if (left != null && left <= 0) {
                challenge?.onTimeUp()
                publishScore()
                stopSession { o -> pendingOutcome?.invoke(o) }
                break
            }
        }
    }

    private fun stopSensorsInternal() {
        if (sensors.running) sensors.stop()
        liveWorld = null
    }

    fun release() {
        scope.launch { stopSensorsInternal() }
        scope.cancel()
        thread.quitSafely()
        sfx.release()
    }
}
