import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ChallengeTracker, CHALLENGES, challengeById } from '../js/engine/challenges.js';
import { ACHIEVEMENTS, newlyUnlocked } from '../js/engine/achievements.js';
import { CUSTOM_ITEMS, isUnlocked, customItem, DEFAULT_LOADOUT, resolveLoadout } from '../js/engine/customization.js';
import { emptyProfileStats } from '../js/engine/progression.js';
import { ScoreEngine } from '../js/engine/score.js';
import { BoardAnimator } from '../js/engine/animator.js';
import { Repository, createMemoryStorage } from '../js/data/repository.js';
import { qAngle, qIdentity, qFromAxisAngle, DEG } from '../js/engine/math.js';
import { REQUIRED_TRICKS, TRICKS } from '../js/engine/tricks.js';

const R = (trick, quality = 0.6) => ({ trick, quality, landed: true });

function feed(tracker, score, results) {
  let t = 1000;
  let done = false;
  for (const r of results) {
    for (const e of (r === 'BAIL' ? score.onRejected('LOW_CONFIDENCE', (t += 500)) : score.onLanded(R(r), (t += 500)))) {
      done = tracker.onScoreEvent(e, score.displayScore) || done;
    }
  }
  return done;
}

test('catalog: 17 tricks, 8 required as in the brief', () => {
  assert.equal(TRICKS.length, 17);
  assert.deepEqual([...REQUIRED_TRICKS].sort(), ['FS_SHUVIT', 'HARDFLIP', 'HEELFLIP', 'IMPOSSIBLE', 'KICKFLIP', 'LASER_FLIP', 'SHUVIT', 'VARIAL_KICKFLIP']);
});

test('challenge: land a trick N times', () => {
  const tr = new ChallengeTracker(challengeById('first_pop'));
  assert.equal(feed(tr, new ScoreEngine(), ['OLLIE', 'KICKFLIP', 'OLLIE']), false);
  assert.equal(feed(tr, new ScoreEngine(), ['OLLIE']), true);
  assert.equal(tr.completed, true);
  assert.equal(tr.progress, 1);
});

test('challenge: sequence resets on a wrong trick or a bail', () => {
  const tr = new ChallengeTracker(challengeById('flip_sequence'));
  const s = new ScoreEngine();
  assert.equal(feed(tr, s, ['KICKFLIP', 'HEELFLIP', 'BAIL', 'KICKFLIP', 'OLLIE', 'KICKFLIP', 'HEELFLIP']), false);
  assert.equal(tr.seqIndex, 2);
  assert.equal(feed(tr, s, ['VARIAL_KICKFLIP']), true);
});

test('challenge: combo size, all required, score with time limit', () => {
  const combo = new ChallengeTracker(challengeById('combo_3'));
  assert.equal(feed(combo, new ScoreEngine(), ['OLLIE', 'SHUVIT', 'KICKFLIP']), true);
  const all = new ChallengeTracker(challengeById('all_required'));
  assert.equal(feed(all, new ScoreEngine(), REQUIRED_TRICKS), true);
  const sc = new ChallengeTracker(challengeById('score_2k'));
  assert.equal(challengeById('score_2k').timeLimitSec, 60);
  sc.onTimeUp();
  assert.equal(sc.failed, true);
  const best = new ChallengeTracker(challengeById('beat_record'), 1500);
  assert.equal(best.targetScore, 1501);
  assert.equal(CHALLENGES.length, 16);
});

test('achievements unlock from profile stats', () => {
  const s = { ...emptyProfileStats(), tricksLanded: 1, bestComboTricks: 3 };
  const ids = newlyUnlocked(s).map((a) => a.id);
  assert.ok(ids.includes('first_trick'));
  assert.ok(ids.includes('combo_3'));
  assert.ok(!ids.includes('combo_5'));
  assert.equal(newlyUnlocked({ ...s, achievements: ['first_trick', 'combo_3'] }).length, 0);
  assert.ok(ACHIEVEMENTS.length >= 15);
});

test('customization unlock rules (free / level / achievement / challenge)', () => {
  const s = emptyProfileStats();
  assert.equal(isUnlocked(customItem('gfx_stripes'), s), true);
  assert.equal(isUnlocked(customItem('gfx_dots'), s), false);
  assert.equal(isUnlocked(customItem('gfx_dots'), { ...s, xp: 250 }), true);
  assert.equal(isUnlocked(customItem('gfx_wave'), { ...s, achievements: ['combo_3'] }), true);
  assert.equal(isUnlocked(customItem('gfx_sunburst'), { ...s, challengesCompleted: ['score_2k'] }), true);
  for (const id of Object.values(DEFAULT_LOADOUT)) assert.equal(isUnlocked(customItem(id), s), true, id);
  assert.equal(resolveLoadout(DEFAULT_LOADOUT).deckColor.colors[0], '#C6FF3D');
  assert.ok(CUSTOM_ITEMS.length >= 30);
});

test('board animator: hop on pop (700 ms airtime), trick spin, returns level, bail wobble', () => {
  const a = new BoardAnimator('regular');
  a.update(0, qIdentity());
  a.onPop(100);
  const mid = a.update(450, null);
  assert.equal(mid.phase, 'AIR');
  assert.ok(mid.height > 0.85);
  a.onRecognized('KICKFLIP', 250);
  const spin = a.update(500, null);
  assert.equal(spin.trick, 'KICKFLIP');
  const end = a.update(820, null);
  assert.equal(end.phase, 'RIDING');
  assert.equal(end.height, 0);
  a.onRejected(900);
  const bail = a.update(1000, null);
  assert.equal(bail.phase, 'BAIL');
  // live tilt is clamped to 35° and scaled by sensitivity
  const b = new BoardAnimator('goofy');
  b.sensitivity = 2;
  let p;
  for (let t = 0; t < 2000; t += 16) p = b.update(t, qFromAxisAngle([1, 0, 0], 30 * DEG));
  assert.ok(Math.abs(qAngle(p.rotation) - 35 * DEG) < 0.02);
});

test('repository persists stats/settings/loadout/history and can export/import/reset', () => {
  const storage = createMemoryStorage();
  const repo = new Repository(storage);
  assert.equal(repo.getSettings().stance, 'regular');
  repo.saveSettings({ stance: 'goofy', haptics: false });
  repo.saveStats({ ...repo.getStats(), xp: 300 });
  repo.saveLoadout({ WHEELS: 'wheels_coral' });
  repo.addSession({ mode: 'free', score: 1234 });
  const again = new Repository(storage);
  assert.equal(again.getSettings().stance, 'goofy');
  assert.equal(again.getStats().xp, 300);
  assert.equal(again.getLoadout().WHEELS, 'wheels_coral');
  assert.equal(again.getHistory()[0].score, 1234);
  const doc = again.exportAll();
  again.reset();
  assert.equal(again.getStats().xp, 0);
  again.importAll(doc);
  assert.equal(again.getStats().xp, 300);
});
