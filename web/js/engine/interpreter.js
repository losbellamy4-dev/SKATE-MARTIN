// Motion primitives for HUD / calibration test screen.
// Mirrors engine/.../motion/MotionInterpreter.kt: tilt vs rotation vs translation vs vibration vs tremor,
// with hysteresis and hold times so short accidental movements are not reported.

import { RAD, qRotate, vLen, expAlpha } from './math.js';

export const MOTION_PRIMITIVES = Object.freeze({
  STILL: 'Quieto',
  TILT_LEFT: 'Inclinación izquierda',
  TILT_RIGHT: 'Inclinación derecha',
  TILT_FORWARD: 'Inclinación adelante',
  TILT_BACK: 'Inclinación atrás',
  DIAGONAL: 'Inclinación diagonal',
  MOVE_UP: 'Movimiento arriba',
  MOVE_DOWN: 'Movimiento abajo',
  MOVE_LEFT: 'Movimiento izquierda',
  MOVE_RIGHT: 'Movimiento derecha',
  MOVE_FORWARD: 'Movimiento adelante',
  MOVE_BACK: 'Movimiento atrás',
  ROTATING: 'Rotación',
  SHAKE: 'Vibración',
  TREMOR: 'Movimiento involuntario',
});

export const EMPTY_SNAPSHOT = Object.freeze({
  t: 0, tiltRightDeg: 0, tiltForwardDeg: 0, yawDeg: 0, rates: { flip: 0, shove: 0, pitch: 0 },
  angularSpeed: 0, linearAccelScreen: [0, 0, 0], primitives: ['STILL'], noiseLevel: 0,
});

export class MotionInterpreter {
  constructor({
    tiltOnDeg = 12, tiltOffDeg = 8, tiltHoldMs = 150, moveAccel = 2.5, moveHoldMs = 250,
    rotatingRate = 2.0, shakeRms = 0.8, tremorRms = 0.06,
  } = {}) {
    Object.assign(this, { tiltOnDeg, tiltOffDeg, tiltHoldMs, moveAccel, moveHoldMs, rotatingRate, shakeRms, tremorRms });
    this.reset();
  }

  reset() {
    this.lastMs = null;
    this.tiltOn = [false, false, false, false]; // left, right, forward, back
    this.tiltCandidateSince = [null, null, null, null];
    this.moveUntil = [0, 0, 0, 0, 0, 0];        // up, down, left, right, forward, back (expiry ms)
    this.lowPass = [0, 0, 0];
    this.hfEnergy = 0;
    this.signFlips = 0;
    this.lastSign = [0, 0, 0];
  }

  /**
   * @param relativeScreen rotation since calibration in SCREEN frame (quat [x,y,z,w])
   * @param gyroScreen angular velocity in screen frame (rad/s)
   * @param rates rider rates
   * @param linearAccelScreen gravity-free acceleration in screen frame (m/s²)
   */
  update(t, relativeScreen, gyroScreen, rates, linearAccelScreen) {
    const dtMs = this.lastMs === null ? 10 : Math.min(Math.max(t - this.lastMs, 0), 100);
    this.lastMs = t;
    const up = qRotate(relativeScreen, [0, 0, 1]);
    const tiltRight = Math.atan2(up[0], up[2]) * RAD;
    const tiltForward = Math.atan2(up[1], up[2]) * RAD;
    const lx = qRotate(relativeScreen, [1, 0, 0]);
    const yaw = Math.atan2(lx[1], lx[0]) * RAD;
    const speed = vLen(gyroScreen);

    // High-frequency gyro energy (vibration/tremor detector).
    const a = expAlpha(dtMs, 80);
    let hf = 0;
    for (let i = 0; i < 3; i++) {
      const g = gyroScreen[i];
      this.lowPass[i] += (g - this.lowPass[i]) * a;
      const h = g - this.lowPass[i];
      hf += h * h;
      const s = h > 0.3 ? 1 : (h < -0.3 ? -1 : 0);
      if (s !== 0 && this.lastSign[i] !== 0 && s !== this.lastSign[i]) this.signFlips += 1;
      if (s !== 0) this.lastSign[i] = s;
    }
    this.hfEnergy += (hf - this.hfEnergy) * expAlpha(dtMs, 250);
    this.signFlips *= 1 - expAlpha(dtMs, 400);
    const noise = Math.sqrt(this.hfEnergy);

    const prims = [];
    const slow = speed < 1.0;
    const tiltValues = [-tiltRight, tiltRight, tiltForward, -tiltForward];
    for (let i = 0; i < 4; i++) {
      const v = tiltValues[i];
      if (this.tiltOn[i]) {
        if (v < this.tiltOffDeg) this.tiltOn[i] = false;
      } else if (v > this.tiltOnDeg && slow) {
        if (this.tiltCandidateSince[i] === null) this.tiltCandidateSince[i] = t;
        if (t - this.tiltCandidateSince[i] >= this.tiltHoldMs) this.tiltOn[i] = true;
      } else this.tiltCandidateSince[i] = null;
    }
    if (this.tiltOn[0]) prims.push('TILT_LEFT');
    if (this.tiltOn[1]) prims.push('TILT_RIGHT');
    if (this.tiltOn[2]) prims.push('TILT_FORWARD');
    if (this.tiltOn[3]) prims.push('TILT_BACK');
    if ((this.tiltOn[0] || this.tiltOn[1]) && (this.tiltOn[2] || this.tiltOn[3])) prims.push('DIAGONAL');

    // Translation impulses (screen frame: x right, y forward/away, z up).
    const la = linearAccelScreen;
    if (speed < 3) { // big rotations produce fake linear acceleration; ignore them
      const until = t + this.moveHoldMs;
      if (la[2] > this.moveAccel) this.moveUntil[0] = until;
      if (la[2] < -this.moveAccel) this.moveUntil[1] = until;
      if (la[0] < -this.moveAccel) this.moveUntil[2] = until;
      if (la[0] > this.moveAccel) this.moveUntil[3] = until;
      if (la[1] > this.moveAccel) this.moveUntil[4] = until;
      if (la[1] < -this.moveAccel) this.moveUntil[5] = until;
    }
    const moves = ['MOVE_UP', 'MOVE_DOWN', 'MOVE_LEFT', 'MOVE_RIGHT', 'MOVE_FORWARD', 'MOVE_BACK'];
    for (let i = 0; i < 6; i++) if (this.moveUntil[i] > t) prims.push(moves[i]);

    if (speed >= this.rotatingRate) prims.push('ROTATING');
    if (noise >= this.shakeRms && this.signFlips > 3) prims.push('SHAKE');
    else if (noise >= this.tremorRms && speed < this.rotatingRate && prims.length === 0) prims.push('TREMOR');
    if (prims.length === 0 || (prims.length === 1 && prims[0] === 'TREMOR' && Math.abs(speed) < 0.3)) prims.push('STILL');
    return {
      t, tiltRightDeg: tiltRight, tiltForwardDeg: tiltForward, yawDeg: yaw, rates, angularSpeed: speed,
      linearAccelScreen: la, primitives: prims, noiseLevel: noise,
    };
  }
}
