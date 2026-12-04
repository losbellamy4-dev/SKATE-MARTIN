// Pure, stateless classifier: features -> trick id (+ confidence & provisional quality).
// Faithful port of engine/.../detection/TrickClassifier.kt (docs/ENGINE_SPEC.md §5).
// Never invents a trick: if no axis clearly exceeds its threshold the window is rejected.

import { clamp } from './math.js';

const clamp01 = (v) => clamp(v, 0, 1);

/**
 * @param {object} f features: {flip,shove,pitch:{excursionDeg,peakRate,signChanges}, durationMs, minAccelNorm}
 * @param {object} c detector config
 * @returns {{ok:true,id:string,confidence:number,q0:number,details:object}|{ok:false,reason:string}}
 */
export function classify(f, c) {
  if (f.minAccelNorm < c.freeFallAccel && f.minAccelNorm >= 0) return { ok: false, reason: 'FREE_FALL' };
  if (f.durationMs < c.minDurationMs) return { ok: false, reason: 'TOO_SHORT' };
  if (f.durationMs > c.maxDurationMs) return { ok: false, reason: 'TOO_LONG' };
  for (const ax of ['flip', 'shove', 'pitch']) {
    if (f[ax].signChanges >= c.shakeSignChanges) return { ok: false, reason: 'SHAKE' };
  }

  const exF = f.flip.excursionDeg;
  const exS = f.shove.excursionDeg;
  const exP = f.pitch.excursionDeg;
  const rF = Math.abs(exF) / c.flipMinDeg;
  const rS = Math.abs(exS) / c.shoveMinDeg;
  const rP = Math.abs(exP) / c.impossibleMinDeg;
  const rPop = Math.abs(exP) / c.popMinDeg;

  const flipOn = Math.abs(exF) >= c.flipMinDeg && f.flip.peakRate >= c.flipPeakRate;
  const shoveOn = Math.abs(exS) >= c.shoveMinDeg && f.shove.peakRate >= c.shovePeakRate;
  const impOn = Math.abs(exP) >= c.impossibleMinDeg && f.pitch.peakRate >= c.impossiblePeakRate &&
    rP >= c.impossibleDominance * Math.max(rF, rS);
  const popOn = Math.abs(exP) >= c.popMinDeg && f.pitch.peakRate >= c.popPeakRate;
  const is360 = Math.abs(exS) >= c.shove360Deg;

  let id;
  if (impOn) {
    id = 'IMPOSSIBLE';
  } else if (flipOn && shoveOn) {
    const kick = exF > 0;
    const bs = exS > 0;
    if (kick && bs) id = is360 ? 'TRE_FLIP' : 'VARIAL_KICKFLIP';
    else if (kick && !bs) id = 'HARDFLIP';
    else if (!kick && !bs) id = is360 ? 'LASER_FLIP' : 'VARIAL_HEELFLIP';
    else id = 'INWARD_HEELFLIP';
  } else if (flipOn) {
    const dbl = Math.abs(exF) >= c.doubleFlipDeg;
    id = exF > 0 ? (dbl ? 'DOUBLE_KICKFLIP' : 'KICKFLIP') : (dbl ? 'DOUBLE_HEELFLIP' : 'HEELFLIP');
  } else if (shoveOn) {
    id = exS > 0 ? (is360 ? 'SHUVIT_360' : 'SHUVIT') : (is360 ? 'FS_SHUVIT_360' : 'FS_SHUVIT');
  } else if (popOn) {
    id = exP > 0 ? 'OLLIE' : 'NOLLIE';
  } else {
    return { ok: false, reason: 'WEAK' };
  }

  // ---- confidence: distance of every axis to its decision boundary ----
  const margins = [];
  const activeRatios = [];
  const inactiveRatios = [];
  let mainPeak = 0;
  let mainMinPeak = 1;
  let mainRatio = -1;
  const active = (ratio, peak, minPeak) => {
    margins.push(ratio - 1); activeRatios.push(ratio);
    if (ratio > mainRatio) { mainRatio = ratio; mainPeak = peak; mainMinPeak = minPeak; }
  };
  const inactive = (ratio, weight = 1) => {
    margins.push(1 - ratio); inactiveRatios.push(ratio * weight);
  };
  if (id === 'IMPOSSIBLE') {
    active(rP, f.pitch.peakRate, c.impossiblePeakRate);
    margins.push(rP / (c.impossibleDominance * Math.max(Math.max(rF, rS), 1e-3)) - 1);
    inactiveRatios.push(rF); inactiveRatios.push(rS);
  } else if (id === 'OLLIE' || id === 'NOLLIE') {
    active(rPop, f.pitch.peakRate, c.popPeakRate);
    inactive(rF); inactive(rS); inactive(rP, 0.5);
  } else {
    if (flipOn) active(rF, f.flip.peakRate, c.flipPeakRate); else inactive(rF);
    if (shoveOn) active(rS, f.shove.peakRate, c.shovePeakRate); else inactive(rS);
    inactive(rP, 0.5);
  }
  const minMargin = margins.length ? Math.min(...margins) : 0;
  let confidence = 0.5 + 0.5 * clamp01(minMargin / 0.5);
  const activeSignChanges = (id === 'IMPOSSIBLE' || id === 'OLLIE' || id === 'NOLLIE')
    ? f.pitch.signChanges
    : Math.max(flipOn ? f.flip.signChanges : 0, shoveOn ? f.shove.signChanges : 0);
  if (activeSignChanges >= 2) confidence *= 0.8;
  if (confidence < c.minConfidence) return { ok: false, reason: 'LOW_CONFIDENCE', id, confidence };

  // ---- provisional execution quality ----
  const sum = (a) => a.reduce((s, x) => s + x, 0);
  const sumActive = Math.max(sum(activeRatios), 1e-3);
  const clarity = 1 - clamp01(sum(inactiveRatios) / sumActive);
  const meanActive = activeRatios.length ? sum(activeRatios) / activeRatios.length : 0;
  const commitment = clamp01(0.4 + 0.6 * (Math.min(meanActive, 3) - 1));
  const snap = clamp01(mainPeak / (2 * mainMinPeak));
  const q0 = clamp01(0.35 * clarity + 0.35 * commitment + 0.30 * snap);
  return {
    ok: true, id, confidence, q0,
    details: { clarity, commitment, snap, rF, rS, rP, rPop, flipOn, shoveOn, popOn, impOn, is360 },
  };
}
