// Complementary (Mahony-style, proportional only) orientation filter.
// Mirrors engine/.../fusion/OrientationFilter.kt. q maps DEVICE → WORLD (world Z = up).
// Yaw is unobservable (no magnetometer).

import { G, FILTER_CONFIG } from './config.js';
import {
  qIdentity, qNormalize, qMul, qConj, qRotate, qFromRotVec, qFromTwoVectors,
  vLen, vScale, vAdd, vCross, clamp, expAlpha,
} from './math.js';

export class OrientationFilter {
  constructor(kp = FILTER_CONFIG.kp, gravityTolerance = FILTER_CONFIG.gravityTolerance) {
    this.kp = kp;
    this.gravityTolerance = gravityTolerance;
    this.q = qIdentity();
    this.initialized = false;
    this.lastMs = null;
  }

  reset(initial = null) {
    if (initial) { this.q = qNormalize(initial); this.initialized = true; }
    else { this.q = qIdentity(); this.initialized = false; }
    this.lastMs = null;
  }

  update(gyro, accel, t) {
    if (!this.initialized) {
      const an = vLen(accel);
      this.q = an > 1e-3 ? qFromTwoVectors(vScale(accel, 1 / an), [0, 0, 1]) : qIdentity();
      this.initialized = true;
      this.lastMs = t;
      return this.q;
    }
    const dt = this.lastMs === null ? 0 : clamp((t - this.lastMs) / 1000, 0, 0.1);
    this.lastMs = t;
    let w = gyro;
    const an = vLen(accel);
    if (Math.abs(an - G) < this.gravityTolerance * G) {
      const up = vScale(accel, 1 / an);                // measured "up" in device frame
      const upEst = qRotate(qConj(this.q), [0, 0, 1]); // estimated "up" in device frame
      w = vAdd(w, vScale(vCross(up, upEst), this.kp));
    }
    this.q = qNormalize(qMul(this.q, qFromRotVec(vScale(w, dt))));
    return this.q;
  }

  /** What the accelerometer would read at rest given the orientation (device frame). */
  gravityDevice(orientation = this.q) {
    return vScale(qRotate(qConj(orientation), [0, 0, 1]), G);
  }
}

/** First-order low-pass with a time constant in ms (frame-rate independent). */
export class ExpSmoother {
  constructor(tauMs, initial = 0) { this.tauMs = tauMs; this.value = initial; this.primed = false; }
  update(x, dtMs) {
    if (!this.primed) { this.value = x; this.primed = true; }
    else this.value += (x - this.value) * expAlpha(dtMs, this.tauMs);
    return this.value;
  }
  reset(v = 0) { this.value = v; this.primed = false; }
}
