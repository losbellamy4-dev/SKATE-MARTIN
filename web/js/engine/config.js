// Constants from docs/ENGINE_SPEC.md (mirrors engine/.../detection/DetectionTypes.kt).
// Do not change values without updating the spec: Android uses the same numbers.

export const DEFAULT_DETECTOR_CONFIG = Object.freeze({
  startRate: 4.0,          // rad/s |ω_rider| that opens a window
  quietRate: 1.5,          // rad/s, below = quiet
  quietTimeMs: 70,         // quiet time that closes a window
  minDurationMs: 60,
  maxDurationMs: 900,
  flipMinDeg: 55,
  flipPeakRate: 5.0,
  doubleFlipDeg: 170,
  shoveMinDeg: 45,
  shovePeakRate: 4.0,
  shove360Deg: 120,
  popMinDeg: 20,
  popPeakRate: 3.0,
  impossibleMinDeg: 110,
  impossiblePeakRate: 6.0,
  impossibleDominance: 1.3,
  shakeSignChanges: 4,
  signChangeRate: 2.0,     // |rate| that counts for a sign reversal
  peakPassedRatio: 0.85,
  peakPassedMs: 60,
  refractoryMs: 250,
  rearmQuietMs: 80,
  landingQuietMs: 100,     // quiet after the wrist return = landed
  landingMaxMs: 700,       // max duration of the landing phase
  minConfidence: 0.5,
  freeFallAccel: 3.0,      // m/s²: |a| below = phone in free fall (released)
  freeFallMs: 60,
});

/** Scales angle thresholds: < 1 = easier, > 1 = stricter (DetectorConfig.withDifficulty). */
export function withDifficulty(cfg, scale = 1) {
  return {
    ...cfg,
    flipMinDeg: cfg.flipMinDeg * scale,
    shoveMinDeg: cfg.shoveMinDeg * scale,
    popMinDeg: cfg.popMinDeg * scale,
    impossibleMinDeg: cfg.impossibleMinDeg * scale,
    doubleFlipDeg: cfg.doubleFlipDeg * scale,
    shove360Deg: cfg.shove360Deg * scale,
  };
}

export const CALIBRATION_CONFIG = Object.freeze({
  durationMs: 1500,
  maxGyroStd: 0.08,
  maxAccelStd: 0.6,
  minRateHz: 40,
  gravityTol: 1.5,
  minSamples: 20,
});

export const G = 9.80665;

export const FILTER_CONFIG = Object.freeze({ kp: 1.0, gravityTolerance: 0.15 });

export const SCORE_CONFIG = Object.freeze({
  comboWindowMs: 2500,
  bailPenalty: 100,
  newTrickBonus: 50,
  maxComboMultiplier: 8,
  freshnessDecay: 0.75,
  freshnessMemory: 5,
  minFreshness: 0.25,
  perfectThreshold: 0.88,
  perfectBonus: 1.1,
});

export const ANIM_CONFIG = Object.freeze({
  airtimeMs: 700,
  hopHeight: 0.9,
  noseUpDeg: 14,
  maxTiltDeg: 35,
  tiltTauMs: 60,
  minSpinMs: 380,
});

export const QUALITY_LABELS = Object.freeze([
  { id: 'SLOPPY', es: 'Sucio', max: 0.4 },
  { id: 'CLEAN', es: 'Limpio', max: 0.7 },
  { id: 'SMOOTH', es: 'Fluido', max: 0.88 },
  { id: 'PERFECT', es: 'Perfecto', max: Infinity },
]);

export function qualityLabel(q) {
  for (const l of QUALITY_LABELS) if (q < l.max) return l;
  return QUALITY_LABELS[QUALITY_LABELS.length - 1];
}

/** Reject reasons: only LOW_CONFIDENCE and FREE_FALL are bails (penalised). */
export const REJECT_REASONS = Object.freeze({
  TOO_SHORT: { messageEs: 'Movimiento demasiado corto', isBail: false },
  TOO_LONG: { messageEs: 'Movimiento demasiado largo', isBail: false },
  SHAKE: { messageEs: 'Vibración / sacudida ignorada', isBail: false },
  WEAK: { messageEs: 'Giro insuficiente', isBail: false },
  LOW_CONFIDENCE: { messageEs: 'Truco no reconocido con seguridad', isBail: true },
  FREE_FALL: { messageEs: '¡No sueltes el móvil! Truco anulado', isBail: true },
});

export const isBailReason = (reason) => !!(REJECT_REASONS[reason] && REJECT_REASONS[reason].isBail);
