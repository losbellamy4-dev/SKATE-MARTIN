package com.skatemartin.app

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skatemartin.app.data.AppSettings
import com.skatemartin.app.data.ProfileRepository
import com.skatemartin.app.data.SessionEntity
import com.skatemartin.app.game.GameMode
import com.skatemartin.app.game.SessionConfig
import com.skatemartin.app.game.SessionOutcome
import com.skatemartin.app.render.DemoBoard
import com.skatemartin.engine.calibration.CalibrationResult
import com.skatemartin.engine.core.ScreenRotation
import com.skatemartin.engine.game.AchievementCatalog
import com.skatemartin.engine.game.AchievementDef
import com.skatemartin.engine.game.BoardLoadout
import com.skatemartin.engine.game.ChallengeDef
import com.skatemartin.engine.game.CustomItem
import com.skatemartin.engine.game.CustomizationCatalog
import com.skatemartin.engine.game.ProfileStats
import com.skatemartin.engine.game.Progression
import com.skatemartin.engine.game.SkateState
import com.skatemartin.engine.scoring.SessionSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** Everything the results screen shows about the session that just ended. */
data class ResultUi(
    val mode: GameMode,
    val summary: SessionSummary,
    val xpGained: Int,
    val levelBefore: Int,
    val levelAfter: Int,
    val xpAfter: Int,
    val newRecord: Boolean,
    val previousBest: Int,
    val newAchievements: List<AchievementDef>,
    val newUnlocks: List<CustomItem>,
    val challenge: ChallengeDef?,
    val challengeCompleted: Boolean,
    val skate: SkateState?,
) {
    val simulated: Boolean get() = summary.simulated
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as SkateApp).container
    val game = c.game
    val sensorAvailability = c.sensors.availability

    val settings: StateFlow<AppSettings> = c.settings.settings
    val profile: StateFlow<ProfileStats> = c.profile.profile.stateIn(viewModelScope, SharingStarted.Eagerly, ProfileStats())
    val loadout: StateFlow<BoardLoadout> = c.profile.loadout.stateIn(viewModelScope, SharingStarted.Eagerly, BoardLoadout())
    val sessions: StateFlow<List<SessionEntity>> = c.profile.sessions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val rotation = MutableStateFlow(ScreenRotation.ROT_90)
    private val _result = MutableStateFlow<ResultUi?>(null)
    val result: StateFlow<ResultUi?> = _result.asStateFlow()

    /** Showcase board used by the menus. */
    val demo = DemoBoard()

    private var pendingSession: SessionConfig = SessionConfig(GameMode.FREE)
    val pending: SessionConfig get() = pendingSession

    init {
        game.pendingOutcome = { o -> handleOutcome(o) }
        viewModelScope.launch {
            combine(settings, rotation) { s, r -> s to r }.collect { (s, r) ->
                game.applySettings(s, r)
                demo.setStance(s.stance)
            }
        }
    }

    val useSimulation: Boolean get() = settings.value.simulation || !sensorAvailability.canPlayWithSensors

    fun needsCalibration(): Boolean = !useSimulation && !game.isCalibrated

    /** Share-sheet intent for a sensor trace saved by the recorder (docs/TRACES.md). */
    fun traceShareIntent(path: String): Intent = c.traces.shareIntent(File(path))

    fun updateSettings(transform: (AppSettings) -> AppSettings) = c.settings.update(transform)

    fun setScreenRotation(r: ScreenRotation) { rotation.value = r }

    fun isUnlocked(item: CustomItem) = CustomizationCatalog.isUnlocked(item, profile.value)

    fun select(item: CustomItem) {
        if (!isUnlocked(item)) return
        viewModelScope.launch { c.profile.saveLoadout(loadout.value.with(item)) }
    }

    fun prepareSession(cfg: SessionConfig) {
        pendingSession = cfg
        _result.value = null
    }

    fun startPendingSession() {
        game.startSession(pendingSession.copy(personalBest = profile.value.bestScore))
    }

    /** @param save false = leave without recording the session. */
    fun stopSession(save: Boolean) {
        game.stopSession { o -> if (save) handleOutcome(o) }
    }

    fun onCalibrated(r: CalibrationResult) {
        if (!r.ok) return
        viewModelScope.launch {
            val p = c.profile.currentProfile()
            c.profile.saveProfile(p.copy(calibrations = p.calibrations + 1))
        }
    }

    fun resetProgress() {
        viewModelScope.launch {
            c.profile.resetAll()
            c.settings.reset()
            _result.value = null
        }
    }

    private fun handleOutcome(o: SessionOutcome?) {
        if (o == null || o.config.mode == GameMode.MONITOR) return
        viewModelScope.launch {
            val s = o.summary
            val before = c.profile.currentProfile()
            val reward = if (o.challengeCompleted) o.config.challenge?.rewardXp ?: 0 else 0
            val challengeXp = if (s.simulated) reward / 4 else reward
            val xp = Progression.sessionXp(s, challengeXp)
            var after = before.withSession(s, xp)
            if (!s.simulated) {
                val ch = o.config.challenge
                if (o.challengeCompleted && ch != null) after = after.copy(challengesCompleted = after.challengesCompleted + ch.id)
                if (o.config.mode == GameMode.SKATE && o.skateState?.winnerIndex != null) after = after.copy(skateGames = after.skateGames + 1)
            }
            val newAch = AchievementCatalog.newlyUnlocked(after)
            if (newAch.isNotEmpty()) after = after.copy(achievements = after.achievements + newAch.map { it.id })
            val unlocks = CustomizationCatalog.items.filter { !CustomizationCatalog.isUnlocked(it, before) && CustomizationCatalog.isUnlocked(it, after) }
            c.profile.saveProfile(after)
            c.profile.addSession(
                SessionEntity(
                    startedAt = System.currentTimeMillis() - s.durationMs,
                    mode = o.config.mode.name,
                    score = s.score,
                    tricksLanded = s.tricksLanded,
                    attempts = s.attempts,
                    bails = s.bails,
                    bestComboPoints = s.bestComboPoints,
                    bestComboTricks = s.bestComboTricks,
                    perfectCount = s.perfectCount,
                    durationMs = s.durationMs,
                    simulated = s.simulated,
                    xpGained = xp,
                    trickCountsJson = ProfileRepository.countsToJson(s.trickCounts),
                    challengeId = o.config.challenge?.id,
                    challengeCompleted = o.challengeCompleted && !s.simulated,
                ),
            )
            _result.value = ResultUi(
                mode = o.config.mode, summary = s, xpGained = xp,
                levelBefore = before.level, levelAfter = after.level, xpAfter = after.xp,
                newRecord = !s.simulated && s.score > before.bestScore && s.score > 0, previousBest = before.bestScore,
                newAchievements = newAch, newUnlocks = unlocks,
                challenge = o.config.challenge, challengeCompleted = o.challengeCompleted,
                skate = o.skateState,
            )
        }
    }

    override fun onCleared() {
        game.pendingOutcome = null
        super.onCleared()
    }
}
