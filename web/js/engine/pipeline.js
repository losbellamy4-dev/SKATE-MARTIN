// SkateEngine — facade of the whole control pipeline (mirrors engine/.../SkateEngine.kt):
// bias removal → fusion → axis mapping → motion interpretation → trick detection.
// One instance per game screen; call process() for every sensor (or simulated) frame.
// Frame: { t: ms, gyro: [x,y,z] rad/s DEVICE frame, accel: [x,y,z] m/s² incl. gravity, rotation?: quat }.

import { DEFAULT_DETECTOR_CONFIG, withDifficulty } from './config.js';
import { createMapper } from './mapper.js';
import { OrientationFilter } from './filter.js';
import { TrickDetector } from './detector.js';
import { MotionInterpreter, EMPTY_SNAPSHOT } from './interpreter.js';
import { CalibrationSession, SampleRateEstimator } from './calibration.js';
import { qIdentity, qNormalize, qMul, qConj, vSub, vLen } from './math.js';

export const DEFAULT_ENGINE_SETTINGS = Object.freeze({
  stance: 'regular',
  screenRotation: 90,
  invertFlip: false,
  invertShove: false,
  sensitivity: 1, // visual tilt sensitivity (0.5..2)
  difficulty: 1,  // angle threshold scale: 0.7 = easier, 1.3 = stricter
  detector: DEFAULT_DETECTOR_CONFIG,
});

export class SkateEngine {
  constructor(settings = {}) {
    this.filter = new OrientationFilter();
    this.interpreter = new MotionInterpreter();
    this.sampleRate = new SampleRateEstimator();
    this.detector = new TrickDetector();
    this.calibration = null;
    this.lastSnapshot = EMPTY_SNAPSHOT;
    this.orientation = qIdentity();
    this.relativeDevice = qIdentity();
    this.lastRates = { flip: 0, shove: 0, pitch: 0 };
    this.settings = settings;
  }

  get settings() { return this._settings; }
  set settings(value) {
    this._settings = { ...DEFAULT_ENGINE_SETTINGS, ...(value || {}) };
    const s = this._settings;
    this.mapper = createMapper({ rotation: s.screenRotation, stance: s.stance, invertFlip: s.invertFlip, invertShove: s.invertShove });
    this.detector.config = withDifficulty({ ...DEFAULT_DETECTOR_CONFIG, ...(s.detector || {}) }, s.difficulty || 1);
  }

  get detectorState() { return this.detector.state; }

  newCalibrationSession(opts = {}) { return new CalibrationSession(opts); }

  applyCalibration(result) {
    this.calibration = result;
    this.filter.reset(result.referenceOrientation);
    this.orientation = result.referenceOrientation;
    this.relativeDevice = qIdentity();
    this.detector.reset();
    this.interpreter.reset();
  }

  reset() {
    this.detector.reset();
    this.interpreter.reset();
    this.sampleRate.reset();
  }

  /**
   * Starts a sensor-trace recording (trace.js) from a state that restoreTraceStart() rebuilds exactly
   * on another engine: detector, interpreter and rate estimator are reset and the orientation filter
   * keeps its current orientation with a fresh time base. Returns that orientation ([x,y,z,w], or
   * null if the filter was never initialised), to store in the trace.
   */
  beginTrace() {
    this.reset();
    const start = this.filter.initialized ? [...this.filter.q] : null;
    this.filter.reset(start);
    return start;
  }

  /** Rebuilds on this (fresh) engine the state captured by beginTrace() when a trace was recorded. */
  restoreTraceStart(calibration, filterStart) {
    if (calibration) this.applyCalibration(calibration);
    this.reset();
    this.filter.reset(filterStart || null);
  }

  process(frame, simulated = false) {
    this.sampleRate.add(frame.t);
    const cal = this.calibration;
    const gyro = (simulated || !cal) ? frame.gyro : vSub(frame.gyro, cal.gyroBias);
    const q = frame.rotation ? qNormalize(frame.rotation) : this.filter.update(gyro, frame.accel, frame.t);
    this.orientation = q;
    const ref = cal ? cal.referenceOrientation : qIdentity();
    this.relativeDevice = qNormalize(qMul(qConj(ref), q));
    const gravity = this.filter.gravityDevice(q);
    const linear = vSub(frame.accel, gravity);
    const rates = this.mapper.deviceToRider(gyro);
    this.lastRates = rates;
    const snap = this.interpreter.update(
      frame.t,
      this.mapper.rotationDeviceToScreen(this.relativeDevice),
      this.mapper.deviceToScreen(gyro),
      rates,
      this.mapper.deviceToScreen(linear),
    );
    this.lastSnapshot = snap;
    this.detector.simulated = simulated;
    const events = this.detector.process(frame.t, rates, vLen(linear), vLen(frame.accel));
    return { events, snapshot: snap };
  }

  /** Phone rotation since calibration, in the 3D world frame (feed to BoardAnimator.update). */
  relativeWorldRotation() { return this.mapper.rotationDeviceToWorld(this.relativeDevice); }

  gravityDevice() { return this.filter.gravityDevice(this.orientation); }
}
