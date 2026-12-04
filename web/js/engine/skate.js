// Local 2-player S.K.A.T.E. (pass the phone) — port of engine/.../game/SkateGame.kt.
// The setter lands a trick; the other player must match it (same id, clean landing) or takes a letter;
// a failed set passes the setter role. Optional "last letter, two attempts". First to spell the word loses.

export const SKATE_OUTCOMES = Object.freeze({
  SET_TRICK: 'Truco marcado',
  SET_FAILED: 'Falla al marcar: cambia el turno',
  MATCHED: 'Igualado',
  MATCH_FAILED_RETRY: 'Fallo: último intento',
  MATCH_FAILED_LETTER: 'Fallo: letra',
  GAME_WON: 'Fin de la partida',
});

export const SKATE_ROLES = Object.freeze({ SETTER: 'Marca', MATCHER: 'Responde' });

export class SkateGame {
  /**
   * @param {string[]} names exactly 2 names
   * @param {{word?:string,lastLetterRetry?:boolean,minQuality?:number}} opts
   */
  constructor(names, { word = 'SKATE', lastLetterRetry = true, minQuality = 0 } = {}) {
    if (!Array.isArray(names) || names.length !== 2) throw new Error('S.K.A.T.E. local se juega entre 2 jugadores');
    this.word = word;
    this.lastLetterRetry = lastLetterRetry;
    this.minQuality = minQuality;
    this.initialNames = names.map((n) => (String(n || '').trim() || 'Jugador'));
    this.reset();
  }

  reset() {
    this.state = {
      players: this.initialNames.map((name) => ({ name, letters: 0 })),
      word: this.word, phase: 'SET', setterIndex: 0, activeIndex: 0, targetTrick: null,
      attemptsLeft: 1, history: [], winnerIndex: null,
    };
  }

  lettersOf(i) { return this.word.slice(0, this.state.players[i].letters); }
  get activePlayer() { return this.state.players[this.state.activeIndex]; }
  get activeRole() { return this.state.phase === 'MATCH' ? 'MATCHER' : 'SETTER'; }

  _valid(a) { return !!a.trick && !!a.landed && (a.quality ?? 1) >= this.minQuality; }

  /** @param {{trick:string|null, landed:boolean, quality?:number, simulated?:boolean}} attempt */
  submit(attempt) {
    const s = this.state;
    if (s.phase === 'GAME_OVER') throw new Error('La partida ha terminado');
    const turn = s.history.length + 1;
    const other = 1 - s.activeIndex;
    let record;
    if (s.phase === 'SET') {
      if (this._valid(attempt)) {
        const matcherLetters = s.players[other].letters;
        const attempts = this.lastLetterRetry && matcherLetters === this.word.length - 1 ? 2 : 1;
        record = { turn, playerIndex: s.activeIndex, role: 'SETTER', attempt, target: attempt.trick, outcome: 'SET_TRICK', lettersAfter: this.lettersOf(s.activeIndex) };
        this.state = { ...s, phase: 'MATCH', activeIndex: other, targetTrick: attempt.trick, attemptsLeft: attempts, history: [...s.history, record] };
      } else {
        record = { turn, playerIndex: s.activeIndex, role: 'SETTER', attempt, target: null, outcome: 'SET_FAILED', lettersAfter: this.lettersOf(s.activeIndex) };
        this.state = { ...s, setterIndex: other, activeIndex: other, targetTrick: null, attemptsLeft: 1, history: [...s.history, record] };
      }
    } else { // MATCH
      const matched = this._valid(attempt) && attempt.trick === s.targetTrick;
      if (matched) {
        record = { turn, playerIndex: s.activeIndex, role: 'MATCHER', attempt, target: s.targetTrick, outcome: 'MATCHED', lettersAfter: this.lettersOf(s.activeIndex) };
        this.state = { ...s, phase: 'SET', activeIndex: s.setterIndex, targetTrick: null, attemptsLeft: 1, history: [...s.history, record] };
      } else if (s.attemptsLeft > 1) {
        record = { turn, playerIndex: s.activeIndex, role: 'MATCHER', attempt, target: s.targetTrick, outcome: 'MATCH_FAILED_RETRY', lettersAfter: this.lettersOf(s.activeIndex) };
        this.state = { ...s, attemptsLeft: s.attemptsLeft - 1, history: [...s.history, record] };
      } else {
        const players = s.players.map((p) => ({ ...p }));
        players[s.activeIndex].letters += 1;
        const lost = players[s.activeIndex].letters >= this.word.length;
        const letters = this.word.slice(0, players[s.activeIndex].letters);
        record = { turn, playerIndex: s.activeIndex, role: 'MATCHER', attempt, target: s.targetTrick, outcome: lost ? 'GAME_WON' : 'MATCH_FAILED_LETTER', lettersAfter: letters };
        this.state = lost
          ? { ...s, players, phase: 'GAME_OVER', winnerIndex: s.setterIndex, targetTrick: null, history: [...s.history, record] }
          : { ...s, players, phase: 'SET', activeIndex: s.setterIndex, targetTrick: null, attemptsLeft: 1, history: [...s.history, record] };
      }
    }
    return record;
  }
}
