import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  xpToReach, levelForXp, progressInLevel, sessionXp, withSession, emptyProfileStats, titleForLevel,
} from '../js/engine/progression.js';
import { newlyUnlocked } from '../js/engine/achievements.js';

test('cumulative XP to reach level n+1 = 250·n·(n+1)/2', () => {
  assert.equal(xpToReach(1), 0);
  assert.equal(xpToReach(2), 250);
  assert.equal(xpToReach(3), 750);
  assert.equal(xpToReach(4), 1500);
  assert.equal(xpToReach(5), 2500);
});

test('levelForXp thresholds', () => {
  assert.equal(levelForXp(0), 1);
  assert.equal(levelForXp(249), 1);
  assert.equal(levelForXp(250), 2);
  assert.equal(levelForXp(749), 2);
  assert.equal(levelForXp(750), 3);
  assert.equal(levelForXp(1500), 4);
  assert.equal(progressInLevel(500), 0.5);
  assert.equal(titleForLevel(1), 'Novato');
  assert.equal(titleForLevel(12), 'Pro');
});

test('session XP = score/20 + 5·landed (+challenges); simulated sessions give 25 %', () => {
  assert.equal(sessionXp({ score: 2000, tricksLanded: 10, simulated: false }), 150);
  assert.equal(sessionXp({ score: 2000, tricksLanded: 10, simulated: true }), 37);
  assert.equal(sessionXp({ score: 2000, tricksLanded: 10, simulated: true }, 100), 137);
});

test('simulated sessions only add sessions, play time and XP (no tricks, records, achievements)', () => {
  const sum = (simulated, score) => ({
    score, tricksLanded: 3, attempts: 4, bails: 1, bestComboPoints: 900, bestComboTricks: 3,
    bestTrick: { points: 500 }, trickCounts: { KICKFLIP: 3 }, perfectCount: 1, durationMs: 60000, simulated,
  });
  let s = emptyProfileStats();
  s = withSession(s, sum(true, 5000), 10);
  assert.equal(s.bestScore, 0);
  assert.equal(s.bestComboTricks, 0);
  assert.equal(s.tricksLanded, 0);
  assert.equal(s.totalScore, 0);
  assert.deepEqual(s.trickCounts, {});
  assert.equal(s.simulatedSessions, 1);
  assert.equal(s.playTimeMs, 60000);
  assert.deepEqual(newlyUnlocked(s), []);
  s = withSession(s, sum(false, 1200), 80);
  assert.equal(s.bestScore, 1200);
  assert.equal(s.bestTrickPoints, 500);
  assert.equal(s.trickCounts.KICKFLIP, 3);
  assert.equal(s.tricksLanded, 3);
  assert.equal(s.xp, 90);
  assert.equal(s.sessions, 2);
});
