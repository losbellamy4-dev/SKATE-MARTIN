// Progression & profile stats — port of engine/.../game/Progression.kt (docs/ENGINE_SPEC.md §9).

import { REQUIRED_TRICKS } from './tricks.js';

/** Cumulative XP needed to reach `level` (level 1 = 0 XP): 250·(L−1)·L/2. */
export const xpToReach = (level) => (level <= 1 ? 0 : (250 * (level - 1) * level) / 2);

export function levelForXp(xp) {
  let l = 1;
  while (xpToReach(l + 1) <= xp) l++;
  return l;
}

/** Progress 0..1 inside the current level. */
export function progressInLevel(xp) {
  const l = levelForXp(xp);
  const a = xpToReach(l);
  const b = xpToReach(l + 1);
  return Math.min(Math.max((xp - a) / (b - a), 0), 1);
}

/** XP of a session: score/20 + 5·landed; simulated sessions give 25 % (÷4); + challenge XP. */
export function sessionXp(summary, challengeXp = 0) {
  const base = Math.trunc(summary.score / 20) + 5 * summary.tricksLanded;
  return (summary.simulated ? Math.trunc(base / 4) : base) + challengeXp;
}

export function titleForLevel(level) {
  if (level >= 20) return 'Leyenda';
  if (level >= 12) return 'Pro';
  if (level >= 8) return 'Amateur';
  if (level >= 5) return 'Local';
  if (level >= 3) return 'Callejero';
  return 'Novato';
}

export const accuracy = (landed, attempts) => (attempts === 0 ? 0 : landed / attempts);

/** Persistent player statistics (plain data, sync-ready). */
export function emptyProfileStats() {
  return {
    sessions: 0, totalScore: 0, bestScore: 0, bestComboPoints: 0, bestComboTricks: 0, bestTrickPoints: 0,
    tricksLanded: 0, attempts: 0, bails: 0, perfectCount: 0, trickCounts: {}, challengesCompleted: [],
    achievements: [], skateGames: 0, xp: 0, playTimeMs: 0, calibrations: 0,
    simulatedSessions: 0, trainingAttempts: 0, trainingHits: 0,
  };
}

export const statsLevel = (s) => levelForXp(s.xp || 0);
export const statsAccuracy = (s) => accuracy(s.tricksLanded || 0, s.attempts || 0);
export const distinctTricks = (s) => Object.values(s.trickCounts || {}).filter((v) => v > 0).length;
export const requiredTricksLanded = (s) => REQUIRED_TRICKS.filter((id) => (s.trickCounts || {})[id] > 0).length;

/**
 * Real-sensor sessions update every statistic. Simulated sessions (motion simulator) only add play
 * time, session count and their reduced XP: they never count as landed tricks, records, achievements
 * or challenges, so simulation is never presented as real skill (port of ProfileStats.withSession).
 */
export function withSession(stats, summary, xpGained) {
  if (summary.simulated) {
    return {
      ...stats,
      sessions: stats.sessions + 1,
      simulatedSessions: (stats.simulatedSessions || 0) + 1,
      xp: stats.xp + xpGained,
      playTimeMs: stats.playTimeMs + summary.durationMs,
    };
  }
  const counts = { ...(stats.trickCounts || {}) };
  for (const [k, v] of Object.entries(summary.trickCounts || {})) counts[k] = (counts[k] || 0) + v;
  return {
    ...stats,
    sessions: stats.sessions + 1,
    totalScore: stats.totalScore + summary.score,
    bestScore: Math.max(stats.bestScore, summary.score),
    bestComboPoints: Math.max(stats.bestComboPoints, summary.bestComboPoints),
    bestComboTricks: Math.max(stats.bestComboTricks, summary.bestComboTricks),
    bestTrickPoints: Math.max(stats.bestTrickPoints, summary.bestTrick ? summary.bestTrick.points : 0),
    tricksLanded: stats.tricksLanded + summary.tricksLanded,
    attempts: stats.attempts + summary.attempts,
    bails: stats.bails + summary.bails,
    perfectCount: stats.perfectCount + summary.perfectCount,
    trickCounts: counts,
    xp: stats.xp + xpGained,
    playTimeMs: stats.playTimeMs + summary.durationMs,
  };
}
