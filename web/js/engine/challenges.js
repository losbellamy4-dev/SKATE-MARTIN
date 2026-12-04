// Challenges — port of engine/.../game/Challenges.kt (same ids, goals, limits, rewards as Android).

import { TRICK_BY_ID, REQUIRED_TRICKS, trickName } from './tricks.js';

const C = (id, titleEs, descriptionEs, goal, timeLimitSec, rewardXp, tier) =>
  Object.freeze({ id, titleEs, descriptionEs, goal: Object.freeze(goal), timeLimitSec, rewardXp, tier });

export const CHALLENGES = Object.freeze([
  C('first_pop', 'Primer pop', 'Aterriza 3 Ollies.', { type: 'LandTrick', trick: 'OLLIE', count: 3 }, null, 50, 1),
  C('kickflip_5', 'Flip a flip', 'Aterriza 5 Kickflips.', { type: 'LandTrick', trick: 'KICKFLIP', count: 5 }, null, 100, 1),
  C('heelflip_5', 'Talones de oro', 'Aterriza 5 Heelflips.', { type: 'LandTrick', trick: 'HEELFLIP', count: 5 }, null, 100, 1),
  C('shove_pair', 'Ida y vuelta', 'Shuvit seguido de Frontside Shuvit.', { type: 'Sequence', tricks: ['SHUVIT', 'FS_SHUVIT'] }, null, 120, 1),
  C('score_2k', 'Sprint 2K', 'Consigue 2.000 puntos en 60 segundos.', { type: 'ReachScore', points: 2000 }, 60, 150, 2),
  C('combo_3', 'Encadena', 'Haz un combo de 3 trucos.', { type: 'ComboTricks', tricks: 3 }, null, 150, 2),
  C('flip_sequence', 'Secuencia flip', 'Kickflip → Heelflip → Varial Kickflip.', { type: 'Sequence', tricks: ['KICKFLIP', 'HEELFLIP', 'VARIAL_KICKFLIP'] }, null, 200, 2),
  C('perfect_3', 'Estilo puro', 'Aterriza 3 trucos con calidad Perfecto.', { type: 'PerfectTricks', count: 3 }, null, 200, 2),
  C('variety_6', 'Repertorio', 'Aterriza 6 trucos diferentes en una sesión.', { type: 'DistinctTricks', count: 6 }, 120, 220, 3),
  C('laser', 'Rayo láser', 'Aterriza un Laser Flip.', { type: 'LandTrick', trick: 'LASER_FLIP', count: 1 }, null, 250, 3),
  C('impossible', 'Lo imposible', 'Aterriza un Impossible.', { type: 'LandTrick', trick: 'IMPOSSIBLE', count: 1 }, null, 250, 3),
  C('hardflip_3', 'Duro de pelar', 'Aterriza 3 Hardflips.', { type: 'LandTrick', trick: 'HARDFLIP', count: 3 }, null, 250, 3),
  C('combo_6', 'Línea larga', 'Haz un combo de 6 trucos.', { type: 'ComboTricks', tricks: 6 }, null, 350, 4),
  C('all_required', 'Los ocho', 'Aterriza los 8 trucos básicos en una sesión.', { type: 'LandAllRequired' }, null, 400, 4),
  C('score_10k', 'Maratón 10K', 'Consigue 10.000 puntos en 120 segundos.', { type: 'ReachScore', points: 10000 }, 120, 400, 4),
  C('beat_record', 'Supérate', 'Bate tu récord personal de puntuación.', { type: 'BeatPersonalBest' }, 90, 300, 4),
]);

export const challengeById = (id) => CHALLENGES.find((c) => c.id === id) || null;

/** Tracks one challenge during a session from score events. */
export class ChallengeTracker {
  constructor(def, personalBest = 0) {
    this.def = def;
    this.personalBest = personalBest;
    this.completed = false;
    this.failed = false;
    this.count = 0;
    this.seqIndex = 0;
    this.landedSet = new Set();
    this.bestComboSize = 0;
    this.lastScore = 0;
  }

  get targetScore() {
    const g = this.def.goal;
    if (g.type === 'ReachScore') return g.points;
    if (g.type === 'BeatPersonalBest') return this.personalBest > 0 ? this.personalBest + 1 : 1000;
    return 0;
  }

  get requiredLanded() { return REQUIRED_TRICKS.filter((id) => this.landedSet.has(id)).length; }

  get progress() {
    if (this.completed) return 1;
    const g = this.def.goal;
    const c01 = (v) => Math.min(Math.max(v, 0), 1);
    switch (g.type) {
      case 'ReachScore': case 'BeatPersonalBest': return c01(this.lastScore / this.targetScore);
      case 'LandTrick': return c01(this.count / g.count);
      case 'Sequence': return this.seqIndex / g.tricks.length;
      case 'ComboTricks': return c01(this.bestComboSize / g.tricks);
      case 'PerfectTricks': return c01(this.count / g.count);
      case 'LandAllRequired': return this.requiredLanded / REQUIRED_TRICKS.length;
      case 'DistinctTricks': return c01(this.landedSet.size / g.count);
      default: return 0;
    }
  }

  get progressTextEs() {
    const g = this.def.goal;
    switch (g.type) {
      case 'ReachScore': case 'BeatPersonalBest': return `${this.lastScore} / ${this.targetScore} pts`;
      case 'LandTrick': return `${this.count} / ${g.count} ${trickName(g.trick)}`;
      case 'Sequence': return `Paso ${this.seqIndex} / ${g.tricks.length}: siguiente ${g.tricks[this.seqIndex] ? trickName(g.tricks[this.seqIndex]) : '✓'}`;
      case 'ComboTricks': return `Mejor combo: ${this.bestComboSize} / ${g.tricks}`;
      case 'PerfectTricks': return `${this.count} / ${g.count} perfectos`;
      case 'LandAllRequired': return `${this.requiredLanded} / ${REQUIRED_TRICKS.length} básicos`;
      case 'DistinctTricks': return `${this.landedSet.size} / ${g.count} distintos`;
      default: return '';
    }
  }

  /** @returns {boolean} true if the challenge just completed. */
  onScoreEvent(e, displayScore) {
    if (this.completed || this.failed) return false;
    this.lastScore = displayScore;
    const g = this.def.goal;
    if (e.type === 'trickScored') {
      const t = e.scored.trick;
      this.landedSet.add(t);
      this.bestComboSize = Math.max(this.bestComboSize, e.combo.size);
      if (g.type === 'LandTrick') { if (t === g.trick) this.count++; }
      else if (g.type === 'PerfectTricks') { if (e.scored.perfect) this.count++; }
      else if (g.type === 'Sequence') {
        if (t === g.tricks[this.seqIndex]) this.seqIndex += 1;
        else if (t === g.tricks[0]) this.seqIndex = 1;
        else this.seqIndex = 0;
      }
    } else if (e.type === 'bailed') {
      if (g.type === 'Sequence') this.seqIndex = 0;
    }
    return this._checkDone();
  }

  onScoreChanged(displayScore) {
    if (this.completed || this.failed) return false;
    this.lastScore = displayScore;
    return this._checkDone();
  }

  onTimeUp() { if (!this.completed) this.failed = true; }

  _checkDone() {
    const g = this.def.goal;
    let done = false;
    switch (g.type) {
      case 'ReachScore': case 'BeatPersonalBest': done = this.lastScore >= this.targetScore; break;
      case 'LandTrick': done = this.count >= g.count; break;
      case 'Sequence': done = this.seqIndex >= g.tricks.length; break;
      case 'ComboTricks': done = this.bestComboSize >= g.tricks; break;
      case 'PerfectTricks': done = this.count >= g.count; break;
      case 'LandAllRequired': done = REQUIRED_TRICKS.every((id) => this.landedSet.has(id)); break;
      case 'DistinctTricks': done = this.landedSet.size >= g.count; break;
      default: break;
    }
    if (done) this.completed = true;
    return done;
  }
}

export { TRICK_BY_ID };
