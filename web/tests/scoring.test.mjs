import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ScoreEngine, comboMultiplier, freshness, qualityMultiplier } from '../js/engine/score.js';

const R = (trick, quality = 0.5, extra = {}) => ({ trick, quality, landed: true, simulated: false, ...extra });

test('trickPoints = round(base × (0.5+q) × freshness × perfect) + new-trick bonus', () => {
  const s = new ScoreEngine();
  const [e] = s.onLanded(R('KICKFLIP', 0.5), 1000);
  assert.equal(e.type, 'trickScored');
  assert.equal(e.scored.points, 300 + 50); // 300·1.0·1·1 + 50 (first time in session)
  const [e2] = s.onLanded(R('KICKFLIP', 0.5), 2000);
  assert.equal(e2.scored.points, 225);     // freshness 0.75^1, no bonus
  const [e3] = s.onLanded(R('HEELFLIP', 0.9), 3000);
  assert.equal(e3.scored.perfect, true);
  assert.equal(e3.scored.points, Math.round(300 * 1.4 * 1 * 1.1) + 50); // 462 + 50
});

test('freshness = max(0.25, 0.75^k) over the last 5 landed tricks', () => {
  assert.equal(freshness(0), 1);
  assert.equal(freshness(1), 0.75);
  assert.equal(freshness(5), 0.25);
  assert.equal(qualityMultiplier(2), 1.5);
  const s = new ScoreEngine();
  let t = 0;
  for (let i = 0; i < 6; i++) s.onLanded(R('OLLIE', 0.5), (t += 100));
  const last = s.landed[s.landed.length - 1];
  assert.equal(last.freshness, 0.25); // 5 ollies in memory
});

test('combo multiplier = min(8, 1 + 0.5(n−1) + 0.25(unique−1))', () => {
  assert.equal(comboMultiplier(1, 1), 1);
  assert.equal(comboMultiplier(2, 2), 1.75);
  assert.equal(comboMultiplier(3, 1), 2);
  assert.equal(comboMultiplier(20, 10), 8);
});

test('combo banks with multiplier when the 2.5 s window expires', () => {
  const s = new ScoreEngine();
  s.onLanded(R('KICKFLIP', 0.5), 1000); // 350
  s.onLanded(R('SHUVIT', 0.5), 2000);   // 150 + 50 = 200
  assert.equal(s.combo.size, 2);
  assert.equal(s.displayScore, Math.round(550 * 1.75));
  assert.deepEqual(s.tick(4400), []);     // 2400 ms since last landing: still open
  const [b] = s.tick(4501);               // > 2500 ms
  assert.equal(b.type, 'comboBanked');
  assert.equal(b.banked, Math.round(550 * 1.75));
  assert.equal(s.total, 963);
  assert.equal(s.bestComboTricks, 2);
  assert.equal(s.bestComboPoints, 963);
});

test('bail (LOW_CONFIDENCE / FREE_FALL / failed landing): Σ without multiplier, −100, never below 0', () => {
  const s = new ScoreEngine();
  s.onLanded(R('KICKFLIP', 0.5), 1000);
  s.onLanded(R('HEELFLIP', 0.5), 1500);  // combo Σ = 350 + 350 = 700
  const [b] = s.onRejected('LOW_CONFIDENCE', 2000);
  assert.equal(b.type, 'bailed');
  assert.equal(b.banked, 700);
  assert.equal(b.penalty, 100);
  assert.equal(s.total, 600);
  assert.equal(s.combo, null);
  s.onRejected('FREE_FALL', 2500);
  assert.equal(s.total, 500);
  s.onLanded(R('OLLIE', 0.5, { landed: false }), 3000); // failed landing = bail
  assert.equal(s.total, 400);
  const z = new ScoreEngine();
  z.onRejected('FREE_FALL', 10);
  assert.equal(z.total, 0); // floor at 0
  assert.equal(z.bails, 1);
});

test('accidental motions (TOO_SHORT / TOO_LONG / SHAKE / WEAK) are ignored: no penalty, not attempts', () => {
  const s = new ScoreEngine();
  s.onLanded(R('KICKFLIP', 0.5), 1000);
  for (const r of ['TOO_SHORT', 'TOO_LONG', 'SHAKE', 'WEAK']) assert.deepEqual(s.onRejected(r, 1200), []);
  assert.equal(s.attempts, 1);
  assert.equal(s.bails, 0);
  assert.equal(s.combo.size, 1);
});

test('attempts = landed + bails; accuracy; summary; simulated flag', () => {
  const s = new ScoreEngine({}, 0);
  s.onLanded(R('KICKFLIP', 0.6), 1000);
  s.onRejected('LOW_CONFIDENCE', 2000);
  s.onLanded(R('SHUVIT', 0.95, { simulated: true }), 3000);
  const sum = s.finish(10000);
  assert.equal(sum.attempts, 3);
  assert.equal(sum.tricksLanded, 2);
  assert.equal(sum.bails, 1);
  assert.ok(Math.abs(sum.accuracy - 2 / 3) < 1e-9);
  assert.equal(sum.perfectCount, 1);
  assert.equal(sum.simulated, true);
  assert.equal(sum.durationMs, 10000);
  assert.deepEqual(sum.trickCounts, { KICKFLIP: 1, SHUVIT: 1 });
  assert.equal(sum.bestTrick.trick, 'KICKFLIP'); // 300·1.1+50 = 380 > 150·1.45·1.1+50 = 289
});

test('new-trick bonus is given only once per trick per session', () => {
  const s = new ScoreEngine();
  const a = s.onLanded(R('NOLLIE', 0.5), 100)[0].scored;
  const b = s.onLanded(R('NOLLIE', 0.5), 200)[0].scored;
  assert.equal(a.newTrickBonus, 50);
  assert.equal(b.newTrickBonus, 0);
});
