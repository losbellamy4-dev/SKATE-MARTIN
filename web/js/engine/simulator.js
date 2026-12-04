// Motion SIMULATOR — port of engine/.../sim/MotionSimulator.kt.
// Generates synthetic DEVICE-frame sensor sequences (gyro rad/s + accel m/s²) for tests and for the
// in-app SIMULATION mode. A trick gesture = forward wrist stroke (half-sine) + short pause + slower
// return stroke, with cross-axis leakage and Gaussian noise. These are SIMULATIONS, not recordings.

import { createRng } from './rng.js';
import { createMapper } from './mapper.js';
import { DEG, vAdd } from './math.js';
import { G } from './config.js';

/** Target rider-axis excursions (deg) for each trick gesture: [flip, shove, pitch]. */
export const GESTURES = Object.freeze({
  OLLIE: [0, 0, 40],
  NOLLIE: [0, 0, -40],
  SHUVIT: [0, 75, 8],
  FS_SHUVIT: [0, -75, 8],
  SHUVIT_360: [0, 150, 8],
  FS_SHUVIT_360: [0, -150, 8],
  KICKFLIP: [95, 0, 10],
  HEELFLIP: [-95, 0, 10],
  DOUBLE_KICKFLIP: [200, 0, 10],
  DOUBLE_HEELFLIP: [-200, 0, 10],
  VARIAL_KICKFLIP: [90, 75, 10],
  TRE_FLIP: [90, 150, 10],
  HARDFLIP: [90, -75, 10],
  VARIAL_HEELFLIP: [-90, -75, 10],
  LASER_FLIP: [-90, -150, 10],
  INWARD_HEELFLIP: [-90, 75, 10],
  IMPOSSIBLE: [0, 0, 160],
});

const toMapper = (m) => (m && typeof m.riderToDevice === 'function' ? m : createMapper(m || {}));

export class MotionSimulator {
  constructor(seed = 42) {
    this.rng = createRng(seed);
  }

  gestureFor(trickId) { return [...GESTURES[trickId]]; }

  /**
   * @param trickId trick id
   * @param mapperOrOpts AxisMapper (createMapper) or {rotation, stance, invertFlip, invertShove}
   * @param o.intensity scales the excursions (0.7 = timid gesture, 1.3 = strong)
   * @param o.leakage fraction of the main excursion leaking into the other axes
   * @param o.noise gyro noise std (rad/s)
   * @param o.returnScale multiplies the return stroke duration (1 = default, slower > 1)
   * @param o.returnFraction fraction of the excursion undone by the return stroke (0.92 default, 0 = hold)
   */
  generate(trickId, mapperOrOpts, {
    startMs = 0, sampleRateHz = 100, intensity = 1, leakage = 0.10, noise = 0.10,
    leadInMs = 200, tailMs = 500, returnScale = 1, pauseMs = 40, freeFallAtMs = null, returnFraction = 0.92,
  } = {}) {
    const mapper = toMapper(mapperOrOpts);
    const rnd = this.rng;
    const g = this.gestureFor(trickId).map((v) => v * intensity);
    const main = Math.max(...g.map(Math.abs));
    const big = main > 140;
    const strokeMs = big ? 260 : 200;
    const returnMs = (big ? 380 : 320) * returnScale;
    // Cross-axis leakage on the near-zero axes.
    for (let i = 0; i < 3; i++) if (Math.abs(g[i]) < 1) g[i] = rnd.sign() * leakage * main * rnd.next();
    const rates = (tMs) => {
      const out = [0, 0, 0];
      for (let i = 0; i < 3; i++) {
        const exRad = g[i] * DEG;
        if (tMs < 0) out[i] = 0;
        else if (tMs < strokeMs) out[i] = exRad * Math.PI / (2 * strokeMs / 1000) * Math.sin(Math.PI * tMs / strokeMs);
        else if (tMs < strokeMs + pauseMs) out[i] = 0;
        else if (tMs < strokeMs + pauseMs + returnMs) {
          const u = (tMs - strokeMs - pauseMs) / returnMs;
          out[i] = -returnFraction * exRad * Math.PI / (2 * returnMs / 1000) * Math.sin(Math.PI * u);
        } else out[i] = 0;
      }
      return out;
    };
    const total = leadInMs + strokeMs + pauseMs + returnMs + tailMs;
    return this._synth(mapper, startMs, sampleRateHz, total, noise, (tMs) => {
      const r = rates(tMs - leadInMs);
      const tt = tMs - leadInMs;
      const pop = tt >= 0 && tt <= strokeMs ? 2.5 * Math.sin(Math.PI * tt / strokeMs) : 0;
      // Optional SAFETY test: the phone is released (free fall: |a| ≈ 0) for 150 ms.
      const ff = freeFallAtMs !== null && tt >= freeFallAtMs && tt < freeFallAtMs + 150;
      return { r: { flip: r[0], shove: r[1], pitch: r[2] }, up: pop, freeFall: ff };
    });
  }

  /** Phone held still with physiological tremor only. */
  idle(mapperOrOpts, durationMs, startMs = 0, sampleRateHz = 100) {
    return this._synth(toMapper(mapperOrOpts), startMs, sampleRateHz, durationMs, 0.03, () => ({ r: { flip: 0, shove: 0, pitch: 0 }, up: 0 }));
  }

  /** Slow, involuntary hand movements (below trick thresholds). */
  handJitter(mapperOrOpts, durationMs, startMs = 0, sampleRateHz = 100) {
    const rnd = this.rng;
    const f = [0.7 + rnd.next(), 0.5 + rnd.next(), 0.9 + rnd.next()];
    const ph = [rnd.next() * 6.28, rnd.next() * 6.28, rnd.next() * 6.28];
    return this._synth(toMapper(mapperOrOpts), startMs, sampleRateHz, durationMs, 0.08, (tMs) => {
      const t = tMs / 1000;
      return {
        r: {
          flip: 1.2 * Math.sin(2 * Math.PI * f[0] * t + ph[0]),
          shove: 1.0 * Math.sin(2 * Math.PI * f[1] * t + ph[1]),
          pitch: 1.1 * Math.sin(2 * Math.PI * f[2] * t + ph[2]),
        },
        up: 0,
      };
    });
  }

  /** Fast oscillation (shaking the phone): must never produce a trick. */
  shake(mapperOrOpts, durationMs, startMs = 0, sampleRateHz = 100, hz = 6, amp = 9) {
    return this._synth(toMapper(mapperOrOpts), startMs, sampleRateHz, durationMs, 0.1, (tMs) => {
      const s = amp * Math.sin(2 * Math.PI * hz * tMs / 1000);
      return { r: { flip: s, shove: 0.3 * s, pitch: 0.2 * s }, up: 1.5 * s / amp };
    });
  }

  _synth(mapper, startMs, sampleRateHz, durationMs, noise, fn) {
    const rnd = this.rng;
    const out = [];
    const baseDtMs = 1000 / sampleRateHz;
    let tMs = 0;
    // Gravity for a phone held flat, screen up (device +Z up).
    const gravityDevice = [0, 0, G];
    while (tMs <= durationMs) {
      const { r, up, freeFall } = fn(tMs);
      const noisy = {
        flip: r.flip + rnd.gauss() * noise,
        shove: r.shove + rnd.gauss() * noise,
        pitch: r.pitch + rnd.gauss() * noise,
      };
      const gyro = mapper.riderToDevice(noisy);
      const accel = freeFall
        ? [rnd.gauss() * 0.3, rnd.gauss() * 0.3, rnd.gauss() * 0.3]
        : vAdd(gravityDevice, [rnd.gauss() * 0.05, rnd.gauss() * 0.05, up + rnd.gauss() * 0.05]);
      out.push({ t: startMs + tMs, gyro, accel });
      tMs += baseDtMs * (1 + (rnd.next() - 0.5) * 0.06);
    }
    return out;
  }
}

/** Concatenates frame lists, re-timing each so they follow each other. */
export function concatFrames(...lists) {
  const out = [];
  let offset = 0;
  for (const list of lists) {
    if (!list.length) continue;
    const t0 = list[0].t;
    const step = list.length > 1 ? list[1].t - list[0].t : 10;
    for (const f of list) out.push({ ...f, t: offset + (f.t - t0) });
    offset = out[out.length - 1].t + step;
  }
  return out;
}
