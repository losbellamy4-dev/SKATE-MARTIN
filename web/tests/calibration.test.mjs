import { test } from 'node:test';
import assert from 'node:assert/strict';
import { CalibrationSession } from '../js/engine/calibration.js';
import { OrientationFilter } from '../js/engine/filter.js';
import { createRng } from '../js/engine/rng.js';
import { qRotate, qConj, DEG } from '../js/engine/math.js';

function frames({ hz = 100, ms = 1600, bias = [0.02, -0.01, 0.015], gyroNoise = 0.02, accel = [0, 0, 9.81], move = 0 } = {}) {
  const rng = createRng(3);
  const out = [];
  for (let t = 0; t <= ms; t += 1000 / hz) {
    const wob = move * Math.sin(t / 40);
    out.push({
      t,
      gyro: [bias[0] + rng.gauss() * gyroNoise + wob, bias[1] + rng.gauss() * gyroNoise, bias[2] + rng.gauss() * gyroNoise],
      accel: [accel[0] + rng.gauss() * 0.03, accel[1] + rng.gauss() * 0.03, accel[2] + rng.gauss() * 0.03],
    });
  }
  return out;
}

function calibrate(list, opts) {
  const c = new CalibrationSession(opts);
  for (const f of list) { if (c.isComplete) break; c.add(f); }
  return c.result();
}

test('still phone: OK, bias = mean gyro, rate measured', () => {
  const r = calibrate(frames());
  assert.equal(r.ok, true);
  assert.deepEqual(r.issues, []);
  assert.ok(Math.abs(r.gyroBias[0] - 0.02) < 0.01);
  assert.ok(Math.abs(r.gyroBias[1] + 0.01) < 0.01);
  assert.ok(r.sampleRateHz > 95 && r.sampleRateHz < 105);
  assert.ok(r.gyroNoise < 0.08);
});

test('moving phone fails with NOT_STILL (gyro std ≥ 0.08 rad/s)', () => {
  const r = calibrate(frames({ move: 0.5 }));
  assert.equal(r.ok, false);
  assert.ok(r.issues.includes('NOT_STILL'));
});

test('missing gyroscope / bad gravity / too few samples are blocking', () => {
  assert.ok(calibrate(frames(), { hasGyroscope: false }).issues.includes('NO_GYROSCOPE'));
  assert.ok(calibrate(frames({ accel: [0, 0, 5] })).issues.includes('BAD_GRAVITY'));
  const few = new CalibrationSession();
  for (const f of frames({ ms: 100 })) few.add(f);
  assert.ok(few.result().issues.includes('TOO_FEW_SAMPLES'));
});

test('low sample rate and non-flat pose are warnings (non-blocking)', () => {
  const low = calibrate(frames({ hz: 25 }));
  assert.ok(low.issues.includes('LOW_SAMPLE_RATE'));
  assert.equal(low.ok, true);
  const tilted = calibrate(frames({ accel: [9.81 * Math.sin(70 * DEG), 0, 9.81 * Math.cos(70 * DEG)] }));
  assert.ok(tilted.warnings.includes('NOT_FLAT'));
  assert.equal(tilted.ok, true);
});

test('complementary filter: initialises from gravity and integrates gyro', () => {
  const f = new OrientationFilter();
  const g = 9.80665;
  const a = [0, g * Math.sin(30 * DEG), g * Math.cos(30 * DEG)];
  f.update([0, 0, 0], a, 0);
  const up = qRotate(qConj(f.q), [0, 0, 1]);
  assert.ok(Math.abs(up[1] - Math.sin(30 * DEG)) < 1e-6);
  // spin about the world vertical (expressed in device frame) at 1 rad/s: gravity in device frame unchanged
  const upDev = [0, Math.sin(30 * DEG), Math.cos(30 * DEG)];
  for (let t = 10; t <= 1000; t += 10) f.update(upDev, a, t);
  const up2 = qRotate(qConj(f.q), [0, 0, 1]);
  assert.ok(Math.abs(up2[1] - Math.sin(30 * DEG)) < 0.05);
});
