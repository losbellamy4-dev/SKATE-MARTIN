import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  deviceToScreen, screenToDevice, screenToRider, riderToScreen, normAngle, rotationRateToDevice,
} from '../js/engine/axes.js';
import { createMapper, screenToWorld } from '../js/engine/mapper.js';
import { qFromAxisAngle, qRotate, DEG } from '../js/engine/math.js';

const close = (a, b, eps = 1e-9) => a.every((v, i) => Math.abs(v - b[i]) < eps);

test('device → screen follows the spec table for 0/90/180/270', () => {
  const d = [1, 2, 3];
  assert.deepEqual(deviceToScreen(d, 0), [1, 2, 3]);
  assert.deepEqual(deviceToScreen(d, 90), [-2, 1, 3]);
  assert.deepEqual(deviceToScreen(d, 180), [-1, -2, 3]);
  assert.deepEqual(deviceToScreen(d, 270), [2, -1, 3]);
  assert.deepEqual(deviceToScreen(d, -90), [2, -1, 3]);
  assert.equal(normAngle(-90), 270);
  assert.equal(normAngle(450), 90);
});

test('screen → device is the exact inverse for every rotation', () => {
  for (const a of [0, 90, 180, 270]) {
    const d = [0.3, -1.7, 2.2];
    assert.ok(close(screenToDevice(deviceToScreen(d, a), a), d));
  }
});

test('rider axes signs: regular / goofy / invert flags', () => {
  // ωs.x < 0 → near (heel) edge rises → kickflip direction (+flip)
  assert.equal(screenToRider([-1, 0, 0], { stance: 'regular' }).flip, 1);
  // regular: ωs.z < 0 (clockwise from above) → tail (right) to heels → backside (+shove)
  assert.equal(screenToRider([0, 0, -1], { stance: 'regular' }).shove, 1);
  assert.equal(screenToRider([0, 0, 1], { stance: 'goofy' }).shove, 1);
  // regular: ωs.y > 0 raises the left end (nose) → +pitch; goofy mirrored
  assert.equal(screenToRider([0, 1, 0], { stance: 'regular' }).pitch, 1);
  assert.equal(screenToRider([0, -1, 0], { stance: 'goofy' }).pitch, 1);
  assert.equal(screenToRider([-1, 0, 0], { invertFlip: true }).flip, -1);
  assert.equal(screenToRider([0, 0, -1], { invertShove: true }).shove, -1);
});

test('rider ↔ screen round trip with all options', () => {
  for (const stance of ['regular', 'goofy']) for (const invertFlip of [false, true]) for (const invertShove of [false, true]) {
    const o = { stance, invertFlip, invertShove };
    const r = { flip: 1.5, shove: -2.5, pitch: 0.7 };
    const back = screenToRider(riderToScreen(r, o), o);
    assert.ok(close([back.flip, back.shove, back.pitch], [r.flip, r.shove, r.pitch]));
  }
});

test('DeviceMotion rotationRate (deg/s) maps to device rad/s (x=beta, y=gamma, z=alpha)', () => {
  const v = rotationRateToDevice({ alpha: 180, beta: 90, gamma: -45 });
  assert.ok(close(v, [Math.PI / 2, -Math.PI / 4, Math.PI], 1e-12));
});

test('mapper rotation conjugation matches vector mapping', () => {
  for (const rotation of [0, 90, 180, 270]) {
    const m = createMapper({ rotation });
    const q = qFromAxisAngle([0.2, 0.9, -0.4], 37 * DEG);
    const v = [0.3, -0.5, 0.8];
    // screen(q · v) == qs · screen(v)
    const lhs = m.deviceToScreen(qRotate(q, v));
    const rhs = qRotate(m.rotationDeviceToScreen(q), m.deviceToScreen(v));
    assert.ok(close(lhs, rhs, 1e-9));
    const lw = screenToWorld(m.deviceToScreen(qRotate(q, v)));
    const rw = qRotate(m.rotationDeviceToWorld(q), screenToWorld(m.deviceToScreen(v)));
    assert.ok(close(lw, rw, 1e-9));
  }
});
