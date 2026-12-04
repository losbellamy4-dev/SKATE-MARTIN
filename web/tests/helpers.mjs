// Shared helpers for the web engine tests (not a test file itself).
import assert from 'node:assert/strict';
import { SkateEngine } from '../js/engine/pipeline.js';

/**
 * Runs frames through the full pipeline (calibration on the first 1.5 s, then detection).
 * Uses the REAL-sensor path (bias subtraction) unless simulated=true.
 */
export function runEngine(frames, settings = {}, { simulated = false, calibrate = true } = {}) {
  const engine = new SkateEngine(settings);
  let i = 0;
  let calibration = null;
  if (calibrate) {
    const cal = engine.newCalibrationSession();
    while (i < frames.length && !cal.isComplete) cal.add(frames[i++]);
    calibration = cal.result();
    assert.ok(calibration.ok, 'calibration should pass: ' + calibration.issues.join(','));
    engine.applyCalibration(calibration);
  }
  const events = [];
  for (; i < frames.length; i++) events.push(...engine.process(frames[i], simulated).events);
  return { events, engine, calibration };
}

export const ofType = (events, type) => events.filter((e) => e.type === type);
export const recognizedIds = (events) => ofType(events, 'recognized').map((e) => e.result.trick);

export const COMBOS = [];
for (const stance of ['regular', 'goofy']) for (const rotation of [90, 270]) COMBOS.push({ stance, rotation });
