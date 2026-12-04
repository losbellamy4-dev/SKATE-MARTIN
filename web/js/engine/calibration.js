// Calibration — mirrors engine/.../calibration/Calibration.kt (docs/ENGINE_SPEC.md §3).
// Collects frames while the user holds the phone still in a comfortable pose.

import { G, CALIBRATION_CONFIG } from './config.js';
import { vAdd, vSub, vScale, vDot, vLen, qIdentity, qFromTwoVectors, qNormalize, RAD, clamp } from './math.js';

export const CALIBRATION_ISSUES = Object.freeze({
  NO_GYROSCOPE: { blocking: true, messageEs: 'Este dispositivo no tiene giroscopio: sólo podrás jugar en modo simulación.' },
  NO_ACCELEROMETER: { blocking: true, messageEs: 'No se detecta acelerómetro.' },
  TOO_FEW_SAMPLES: { blocking: true, messageEs: 'No llegan suficientes datos de los sensores. Inténtalo de nuevo.' },
  NOT_STILL: { blocking: true, messageEs: 'Mantén el móvil quieto durante la calibración.' },
  BAD_GRAVITY: { blocking: true, messageEs: 'La lectura de gravedad es anómala: apoya los codos y repite.' },
  LOW_SAMPLE_RATE: { blocking: false, messageEs: 'Frecuencia de muestreo baja: el reconocimiento puede ser menos preciso.' },
  NOT_FLAT: { blocking: false, messageEs: 'Sujeta el móvil más plano, como una tabla (pantalla hacia arriba).' },
});

const isBlocking = (id) => CALIBRATION_ISSUES[id] && CALIBRATION_ISSUES[id].blocking;

function makeResult(o) {
  const issues = [...new Set(o.issues)];
  return Object.freeze({
    ...o,
    issues,
    ok: !issues.some(isBlocking),
    warnings: issues.filter((i) => !isBlocking(i)),
  });
}

/** Neutral calibration used for simulation mode / before calibrating. */
export const NEUTRAL_CALIBRATION = makeResult({
  gyroBias: [0, 0, 0], referenceOrientation: qIdentity(), gravityDevice: [0, 0, G], sampleRateHz: 100,
  gyroNoise: 0, accelNoise: 0, tiltFromFlatDeg: 0, sampleCount: 0, issues: [],
});

function gyroStd(list) {
  if (list.length < 2) return 0;
  let m = [0, 0, 0];
  for (const f of list) m = vAdd(m, f.gyro);
  m = vScale(m, 1 / list.length);
  let v = 0;
  for (const f of list) { const d = vSub(f.gyro, m); v += vDot(d, d); }
  return Math.sqrt(v / list.length);
}

export class CalibrationSession {
  constructor({
    durationMs = CALIBRATION_CONFIG.durationMs, hasGyroscope = true, hasAccelerometer = true,
    maxGyroStd = CALIBRATION_CONFIG.maxGyroStd, maxAccelStd = CALIBRATION_CONFIG.maxAccelStd,
    minRateHz = CALIBRATION_CONFIG.minRateHz,
  } = {}) {
    Object.assign(this, { durationMs, hasGyroscope, hasAccelerometer, maxGyroStd, maxAccelStd, minRateHz });
    this.frames = [];
  }

  add(frame) { this.frames.push(frame); }

  get elapsedMs() {
    const f = this.frames;
    return f.length < 2 ? 0 : f[f.length - 1].t - f[0].t;
  }

  get progress() { return clamp(this.elapsedMs / this.durationMs, 0, 1); }
  get isComplete() { return this.elapsedMs >= this.durationMs; }
  /** Live stillness indicator for the UI. */
  get currentGyroStd() { return gyroStd(this.frames.slice(-60)); }

  result() {
    const issues = [];
    if (!this.hasGyroscope) issues.push('NO_GYROSCOPE');
    if (!this.hasAccelerometer) issues.push('NO_ACCELEROMETER');
    const frames = this.frames;
    if (frames.length < CALIBRATION_CONFIG.minSamples) {
      issues.push('TOO_FEW_SAMPLES');
      return makeResult({
        gyroBias: [0, 0, 0], referenceOrientation: qIdentity(), gravityDevice: [0, 0, G], sampleRateHz: 0,
        gyroNoise: 0, accelNoise: 0, tiltFromFlatDeg: 0, sampleCount: frames.length, issues,
      });
    }
    const n = frames.length;
    let gSum = [0, 0, 0];
    let aSum = [0, 0, 0];
    for (const f of frames) { gSum = vAdd(gSum, f.gyro); aSum = vAdd(aSum, f.accel); }
    const bias = vScale(gSum, 1 / n);
    const aMean = vScale(aSum, 1 / n);
    let gVar = 0;
    let aVar = 0;
    for (const f of frames) {
      const dg = vSub(f.gyro, bias); gVar += vDot(dg, dg);
      const da = vSub(f.accel, aMean); aVar += vDot(da, da);
    }
    const gStd = Math.sqrt(gVar / n);
    const aStd = Math.sqrt(aVar / n);
    const spanS = (frames[n - 1].t - frames[0].t) / 1000;
    const rate = spanS > 0 ? (n - 1) / spanS : 0;
    const aNorm = vLen(aMean);
    if (gStd > this.maxGyroStd || aStd > this.maxAccelStd) issues.push('NOT_STILL');
    if (Math.abs(aNorm - G) > CALIBRATION_CONFIG.gravityTol) issues.push('BAD_GRAVITY');
    if (rate < this.minRateHz) issues.push('LOW_SAMPLE_RATE');
    const tilt = aNorm > 1e-3 ? Math.acos(clamp(aMean[2] / aNorm, -1, 1)) * RAD : 90;
    if (tilt > 60) issues.push('NOT_FLAT');
    const last = frames[n - 1];
    const reference = last.rotation ? qNormalize(last.rotation)
      : (aNorm > 1e-3 ? qFromTwoVectors(vScale(aMean, 1 / aNorm), [0, 0, 1]) : qIdentity());
    return makeResult({
      gyroBias: this.hasGyroscope ? bias : [0, 0, 0],
      referenceOrientation: reference,
      gravityDevice: aMean,
      sampleRateHz: rate,
      gyroNoise: gStd,
      accelNoise: aStd,
      tiltFromFlatDeg: tilt,
      sampleCount: n,
      issues,
    });
  }
}

/** Estimates the real sensor sampling rate from timestamps (adapts to each device). */
export class SampleRateEstimator {
  constructor() { this.reset(); }
  add(t) {
    if (this.lastMs !== null && t > this.lastMs) {
      const dt = t - this.lastMs;
      if (dt < 250) this.avgDtMs = this.avgDtMs === 0 ? dt : this.avgDtMs * 0.95 + dt * 0.05;
    }
    this.lastMs = t;
    this.samples++;
  }
  get rateHz() { return this.avgDtMs <= 0 ? 0 : 1000 / this.avgDtMs; }
  reset() { this.lastMs = null; this.avgDtMs = 0; this.samples = 0; }
}

/** Builds a calibration result from stored values (used to read sensor traces back, see trace.js). */
export { makeResult as makeCalibrationResult };
