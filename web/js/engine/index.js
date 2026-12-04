// Public surface of the pure JS engine (no DOM). Mirrors the Kotlin `engine/` module.
export * from './math.js';
export * from './axes.js';
export * from './config.js';
export * from './tricks.js';
export { classify } from './classifier.js';
export { TrickDetector } from './detector.js';
export { createMapper, screenToWorld } from './mapper.js';
export { CalibrationSession, SampleRateEstimator, CALIBRATION_ISSUES, NEUTRAL_CALIBRATION } from './calibration.js';
export { OrientationFilter, ExpSmoother } from './filter.js';
export { MotionInterpreter, MOTION_PRIMITIVES, EMPTY_SNAPSHOT } from './interpreter.js';
export { SkateEngine, DEFAULT_ENGINE_SETTINGS } from './pipeline.js';
export { ScoreEngine, comboMultiplier, qualityMultiplier, freshness } from './score.js';
export { BoardAnimator } from './animator.js';
export { MotionSimulator, GESTURES, concatFrames } from './simulator.js';
export { SkateGame, SKATE_OUTCOMES, SKATE_ROLES } from './skate.js';
export * from './progression.js';
export { CHALLENGES, challengeById, ChallengeTracker } from './challenges.js';
export { ACHIEVEMENTS, achievementById, newlyUnlocked, isMet } from './achievements.js';
export * from './customization.js';
export { createRng } from './rng.js';
export {
  TRACE_MAGIC, TRACE_COLUMNS, MAX_RECORDING_MS, MAX_RECORDING_FRAMES, TRACE_EVENT, TraceFormatError, TraceRecorder,
  quantizeMs, traceEvent, eventKey, traceHeader, writeTrace, parseTrace, replayTrace, replayReport, traceDurationMs, traceRateHz,
} from './trace.js';
