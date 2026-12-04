// Achievements — port of engine/.../game/Achievements.kt (same ids as Android).

import { TRICK_IDS, REQUIRED_TRICKS } from './tricks.js';
import { statsLevel, statsAccuracy, distinctTricks, requiredTricksLanded } from './progression.js';

const ratio = (v, target) => Math.min(Math.max(v / target, 0), 1);
const A = (id, titleEs, descriptionEs, progress) => Object.freeze({ id, titleEs, descriptionEs, progress });

export const ACHIEVEMENTS = Object.freeze([
  A('first_trick', 'Primer truco', 'Aterriza tu primer truco.', (s) => ratio(s.tricksLanded, 1)),
  A('tricks_50', 'Calentando', 'Aterriza 50 trucos.', (s) => ratio(s.tricksLanded, 50)),
  A('tricks_250', 'Rodado', 'Aterriza 250 trucos.', (s) => ratio(s.tricksLanded, 250)),
  A('tricks_1000', 'Mil batallas', 'Aterriza 1.000 trucos.', (s) => ratio(s.tricksLanded, 1000)),
  A('required_all', 'Los básicos', 'Aterriza los 8 trucos básicos al menos una vez.', (s) => ratio(requiredTricksLanded(s), REQUIRED_TRICKS.length)),
  A('all_tricks', 'Enciclopedia', 'Aterriza todos los trucos del índice.', (s) => ratio(distinctTricks(s), TRICK_IDS.length)),
  A('combo_3', 'Combo x3', 'Encadena 3 trucos en un combo.', (s) => ratio(s.bestComboTricks, 3)),
  A('combo_5', 'Combo x5', 'Encadena 5 trucos en un combo.', (s) => ratio(s.bestComboTricks, 5)),
  A('combo_8', 'Imparable', 'Encadena 8 trucos en un combo.', (s) => ratio(s.bestComboTricks, 8)),
  A('score_5k', '5K', 'Consigue 5.000 puntos en una sesión.', (s) => ratio(s.bestScore, 5000)),
  A('score_20k', '20K', 'Consigue 20.000 puntos en una sesión.', (s) => ratio(s.bestScore, 20000)),
  A('perfect_10', 'Perfeccionista', 'Aterriza 10 trucos Perfectos.', (s) => ratio(s.perfectCount, 10)),
  A('accuracy_80', 'Precisión', 'Mantén un 80 % de precisión con al menos 50 intentos.',
    (s) => (s.attempts < 50 ? ratio(s.attempts, 50) * 0.99 : ratio(statsAccuracy(s), 0.8))),
  A('challenges_5', 'Retador', 'Completa 5 desafíos.', (s) => ratio((s.challengesCompleted || []).length, 5)),
  A('skate_first', 'S.K.A.T.E.', 'Juega una partida de S.K.A.T.E.', (s) => ratio(s.skateGames, 1)),
  A('level_5', 'Nivel 5', 'Alcanza el nivel 5.', (s) => ratio(statsLevel(s), 5)),
  A('level_10', 'Nivel 10', 'Alcanza el nivel 10.', (s) => ratio(statsLevel(s), 10)),
]);

export const achievementById = (id) => ACHIEVEMENTS.find((a) => a.id === id) || null;
export const isMet = (a, stats) => a.progress(stats) >= 1;

/** Achievements met by stats that are not yet in stats.achievements. */
export function newlyUnlocked(stats) {
  const have = new Set(stats.achievements || []);
  return ACHIEVEMENTS.filter((a) => !have.has(a.id) && isMet(a, stats));
}
