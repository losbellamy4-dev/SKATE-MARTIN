// Skate "physics" for presentation — faithful port of engine/.../physics/BoardAnimator.kt.
// Live tilt mirroring with smoothing & sensitivity, immediate hop on pop, canonical trick rotations
// once recognized, bail wobble and a simple rolling speed model.
// Rotations (docs/ENGINE_SPEC.md §7): q_total = q_tilt · q_trick · q_base. World: X right, Y up, Z to viewer.

import { ANIM_CONFIG } from './config.js';
import { TRICK_BY_ID } from './tricks.js';
import {
  DEG, clamp, easeInOutCubic, expAlpha, qIdentity, qMul, qNormalize, qSlerp, qFromAxisAngle,
  qScaled, qClampAngle, qTwistAngle,
} from './math.js';

const X = [1, 0, 0];
const Y = [0, 1, 0];
const Z = [0, 0, 1];
const axisDeg = (axis, deg) => qFromAxisAngle(axis, deg * DEG);

export class BoardAnimator {
  constructor(stance = 'regular') {
    this.sensitivity = 1;
    this.maxTiltDeg = ANIM_CONFIG.maxTiltDeg;
    this.airtimeMs = ANIM_CONFIG.airtimeMs;
    this.hopHeight = ANIM_CONFIG.hopHeight;
    this.tiltTauMs = ANIM_CONFIG.tiltTauMs;
    this.tilt = qIdentity();
    this.yawOffset = 0;
    this.lastMs = null;
    this.popMs = null;
    this.airEndMs = null;
    this.trick = null;
    this.trickStartMs = null;
    this.trickEndMs = null;
    this.bailStartMs = null;
    this.lastTrickForPose = null;
    this.speed = 2.5;
    this.distance = 0;
    this.stance = stance;
  }

  get stance() { return this._stance; }
  set stance(v) { this._stance = v === 'goofy' ? 'goofy' : 'regular'; this.base = this._stance === 'regular' ? axisDeg(Y, 180) : qIdentity(); }

  get inAir() { return this.popMs !== null; }

  onPop(nowMs) {
    if (this.popMs !== null) return;
    this.popMs = nowMs;
    this.airEndMs = nowMs + this.airtimeMs;
    this.trick = null;
    this.bailStartMs = null;
  }

  onRecognized(trickId, nowMs) {
    if (this.popMs === null) this.onPop(nowMs);
    this.trick = trickId;
    this.trickStartMs = nowMs;
    const minSpin = ANIM_CONFIG.minSpinMs;
    if (this.airEndMs - 60 - nowMs < minSpin) this.airEndMs = nowMs + minSpin + 60;
    this.trickEndMs = this.airEndMs - 60;
    this.lastTrickForPose = trickId;
  }

  onRejected(nowMs) {
    this.trick = null;
    this.bailStartMs = Math.max(nowMs, this.airEndMs === null ? nowMs : this.airEndMs);
    if (this.popMs === null) this.bailStartMs = nowMs;
  }

  onLanded(landed, nowMs) {
    if (!landed) this.bailStartMs = Math.max(nowMs, this.airEndMs === null ? nowMs : this.airEndMs);
    this.speed = Math.max(Math.min(8, this.speed + (landed ? 0.4 : -0.8)), 1.2);
  }

  /** "Push" gesture: board accelerates. */
  onPush() { this.speed = Math.min(8, this.speed + 1.5); }

  /** Plays a full trick instantly (trick index demos, S.K.A.T.E. replays, previews). */
  playDemo(trickId, nowMs) {
    this.popMs = null;
    this.onPop(nowMs);
    this.onRecognized(trickId, nowMs + 120);
  }

  /** @param liveWorld phone rotation relative to calibration, in WORLD frame (null = keep level). */
  update(nowMs, liveWorld) {
    const dtMs = this.lastMs === null ? 16 : clamp(nowMs - this.lastMs, 0, 100);
    this.lastMs = nowMs;

    // Rolling model.
    this.speed = Math.max(1.2, this.speed - 0.15 * dtMs / 1000);
    this.distance += this.speed * dtMs / 1000;

    // Live tilt (frozen & levelled during air/bail).
    const airborne = this.popMs !== null || this.bailStartMs !== null;
    let target = qIdentity();
    if (!airborne && liveWorld) {
      // High-pass the yaw (no magnetometer → slow drift); keep tilts.
      const yaw = qTwistAngle(liveWorld, Y);
      this.yawOffset += (yaw - this.yawOffset) * expAlpha(dtMs, 2500);
      const deYawed = qMul(qFromAxisAngle(Y, -this.yawOffset), liveWorld);
      target = qClampAngle(qScaled(deYawed, this.sensitivity), this.maxTiltDeg * DEG);
    }
    this.tilt = qSlerp(this.tilt, target, expAlpha(dtMs, airborne ? 120 : this.tiltTauMs));

    let height = 0;
    let qTrick = qIdentity();
    let phase = 'RIDING';
    const s = this._stance === 'regular' ? -1 : 1;

    if (this.popMs !== null) {
      phase = 'AIR';
      const total = Math.max(this.airEndMs - this.popMs, 1);
      const u = clamp((nowMs - this.popMs) / total, 0, 1);
      height = this.hopHeight * 4 * u * (1 - u);
      const noseUp = ANIM_CONFIG.noseUpDeg * (u < 0.25 ? u / 0.25 : Math.max(0, 1 - (u - 0.25) / 0.35));
      let phi = 0;
      let psi = 0;
      let theta = 0;
      const t = this.trick ? TRICK_BY_ID[this.trick] : null;
      if (t && this.trickEndMs > this.trickStartMs) {
        const p = easeInOutCubic((nowMs - this.trickStartMs) / (this.trickEndMs - this.trickStartMs));
        phi = 360 * t.flips * p;
        psi = t.shoveDeg * p;
        theta = t.pitchDeg * p;
      }
      const qFlip = axisDeg(X, -phi);
      const qPitch = axisDeg(Z, s * (theta + noseUp));
      const qShove = axisDeg(Y, s * psi);
      qTrick = qMul(qMul(qShove, qPitch), qFlip);
      if (nowMs >= this.airEndMs) {
        this.popMs = null;
        this.trick = null;
        height = 0;
        qTrick = qIdentity();
        phase = 'RIDING';
      }
    }

    if (this.bailStartMs !== null && this.bailStartMs <= nowMs && this.popMs === null) {
      const e = nowMs - this.bailStartMs;
      if (e > 900) {
        this.bailStartMs = null;
      } else {
        phase = 'BAIL';
        const damp = Math.exp(-e / 260);
        const wob = Math.sin(e / 1000 * 2 * Math.PI * 3.2) * damp;
        qTrick = qMul(axisDeg(Y, 28 * damp + 10 * wob), axisDeg(X, 18 * wob));
        height = 0.05 * damp;
      }
    }

    const rotation = qNormalize(qMul(qMul(this.tilt, qTrick), this.base));
    const shadow = clamp(1 - height / (this.hopHeight * 1.6), 0, 1);
    return {
      rotation, height, phase, trick: phase === 'AIR' ? this.lastTrickForPose : null,
      distance: this.distance, speed: this.speed, shadow,
    };
  }
}
