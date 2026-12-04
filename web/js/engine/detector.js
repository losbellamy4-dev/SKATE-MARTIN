// Stateful trick detector (docs/ENGINE_SPEC.md §4): ARMED → ACTIVE → LANDING → COOLDOWN.
// Faithful port of engine/.../detection/TrickDetector.kt. Times in milliseconds.
// Feed rider-axis angular rates (rad/s) at the sensor rate.

import { RAD, DEG, clamp } from './math.js';
import { DEFAULT_DETECTOR_CONFIG } from './config.js';
import { classify } from './classifier.js';

const clamp01 = (v) => clamp(v, 0, 1);

export class TrickDetector {
  constructor(config = {}) {
    this.config = { ...DEFAULT_DETECTOR_CONFIG, ...config };
    /** Marks produced results as coming from the simulator (never presented as real recognition). */
    this.simulated = false;
    this.state = 'ARMED';
    this.lastMs = null;
    this.preTheta = [0, 0, 0];
    this.prePeak = [0, 0, 0];
    this.theta = [0, 0, 0];
    this.exc = [0, 0, 0];
    this.peak = [0, 0, 0];
    this.signState = [0, 0, 0];
    this.signChanges = [0, 0, 0];
    this.windowStartMs = 0;
    this.quietSinceMs = null;
    this.peakPassedSinceMs = null;
    this.samples = 0;
    this.peakLin = 0;
    this.minAccel = Infinity;
    this.freeFallSinceMs = null;
    this.freeFallDetected = false;
    this.pending = null;
    this.landingStartMs = 0;
    this.landingQuietSinceMs = null;
    this.landingRecentSum = 0;
    this.landingRecentN = 0;
    this.cooldownStartMs = 0;
    this.rearmQuietSinceMs = null;
  }

  /** Live access for telemetry UIs: current integrated angle per axis (deg). */
  liveAnglesDeg() { return this.theta.map((t) => t * RAD); }

  reset() {
    this.state = 'ARMED';
    this.lastMs = null;
    this.preTheta = [0, 0, 0];
    this.prePeak = [0, 0, 0];
    this._clearWindow();
    this.pending = null;
    this.rearmQuietSinceMs = null;
  }

  _clearWindow() {
    this.theta = [0, 0, 0]; this.exc = [0, 0, 0]; this.peak = [0, 0, 0];
    this.signState = [0, 0, 0]; this.signChanges = [0, 0, 0];
    this.quietSinceMs = null; this.peakPassedSinceMs = null; this.samples = 0; this.peakLin = 0;
    this.minAccel = Infinity; this.freeFallSinceMs = null; this.freeFallDetected = false;
  }

  /**
   * @param {number} t timestamp (ms)
   * @param {{flip:number,shove:number,pitch:number}} rates rider rates (rad/s)
   * @param {number} linearAccel |gravity-free acceleration| (m/s²), informative
   * @param {number} accelNorm |raw accelerometer| (m/s²) for free-fall safety; -1 if unknown
   * @returns {Array<object>} events
   */
  process(t, rates, linearAccel = 0, accelNorm = -1) {
    const dt = (this.lastMs === null || t <= this.lastMs) ? 0 : Math.min((t - this.lastMs) / 1000, 0.05);
    this.lastMs = t;
    const c = this.config;
    const r = [rates.flip, rates.shove, rates.pitch];
    const mag = Math.hypot(r[0], r[1], r[2]);
    const events = [];
    const emit = (e) => events.push(e);

    switch (this.state) {
      case 'ARMED': {
        if (mag < c.quietRate) {
          this.preTheta = [0, 0, 0]; this.prePeak = [0, 0, 0];
        } else {
          for (let i = 0; i < 3; i++) {
            this.preTheta[i] += r[i] * dt;
            this.prePeak[i] = Math.max(this.prePeak[i], Math.abs(r[i]));
          }
        }
        if (mag >= c.startRate) {
          this._clearWindow();
          this.windowStartMs = t;
          for (let i = 0; i < 3; i++) {
            this.theta[i] = this.preTheta[i]; this.exc[i] = this.preTheta[i]; this.peak[i] = this.prePeak[i];
          }
          this._accumulate(r, 0, t, linearAccel, accelNorm);
          this.state = 'ACTIVE';
          emit({ type: 'pop', t, simulated: this.simulated });
        }
        break;
      }
      case 'ACTIVE': {
        this._accumulate(r, dt, t, linearAccel, accelNorm);
        const durMs = t - this.windowStartMs;
        if (mag < c.quietRate) {
          if (this.quietSinceMs === null) this.quietSinceMs = t;
        } else this.quietSinceMs = null;
        const quietLong = this.quietSinceMs !== null && (t - this.quietSinceMs) >= c.quietTimeMs;

        // "All significant axes passed their peak and none is still building outwards".
        let anySignificant = false;
        let allPassed = true;
        let building = false;
        for (let i = 0; i < 3; i++) {
          const minDeg = this._minDegFor(i) * DEG;
          if (Math.abs(this.exc[i]) >= minDeg) {
            anySignificant = true;
            if (Math.abs(this.theta[i]) >= c.peakPassedRatio * Math.abs(this.exc[i])) allPassed = false;
          }
          if (Math.abs(r[i]) > c.quietRate && r[i] * this.theta[i] > 0 && Math.abs(this.theta[i]) >= 0.5 * Math.abs(this.exc[i])) {
            building = true;
          }
        }
        if (anySignificant && allPassed && !building) {
          if (this.peakPassedSinceMs === null) this.peakPassedSinceMs = t;
        } else this.peakPassedSinceMs = null;
        const peakDone = this.peakPassedSinceMs !== null && (t - this.peakPassedSinceMs) >= c.peakPassedMs;

        if (this.freeFallDetected || quietLong || peakDone || durMs > c.maxDurationMs) {
          let effectiveDur;
          if (quietLong) effectiveDur = this.quietSinceMs - this.windowStartMs;
          else if (peakDone) effectiveDur = this.peakPassedSinceMs - this.windowStartMs;
          else effectiveDur = durMs;
          this._finalizeWindow(t, effectiveDur, emit);
        }
        break;
      }
      case 'LANDING': {
        if (accelNorm >= 0 && accelNorm < c.freeFallAccel) {
          // Released during the landing phase: void the trick for safety.
          const p = this.pending;
          this.pending = null;
          emit({ type: 'rejected', t, reason: 'FREE_FALL', features: p ? p.features : null, simulated: this.simulated });
          this._enterCooldown(t);
        } else {
          for (let i = 0; i < 3; i++) this.theta[i] += r[i] * dt;
          this.landingRecentSum = this.landingRecentSum * 0.85 + mag * 0.15;
          this.landingRecentN++;
          if (mag < c.quietRate) {
            if (this.landingQuietSinceMs === null) this.landingQuietSinceMs = t;
          } else this.landingQuietSinceMs = null;
          const elapsed = t - this.landingStartMs;
          const quietDone = this.landingQuietSinceMs !== null && (t - this.landingQuietSinceMs) >= c.landingQuietMs;
          if (quietDone || elapsed >= c.landingMaxMs) {
            const p = this.pending;
            if (p) emit({ type: 'landed', t, result: this._evaluateLanding(p, quietDone, t) });
            this.pending = null;
            this._enterCooldown(t);
          }
        }
        break;
      }
      case 'COOLDOWN': {
        if (mag < c.quietRate) {
          if (this.rearmQuietSinceMs === null) this.rearmQuietSinceMs = t;
        } else this.rearmQuietSinceMs = null;
        const sinceStart = t - this.cooldownStartMs;
        const quietOk = this.rearmQuietSinceMs !== null && (t - this.rearmQuietSinceMs) >= c.rearmQuietMs;
        if (sinceStart >= c.refractoryMs && quietOk) {
          this.state = 'ARMED';
          this.preTheta = [0, 0, 0]; this.prePeak = [0, 0, 0];
        }
        break;
      }
      default: break;
    }
    return events;
  }

  _minDegFor(axis) {
    if (axis === 0) return this.config.flipMinDeg;
    if (axis === 1) return this.config.shoveMinDeg;
    return this.config.popMinDeg;
  }

  _accumulate(r, dt, t, linearAccel, accelNorm) {
    const c = this.config;
    this.samples++;
    this.peakLin = Math.max(this.peakLin, linearAccel);
    if (accelNorm >= 0) {
      this.minAccel = Math.min(this.minAccel, accelNorm);
      if (accelNorm < c.freeFallAccel) {
        if (this.freeFallSinceMs === null) this.freeFallSinceMs = t;
        if ((t - this.freeFallSinceMs) >= c.freeFallMs) this.freeFallDetected = true;
      } else this.freeFallSinceMs = null;
    }
    for (let i = 0; i < 3; i++) {
      const v = r[i];
      this.theta[i] += v * dt;
      if (Math.abs(this.theta[i]) > Math.abs(this.exc[i])) this.exc[i] = this.theta[i];
      this.peak[i] = Math.max(this.peak[i], Math.abs(v));
      const s = v > c.signChangeRate ? 1 : (v < -c.signChangeRate ? -1 : 0);
      if (s !== 0) {
        if (this.signState[i] !== 0 && s !== this.signState[i]) this.signChanges[i]++;
        this.signState[i] = s;
      }
    }
  }

  _features(durationMs) {
    const c = this.config;
    const ax = (i) => ({ excursionDeg: this.exc[i] * RAD, peakRate: this.peak[i], signChanges: this.signChanges[i] });
    let minAccelNorm;
    // Free fall only counts if sustained (freeFallDetected); otherwise report a safe value.
    if (this.freeFallDetected) minAccelNorm = this.minAccel;
    else if (this.minAccel === Infinity) minAccelNorm = -1;
    else minAccelNorm = Math.max(this.minAccel, c.freeFallAccel);
    return {
      flip: ax(0), shove: ax(1), pitch: ax(2),
      durationMs, sampleCount: this.samples, peakLinearAccel: this.peakLin, minAccelNorm,
    };
  }

  _finalizeWindow(t, durationMs, emit) {
    const f = this._features(durationMs);
    const cl = classify(f, this.config);
    if (cl.ok) {
      const result = {
        trick: cl.id, confidence: cl.confidence, quality: cl.q0, q0: cl.q0, landing: null, landed: true,
        features: f, details: cl.details, t, simulated: this.simulated,
      };
      emit({ type: 'recognized', t, result });
      this.pending = result;
      this.state = 'LANDING';
      this.landingStartMs = t;
      this.landingQuietSinceMs = null;
      this.landingRecentSum = 0;
      this.landingRecentN = 0;
    } else {
      emit({ type: 'rejected', t, reason: cl.reason, features: f, simulated: this.simulated });
      this._enterCooldown(t);
    }
  }

  /** Landing = the wrist returns to the start pose and the phone settles (no penalty for the return stroke). */
  _evaluateLanding(p, settled, t) {
    let residual = 0;
    for (let i = 0; i < 3; i++) {
      const minDeg = this._minDegFor(i) * DEG;
      if (Math.abs(this.exc[i]) >= minDeg) residual = Math.max(residual, Math.abs(this.theta[i]) / Math.abs(this.exc[i]));
    }
    const residualNorm = clamp01(residual / 0.8);
    const steadiness = settled ? 1 - clamp01((this.landingRecentSum - 0.3) / 2.0) : 0.15;
    const landing = clamp01(0.6 * (1 - residualNorm) + 0.4 * steadiness);
    const landed = landing >= 0.15;
    const q = clamp01(0.75 * p.quality + 0.25 * landing);
    return { ...p, quality: q, landing, landed, settled, residual, steadiness, t };
  }

  _enterCooldown(t) {
    this.state = 'COOLDOWN';
    this.cooldownStartMs = t;
    this.rearmQuietSinceMs = null;
  }
}
