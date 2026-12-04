package com.skatemartin.engine.game

import com.skatemartin.engine.detection.TrickId

enum class SkatePhase { SET, MATCH, GAME_OVER }
enum class SkateRole(val labelEs: String) { SETTER("Marca"), MATCHER("Responde") }

enum class SkateOutcome(val labelEs: String) {
    SET_TRICK("Truco marcado"),
    SET_FAILED("Falla al marcar: cambia el turno"),
    MATCHED("Igualado"),
    MATCH_FAILED_RETRY("Fallo: último intento"),
    MATCH_FAILED_LETTER("Fallo: letra"),
    GAME_WON("Fin de la partida"),
}

/** One attempt in S.K.A.T.E.: the trick recognized (null if none) and whether it was landed cleanly. */
data class SkateAttempt(val trick: TrickId?, val landed: Boolean, val quality: Float = 0f, val simulated: Boolean = false)

data class SkatePlayer(val name: String, val letters: Int = 0)

data class SkateTurnRecord(
    val turn: Int,
    val playerIndex: Int,
    val role: SkateRole,
    val attempt: SkateAttempt,
    val target: TrickId?,
    val outcome: SkateOutcome,
    val lettersAfter: String,
)

data class SkateState(
    val players: List<SkatePlayer>,
    val word: String,
    val phase: SkatePhase,
    val setterIndex: Int,
    val activeIndex: Int,
    val targetTrick: TrickId?,
    val attemptsLeft: Int,
    val history: List<SkateTurnRecord>,
    val winnerIndex: Int?,
) {
    fun lettersOf(i: Int): String = word.take(players[i].letters)
    val activePlayer: SkatePlayer get() = players[activeIndex]
    val activeRole: SkateRole get() = if (phase == SkatePhase.MATCH) SkateRole.MATCHER else SkateRole.SETTER
}

/**
 * Local 2-player S.K.A.T.E. (pass the phone). Original implementation of the classic playground rules:
 * the setter lands a trick, the other player must match it or takes a letter; a failed set passes the
 * setter role. Optional "last letter, two attempts" rule. First to spell the word loses.
 */
class SkateGame(
    names: List<String>,
    val word: String = "SKATE",
    val lastLetterRetry: Boolean = true,
    val minQuality: Float = 0f,
) {
    init { require(names.size == 2) { "S.K.A.T.E. local se juega entre 2 jugadores" } }

    private val initialNames = names.map { it.ifBlank { "Jugador" } }
    var state: SkateState = initialState()
        private set

    private fun initialState() = SkateState(
        players = initialNames.map { SkatePlayer(it) }, word = word, phase = SkatePhase.SET,
        setterIndex = 0, activeIndex = 0, targetTrick = null, attemptsLeft = 1,
        history = emptyList(), winnerIndex = null,
    )

    fun reset() { state = initialState() }

    private fun valid(a: SkateAttempt) = a.trick != null && a.landed && a.quality >= minQuality

    fun submit(attempt: SkateAttempt): SkateTurnRecord {
        val s = state
        check(s.phase != SkatePhase.GAME_OVER) { "La partida ha terminado" }
        val turn = s.history.size + 1
        val other = 1 - s.activeIndex
        val record: SkateTurnRecord
        when (s.phase) {
            SkatePhase.SET -> {
                if (valid(attempt)) {
                    val matcherLetters = s.players[other].letters
                    val attempts = if (lastLetterRetry && matcherLetters == word.length - 1) 2 else 1
                    record = SkateTurnRecord(turn, s.activeIndex, SkateRole.SETTER, attempt, attempt.trick, SkateOutcome.SET_TRICK, s.lettersOf(s.activeIndex))
                    state = s.copy(phase = SkatePhase.MATCH, activeIndex = other, targetTrick = attempt.trick, attemptsLeft = attempts, history = s.history + record)
                } else {
                    record = SkateTurnRecord(turn, s.activeIndex, SkateRole.SETTER, attempt, null, SkateOutcome.SET_FAILED, s.lettersOf(s.activeIndex))
                    state = s.copy(setterIndex = other, activeIndex = other, targetTrick = null, attemptsLeft = 1, history = s.history + record)
                }
            }
            SkatePhase.MATCH -> {
                val matched = valid(attempt) && attempt.trick == s.targetTrick
                if (matched) {
                    record = SkateTurnRecord(turn, s.activeIndex, SkateRole.MATCHER, attempt, s.targetTrick, SkateOutcome.MATCHED, s.lettersOf(s.activeIndex))
                    state = s.copy(phase = SkatePhase.SET, activeIndex = s.setterIndex, targetTrick = null, attemptsLeft = 1, history = s.history + record)
                } else if (s.attemptsLeft > 1) {
                    record = SkateTurnRecord(turn, s.activeIndex, SkateRole.MATCHER, attempt, s.targetTrick, SkateOutcome.MATCH_FAILED_RETRY, s.lettersOf(s.activeIndex))
                    state = s.copy(attemptsLeft = s.attemptsLeft - 1, history = s.history + record)
                } else {
                    val players = s.players.toMutableList()
                    val p = players[s.activeIndex]
                    players[s.activeIndex] = p.copy(letters = p.letters + 1)
                    val lost = players[s.activeIndex].letters >= word.length
                    val letters = word.take(players[s.activeIndex].letters)
                    record = SkateTurnRecord(
                        turn, s.activeIndex, SkateRole.MATCHER, attempt, s.targetTrick,
                        if (lost) SkateOutcome.GAME_WON else SkateOutcome.MATCH_FAILED_LETTER, letters,
                    )
                    state = if (lost) {
                        s.copy(players = players, phase = SkatePhase.GAME_OVER, winnerIndex = s.setterIndex, targetTrick = null, history = s.history + record)
                    } else {
                        s.copy(players = players, phase = SkatePhase.SET, activeIndex = s.setterIndex, targetTrick = null, attemptsLeft = 1, history = s.history + record)
                    }
                }
            }
            SkatePhase.GAME_OVER -> error("unreachable")
        }
        return record
    }
}
