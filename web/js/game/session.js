// GameSession — glue between an input source (real sensors or the SIMULATION feeder), the engine
// pipeline (SkateEngine), scoring, board animation and optional challenge tracking.
// Real and simulated frames follow exactly the same path; only the `simulated` flag differs.

import { SkateEngine } from '../engine/pipeline.js';
import { ScoreEngine } from '../engine/score.js';
import { BoardAnimator } from '../engine/animator.js';
import { ChallengeTracker } from '../engine/challenges.js';
import { isBailReason, REJECT_REASONS } from '../engine/config.js';
import { MotionSimulator } from '../engine/simulator.js';
import { createMapper } from '../engine/mapper.js';

/** Calibration from 1.5 s of simulated idle frames, run through the real CalibrationSession. */
export function simulatedCalibration(engine) {
  const s = engine.settings;
  const m = createMapper({ rotation: s.screenRotation, stance: s.stance, invertFlip: s.invertFlip, invertShove: s.invertShove });
  const frames = new MotionSimulator(5).idle(m, 1600, 0, 100);
  const cal = engine.newCalibrationSession();
  for (const f of frames) cal.add(f);
  return cal.result();
}

/** Captures a calibration from the live input (sensors or simulation). Resolves with the result. */
export function captureCalibration(app, engine, { onProgress } = {}) {
  return new Promise((resolve) => {
    const cal = engine.newCalibrationSession();
    let done = false;
    const release = app.input.acquire((frame) => {
      if (done) return;
      cal.add(frame);
      if (onProgress) onProgress(cal.progress, cal);
      if (cal.isComplete) {
        done = true;
        release();
        resolve(cal.result());
      }
    });
  });
}

export class GameSession {
  /**
   * @param {object} app
   * @param {{mode?:string, durationMs?:number|null, challenge?:object|null, onEvent?:Function}} opts
   */
  constructor(app, { mode = 'free', durationMs = null, challenge = null, onEvent = () => {} } = {}) {
    this.app = app;
    this.mode = mode;
    this.durationMs = durationMs;
    this.challenge = challenge;
    this.onEvent = onEvent;
    this.engine = new SkateEngine(app.engineSettings());
    this.animator = new BoardAnimator(app.settings.stance);
    this.animator.sensitivity = app.settings.sensitivity;
    this.score = null;
    this.tracker = null;
    this.running = false;
    this.paused = false;
    this.pausedTotal = 0;
    this.pauseStart = 0;
    this.timeUp = false;
    this.release = null;
    this.lastPose = null;
    this.anySimulated = false;
  }

  get simulated() { return this.app.input.simulated; }

  start(now = performance.now()) {
    this.applySettings();
    const cal = this.simulated || !this.app.calibration ? simulatedCalibration(this.engine) : this.app.calibration;
    this.engine.applyCalibration(cal);
    this.score = new ScoreEngine({}, now);
    this.tracker = this.challenge ? new ChallengeTracker(this.challenge, this.app.stats.bestScore || 0) : null;
    this.startedAt = now;
    this.running = true;
    this.release = this.app.input.acquire((f, sim) => this.onFrame(f, sim));
    this.app.wakeLock.request();
  }

  /** Re-reads stance / inversion / rotation / sensitivity (Ajustes or orientation change). */
  applySettings() {
    const es = this.app.engineSettings();
    this.engine.settings = es;
    this.animator.stance = es.stance;
    this.animator.sensitivity = es.sensitivity;
    this.app.input.sim.setMapper({ rotation: es.screenRotation, stance: es.stance, invertFlip: es.invertFlip, invertShove: es.invertShove });
    if (this.app.board) this.app.board.setStance(es.stance);
  }

  recalibrate(result) {
    this.engine.applyCalibration(result);
  }

  onFrame(frame, simulated) {
    if (!this.running || this.paused) return;
    if (simulated) this.anySimulated = true;
    const { events } = this.engine.process(frame, simulated);
    for (const e of events) this.handleDetector(e);
  }

  handleDetector(e) {
    const { app } = this;
    switch (e.type) {
      case 'pop':
        this.animator.onPop(e.t);
        app.sfx.pop();
        app.haptics.pop();
        this.onEvent({ type: 'pop', simulated: e.simulated });
        break;
      case 'recognized':
        this.animator.onRecognized(e.result.trick, e.t);
        app.sfx.trick();
        this.onEvent({ type: 'recognized', result: e.result });
        break;
      case 'rejected': {
        const bail = isBailReason(e.reason);
        if (bail) this.animator.onRejected(e.t);
        if (e.reason === 'FREE_FALL') { app.sfx.alert(); app.haptics.alert(); } else if (bail) { app.sfx.bail(); app.haptics.bail(); }
        this.onEvent({ type: 'rejected', reason: e.reason, bail, messageEs: REJECT_REASONS[e.reason].messageEs, features: e.features, simulated: e.simulated });
        this.handleScore(this.score.onRejected(e.reason, e.t, e.simulated));
        break;
      }
      case 'landed': {
        const r = e.result;
        this.animator.onLanded(r.landed, e.t);
        if (r.landed) { app.sfx.land(r.quality); app.haptics.land(r.quality >= 0.88); } else { app.sfx.bail(); app.haptics.bail(); }
        this.onEvent({ type: 'landed', result: r });
        this.handleScore(this.score.onLanded(r, e.t));
        break;
      }
      default: break;
    }
  }

  handleScore(list) {
    for (const se of list) {
      if (se.type === 'trickScored' && se.combo && se.combo.size > 1) this.app.sfx.combo(se.combo.size);
      this.onEvent(se);
      if (this.tracker && this.tracker.onScoreEvent(se, this.score.displayScore)) this.onEvent({ type: 'challengeCompleted', challenge: this.challenge });
    }
  }

  elapsed(now) {
    const pausing = this.paused ? now - this.pauseStart : 0;
    return now - this.startedAt - this.pausedTotal - pausing;
  }

  remaining(now) { return this.durationMs ? Math.max(0, this.durationMs - this.elapsed(now)) : null; }

  pause(now = performance.now()) {
    if (this.paused || !this.running) return;
    this.paused = true;
    this.pauseStart = now;
  }

  resume(now = performance.now()) {
    if (!this.paused) return;
    this.pausedTotal += now - this.pauseStart;
    this.paused = false;
    this.engine.reset(); // drop half-finished gestures
  }

  /** Per animation frame: combo banking, challenge/timer checks, board pose. */
  tick(now) {
    if (!this.running) return this.lastPose;
    if (!this.paused) {
      this.handleScore(this.score.tick(now));
      if (this.tracker && this.tracker.onScoreChanged(this.score.displayScore)) this.onEvent({ type: 'challengeCompleted', challenge: this.challenge });
      if (this.durationMs && !this.timeUp && this.elapsed(now) >= this.durationMs) {
        this.timeUp = true;
        if (this.tracker) this.tracker.onTimeUp();
        this.onEvent({ type: 'timeUp' });
      }
    }
    const live = this.paused ? null : this.engine.relativeWorldRotation();
    this.lastPose = this.animator.update(now, live);
    return this.lastPose;
  }

  finish(now = performance.now()) {
    if (!this.running) return null;
    const effectiveNow = now - this.pausedTotal - (this.paused ? now - this.pauseStart : 0);
    const summary = this.score.finish(effectiveNow);
    this.dispose();
    // A session fed (even partly) by the simulator is a simulated session.
    return this.anySimulated && !summary.simulated ? { ...summary, simulated: true } : summary;
  }

  dispose() {
    this.running = false;
    if (this.release) { this.release(); this.release = null; }
    this.app.wakeLock.release();
  }
}
