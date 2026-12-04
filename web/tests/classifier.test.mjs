import { test } from 'node:test';
import assert from 'node:assert/strict';
import { classify } from '../js/engine/classifier.js';
import { DEFAULT_DETECTOR_CONFIG as C, qualityLabel, withDifficulty } from '../js/engine/config.js';

const ax = (excursionDeg, peakRate = 10, signChanges = 0) => ({ excursionDeg, peakRate, signChanges });
const F = (flip, shove, pitch, extra = {}) => ({
  flip: ax(...flip), shove: ax(...shove), pitch: ax(...pitch), durationMs: 200, minAccelNorm: 9.8, ...extra,
});

test('classification table (spec §5)', () => {
  const cases = [
    [F([0], [0], [35]), 'OLLIE'],
    [F([0], [0], [-35]), 'NOLLIE'],
    [F([0], [80], [10]), 'SHUVIT'],
    [F([0], [-80], [10]), 'FS_SHUVIT'],
    [F([0], [150], [10]), 'SHUVIT_360'],
    [F([0], [-150], [10]), 'FS_SHUVIT_360'],
    [F([95], [0], [10]), 'KICKFLIP'],
    [F([-95], [0], [10]), 'HEELFLIP'],
    [F([190], [0], [10]), 'DOUBLE_KICKFLIP'],
    [F([-190], [0], [10]), 'DOUBLE_HEELFLIP'],
    [F([95], [80], [10]), 'VARIAL_KICKFLIP'],
    [F([95], [150], [10]), 'TRE_FLIP'],
    [F([95], [-80], [10]), 'HARDFLIP'],
    [F([95], [-150], [10]), 'HARDFLIP'],
    [F([-95], [-80], [10]), 'VARIAL_HEELFLIP'],
    [F([-95], [-150], [10]), 'LASER_FLIP'],
    [F([-95], [80], [10]), 'INWARD_HEELFLIP'],
    [F([10], [5], [150]), 'IMPOSSIBLE'],
  ];
  for (const [f, id] of cases) {
    const r = classify(f, C);
    assert.equal(r.ok, true, `${id}: ${r.reason}`);
    assert.equal(r.id, id);
    assert.ok(r.confidence >= 0.5 && r.confidence <= 1);
    assert.ok(r.q0 >= 0 && r.q0 <= 1);
  }
});

test('an axis needs BOTH excursion and peak rate to be active', () => {
  assert.equal(classify(F([95, 4.0], [0], [0]), C).reason, 'WEAK'); // peak below flipPeakRate (5)
  assert.equal(classify(F([50], [0], [0]), C).reason, 'WEAK');      // 50° < 55°
  assert.equal(classify(F([0], [0], [19]), C).reason, 'WEAK');
});

test('impossible requires pitch dominance (1.3×)', () => {
  // big pitch but also a strong flip → not dominant → kickflip
  assert.equal(classify(F([120], [0], [150]), C).id, 'KICKFLIP');
  assert.equal(classify(F([20], [0], [150]), C).id, 'IMPOSSIBLE');
});

test('reject reasons in spec order: FREE_FALL, TOO_SHORT, TOO_LONG, SHAKE, WEAK, LOW_CONFIDENCE', () => {
  assert.equal(classify(F([95], [0], [0], { minAccelNorm: 1.0 }), C).reason, 'FREE_FALL');
  assert.equal(classify(F([95], [0], [0], { durationMs: 40 }), C).reason, 'TOO_SHORT');
  assert.equal(classify(F([95], [0], [0], { durationMs: 950 }), C).reason, 'TOO_LONG');
  assert.equal(classify(F([95, 10, 4], [0], [0]), C).reason, 'SHAKE');
  assert.equal(classify(F([5], [5], [5]), C).reason, 'WEAK');
  // marginal flip (ratio 1.04) + 2 sign changes → confidence 0.8·0.54 < 0.5
  assert.equal(classify(F([57, 10, 2], [0], [0]), C).reason, 'LOW_CONFIDENCE');
  // minAccelNorm = -1 means "unknown" → no free-fall check
  assert.equal(classify(F([95], [0], [0], { minAccelNorm: -1 }), C).id, 'KICKFLIP');
});

test('confidence formula: 0.5 + 0.5·clamp(minMargin/0.5)', () => {
  // flip ratio 95/55 = 1.727 (margin .727), shove 0 (margin 1), pitch 10/110 (margin .909) → min .727 → 1.0
  assert.equal(classify(F([95], [0], [10]), C).confidence, 1);
  // flip ratio 66/55 = 1.2 → margin 0.2 → 0.5 + 0.5·0.4 = 0.7
  assert.ok(Math.abs(classify(F([66], [0], [0]), C).confidence - 0.7) < 1e-9);
});

test('quality labels in Spanish (Sucio / Limpio / Fluido / Perfecto)', () => {
  assert.equal(qualityLabel(0.39).es, 'Sucio');
  assert.equal(qualityLabel(0.4).es, 'Limpio');
  assert.equal(qualityLabel(0.7).es, 'Fluido');
  assert.equal(qualityLabel(0.88).es, 'Perfecto');
});

test('difficulty scaling (withDifficulty) only scales angle thresholds', () => {
  const easy = withDifficulty(C, 0.7);
  assert.equal(classify(F([45], [0], [0]), C).ok, false);
  assert.equal(classify(F([45], [0], [0]), easy).id, 'KICKFLIP');
  assert.equal(easy.flipPeakRate, C.flipPeakRate);
});
