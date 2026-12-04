// Detection tests on SIMULATED sequences (device-frame gyro + accel, 100 Hz, noise, leakage,
// forward stroke + slower return stroke). Real-sensor recognition cannot be verified here.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MotionSimulator, concatFrames } from '../js/engine/simulator.js';
import { TRICK_IDS } from '../js/engine/tricks.js';
import { runEngine, ofType, recognizedIds, COMBOS } from './helpers.mjs';

function trickFrames(id, m, seed = 11, opts = {}) {
  const sim = new MotionSimulator(seed);
  return concatFrames(sim.idle(m, 1700), sim.generate(id, m, opts), sim.idle(m, 700));
}

for (const { stance, rotation } of COMBOS) {
  test(`every trick is recognized and landed — ${stance}, screen ${rotation}°`, () => {
    for (const id of TRICK_IDS) {
      const m = { rotation, stance };
      const { events } = runEngine(trickFrames(id, m), { stance, screenRotation: rotation });
      assert.deepEqual(recognizedIds(events), [id], `${id} (${stance}/${rotation})`);
      const landed = ofType(events, 'landed');
      assert.equal(landed.length, 1, `${id} landed once`);
      assert.equal(landed[0].result.landed, true, `${id} clean landing`);
      assert.equal(ofType(events, 'pop').length, 1, `${id} exactly one pop (return stroke ignored)`);
      assert.equal(ofType(events, 'rejected').length, 0, `${id} no rejections`);
    }
  });
}

test('invert flip / invert shove settings are honoured end-to-end', () => {
  for (const invertFlip of [false, true]) for (const invertShove of [false, true]) {
    for (const id of ['KICKFLIP', 'HEELFLIP', 'SHUVIT', 'FS_SHUVIT', 'HARDFLIP', 'LASER_FLIP']) {
      const m = { rotation: 90, stance: 'regular', invertFlip, invertShove };
      const { events } = runEngine(trickFrames(id, m, 5), { screenRotation: 90, invertFlip, invertShove });
      assert.deepEqual(recognizedIds(events), [id], `${id} flip=${invertFlip} shove=${invertShove}`);
    }
  }
});

test('robust to seeds and gesture intensity (0.9×–1.1×)', () => {
  // (a 0.85× double flip is ~170°, i.e. legitimately a single kickflip, so ±10 % is the meaningful range)
  for (const id of TRICK_IDS) for (const seed of [1, 2, 3]) for (const intensity of [0.9, 1.1]) {
    const m = { rotation: 90, stance: 'regular' };
    const { events } = runEngine(trickFrames(id, m, seed, { intensity }), { screenRotation: 90 });
    assert.deepEqual(recognizedIds(events), [id], `${id} seed ${seed} intensity ${intensity}`);
  }
});

test('pure sensor noise (phone held still) produces nothing', () => {
  const sim = new MotionSimulator(3);
  const m = { rotation: 90 };
  const { events } = runEngine(sim.idle(m, 6000), { screenRotation: 90 });
  assert.equal(events.length, 0);
});

test('small involuntary hand jitter produces no trick', () => {
  for (const seed of [1, 2, 3, 4, 5]) {
    const sim = new MotionSimulator(seed);
    const m = { rotation: 270, stance: 'goofy' };
    const frames = concatFrames(sim.idle(m, 1600), sim.handJitter(m, 5000));
    const { events } = runEngine(frames, { screenRotation: 270, stance: 'goofy' });
    assert.equal(ofType(events, 'recognized').length, 0, `seed ${seed}`);
    assert.equal(ofType(events, 'landed').length, 0);
  }
});

test('shaking the phone never produces a trick', () => {
  for (const [hz, amp] of [[6, 9], [8, 9], [10, 12], [5, 7]]) {
    const sim = new MotionSimulator(hz);
    const m = { rotation: 90 };
    const frames = concatFrames(sim.idle(m, 1600), sim.shake(m, 1500, 0, 100, hz, amp), sim.idle(m, 800));
    const { events } = runEngine(frames, { screenRotation: 90 });
    assert.equal(ofType(events, 'recognized').length, 0, `shake ${hz} Hz × ${amp}`);
    for (const r of ofType(events, 'rejected')) assert.ok(['SHAKE', 'TOO_LONG', 'WEAK', 'TOO_SHORT'].includes(r.reason), r.reason);
  }
});

test('the return stroke never produces an extra (opposite) trick — fast, default and slow returns', () => {
  for (const returnScale of [0.6, 1, 1.6, 2.2]) {
    for (const id of ['KICKFLIP', 'HEELFLIP', 'SHUVIT', 'FS_SHUVIT', 'OLLIE', 'IMPOSSIBLE', 'TRE_FLIP']) {
      const m = { rotation: 90, stance: 'regular' };
      const { events } = runEngine(trickFrames(id, m, 9, { returnScale }), { screenRotation: 90 });
      assert.deepEqual(recognizedIds(events), [id], `${id} returnScale ${returnScale}`);
      assert.equal(ofType(events, 'pop').length, 1, `${id} returnScale ${returnScale}: one pop`);
    }
  }
});

test('back-to-back tricks with short gaps are each recognized once', () => {
  const sim = new MotionSimulator(21);
  const m = { rotation: 90, stance: 'regular' };
  const seq = ['KICKFLIP', 'SHUVIT', 'HEELFLIP', 'VARIAL_KICKFLIP', 'IMPOSSIBLE', 'LASER_FLIP', 'HARDFLIP', 'FS_SHUVIT'];
  const parts = [sim.idle(m, 1700)];
  for (const id of seq) parts.push(sim.generate(id, m, { leadInMs: 150, tailMs: 250 }));
  parts.push(sim.idle(m, 600));
  const { events } = runEngine(concatFrames(...parts), { screenRotation: 90 });
  assert.deepEqual(recognizedIds(events), seq);
  assert.equal(ofType(events, 'landed').filter((e) => e.result.landed).length, seq.length);
});

test('SAFETY: free fall during the trick voids it (Rejected FREE_FALL)', () => {
  const sim = new MotionSimulator(4);
  const m = { rotation: 90 };
  const frames = concatFrames(sim.idle(m, 1700), sim.generate('KICKFLIP', m, { freeFallAtMs: 40 }), sim.idle(m, 600));
  const { events } = runEngine(frames, { screenRotation: 90 });
  assert.equal(ofType(events, 'recognized').length, 0);
  assert.deepEqual(ofType(events, 'rejected').map((e) => e.reason), ['FREE_FALL']);
});

test('SAFETY: free fall during the landing phase voids the recognized trick', () => {
  const sim = new MotionSimulator(4);
  const m = { rotation: 90 };
  const frames = concatFrames(sim.idle(m, 1700), sim.generate('HEELFLIP', m, { freeFallAtMs: 470 }), sim.idle(m, 600));
  const { events } = runEngine(frames, { screenRotation: 90 });
  assert.deepEqual(recognizedIds(events), ['HEELFLIP']);
  assert.equal(ofType(events, 'landed').length, 0);
  assert.deepEqual(ofType(events, 'rejected').map((e) => e.reason), ['FREE_FALL']);
});

test('landing = wrist returns to start pose and settles; not returning lowers the landing score', () => {
  const m = { rotation: 90 };
  const good = runEngine(trickFrames('KICKFLIP', m, 2), { screenRotation: 90 }).events;
  const lg = ofType(good, 'landed')[0].result;
  assert.ok(lg.landing > 0.7, 'returned & settled → high landing ' + lg.landing);
  assert.ok(lg.quality >= lg.q0 * 0.75);
  // No return stroke: the phone stays flipped → residual ≈ 1 → landing ≈ 0.4·steadiness.
  const ev = runEngine(trickFrames('KICKFLIP', m, 2, { returnFraction: 0 }), { screenRotation: 90 }).events;
  const l = ofType(ev, 'landed')[0];
  assert.ok(l, 'held trick still evaluates landing');
  assert.ok(l.result.landing < lg.landing, `held landing ${l.result.landing} < returned ${lg.landing}`);
});

test('simulated flag propagates to events (UI labels them SIMULADO)', () => {
  const m = { rotation: 90 };
  const { events } = runEngine(trickFrames('OLLIE', m, 8), { screenRotation: 90 }, { simulated: true });
  assert.ok(events.length > 0);
  assert.ok(events.every((e) => e.simulated === true || (e.result && e.result.simulated === true)));
});
