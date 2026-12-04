// Browser motion sensors → device-frame frames {t, gyro rad/s, accel m/s²}.
// DeviceMotionEvent.rotationRate is deg/s (alpha about Z, beta about X, gamma about Y).

import { rotationRateToDevice, normAngle } from '../engine/axes.js';
import { SampleRateEstimator } from '../engine/calibration.js';

const hasWindow = typeof window !== 'undefined';

export function currentScreenAngle() {
  if (!hasWindow) return 0;
  const so = window.screen && window.screen.orientation;
  if (so && typeof so.angle === 'number') return normAngle(so.angle);
  if (typeof window.orientation === 'number') return normAngle(window.orientation); // old iOS: -90 → 270
  return 0;
}

export function isTouchDevice() {
  return hasWindow && (('ontouchstart' in window) || (navigator.maxTouchPoints || 0) > 0);
}

export class SensorHub {
  constructor() {
    this.listeners = new Set();
    this.rate = new SampleRateEstimator();
    this.running = false;
    this.lastEventAt = 0;
    this.validEvents = 0;
    this.status = 'unknown'; // unknown | ok | denied | unavailable | insecure
    this.accelSign = 1;      // some iOS versions report accelerationIncludingGravity inverted
    this._signVotes = 0;
    this._negZ = 0;
    this.lastT = null;
    this._onMotion = this._onMotion.bind(this);
  }

  get supported() { return hasWindow && 'DeviceMotionEvent' in window; }
  get secure() { return hasWindow && window.isSecureContext !== false; }
  get needsPermission() {
    return this.supported && typeof window.DeviceMotionEvent.requestPermission === 'function';
  }
  get live() { return this.running && performance.now() - this.lastEventAt < 800 && this.validEvents > 5; }

  /** Must be called from a user gesture on iOS 13+. */
  async requestPermission() {
    if (!this.supported) { this.status = 'unavailable'; return false; }
    if (!this.secure) { this.status = 'insecure'; return false; }
    if (!this.needsPermission) return true;
    try {
      const r = await window.DeviceMotionEvent.requestPermission();
      if (r !== 'granted') { this.status = 'denied'; return false; }
      return true;
    } catch (_) {
      this.status = 'denied';
      return false;
    }
  }

  start() {
    if (!this.supported || this.running) return;
    window.addEventListener('devicemotion', this._onMotion, { passive: true });
    this.running = true;
  }

  stop() {
    if (!this.running) return;
    window.removeEventListener('devicemotion', this._onMotion);
    this.running = false;
  }

  /** Resolves true if real motion data (with rotationRate) arrives within timeoutMs. */
  probe(timeoutMs = 1500) {
    if (!this.supported) { this.status = 'unavailable'; return Promise.resolve(false); }
    if (!this.secure) { this.status = 'insecure'; return Promise.resolve(false); }
    this.start();
    const startCount = this.validEvents;
    return new Promise((resolve) => {
      const t0 = performance.now();
      const check = () => {
        if (this.validEvents - startCount >= 5) { this.status = 'ok'; resolve(true); return; }
        if (performance.now() - t0 > timeoutMs) {
          if (this.status !== 'denied') this.status = 'unavailable';
          resolve(false);
          return;
        }
        setTimeout(check, 100);
      };
      check();
    });
  }

  subscribe(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  _onMotion(e) {
    const rr = e.rotationRate;
    const ag = e.accelerationIncludingGravity;
    if (!rr || rr.alpha == null || rr.beta == null || rr.gamma == null) return;
    // Event.timeStamp shares performance.now()'s timeline; very old engines used epoch ms → fall back.
    let t = typeof e.timeStamp === 'number' && e.timeStamp > 0 && e.timeStamp < 1e11 ? e.timeStamp : performance.now();
    if (this.lastT !== null && t <= this.lastT) t = this.lastT + (this.rate.rateHz > 0 ? 1000 / this.rate.rateHz : 10);
    this.lastT = t;
    const gyro = rotationRateToDevice(rr);
    let accel = ag && ag.x != null ? [ag.x, ag.y, ag.z] : [0, 0, 9.81];
    // Heuristic: the game is played screen-up, so gravity must read +Z. If a browser reports the
    // opposite sign consistently, flip it (only affects tilt fusion; tricks use the gyroscope).
    if (this._signVotes < 30 && Math.abs(accel[2]) > 6) {
      this._signVotes++;
      if (accel[2] < 0) this._negZ++;
      if (this._signVotes === 30) this.accelSign = this._negZ > 20 ? -1 : 1;
    }
    if (this.accelSign < 0) accel = [-accel[0], -accel[1], -accel[2]];
    this.lastEventAt = performance.now();
    this.validEvents++;
    this.rate.add(t);
    const frame = { t, gyro, accel };
    for (const fn of this.listeners) fn(frame);
  }
}
