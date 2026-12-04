// Original scoring system — faithful port of engine/.../scoring/ScoreEngine.kt (docs/ENGINE_SPEC.md §6).
// Per-trick points = difficulty × execution quality × freshness, combos with a multiplier,
// bail penalties (only LOW_CONFIDENCE, FREE_FALL, failed landing), new-trick bonus, records.

import { SCORE_CONFIG, REJECT_REASONS, isBailReason } from './config.js';
import { TRICK_BY_ID } from './tricks.js';

export function comboMultiplier(n, unique, cap = SCORE_CONFIG.maxComboMultiplier) {
  return n <= 0 ? 1 : Math.min(cap, 1 + 0.5 * (n - 1) + 0.25 * (Math.max(unique, 1) - 1));
}
export const qualityMultiplier = (q) => 0.5 + Math.min(Math.max(q, 0), 1);
export function freshness(repeatsInMemory, decay = SCORE_CONFIG.freshnessDecay, floor = SCORE_CONFIG.minFreshness) {
  return Math.max(floor, Math.pow(decay, repeatsInMemory));
}

function makeCombo(tricks, lastLandMs) {
  const points = tricks.reduce((s, t) => s + t.points, 0);
  const unique = new Set(tricks.map((t) => t.trick)).size;
  const multiplier = comboMultiplier(tricks.length, unique);
  return Object.freeze({ tricks, lastLandMs, size: tricks.length, points, unique, multiplier, total: Math.round(points * multiplier) });
}

export class ScoreEngine {
  constructor(config = {}, startMs = 0) {
    this.config = { ...SCORE_CONFIG, ...config };
    this.startMs = startMs;
    this.total = 0;
    this.combo = null;
    this.attempts = 0;
    this.bails = 0;
    this.bestComboPoints = 0;
    this.bestComboTricks = 0;
    this.bestTrick = null;
    this.landed = [];
    this.recent = [];
    this.seenThisSession = new Set();
    this.anySimulated = false;
    this.lastMs = startMs;
  }

  /** Score shown in the HUD: banked total + current combo potential. */
  get displayScore() { return this.total + (this.combo ? this.combo.total : 0); }

  onLanded(result, nowMs) {
    this.lastMs = nowMs;
    if (result.simulated) this.anySimulated = true;
    if (!result.landed) return this._bail(nowMs, 'Aterrizaje fallido');
    const out = [];
    const c0 = this.combo;
    if (c0 && nowMs - c0.lastLandMs > this.config.comboWindowMs) out.push(this._bank());
    this.attempts++;
    const repeats = this.recent.filter((id) => id === result.trick).length;
    const fresh = freshness(repeats, this.config.freshnessDecay, this.config.minFreshness);
    const qm = qualityMultiplier(result.quality);
    const perfect = result.quality >= this.config.perfectThreshold;
    let bonus = 0;
    if (!this.seenThisSession.has(result.trick)) { this.seenThisSession.add(result.trick); bonus = this.config.newTrickBonus; }
    const base = TRICK_BY_ID[result.trick] ? TRICK_BY_ID[result.trick].base : 0;
    const pts = Math.round(base * qm * fresh * (perfect ? this.config.perfectBonus : 1)) + bonus;
    const prev = this.combo ? this.combo.tricks : [];
    const scored = Object.freeze({
      result, trick: result.trick, points: pts, qualityMultiplier: qm, freshness: fresh, perfect,
      newTrickBonus: bonus, comboIndex: prev.length + 1, t: nowMs,
    });
    const newCombo = makeCombo([...prev, scored], nowMs);
    this.combo = newCombo;
    this.landed.push(scored);
    this.recent.push(result.trick);
    while (this.recent.length > this.config.freshnessMemory) this.recent.shift();
    if (!this.bestTrick || pts > this.bestTrick.points) this.bestTrick = scored;
    out.push({ type: 'trickScored', scored, combo: newCombo });
    return out;
  }

  /** Detector rejections: only "bail" reasons are penalised; small/accidental motions are ignored. */
  onRejected(reason, nowMs, simulated = false) {
    this.lastMs = nowMs;
    if (simulated) this.anySimulated = true;
    return isBailReason(reason) ? this._bail(nowMs, REJECT_REASONS[reason].messageEs) : [];
  }

  /** Call regularly (e.g. every frame) to bank combos whose window expired. */
  tick(nowMs) {
    this.lastMs = nowMs;
    const c = this.combo;
    if (!c) return [];
    return nowMs - c.lastLandMs > this.config.comboWindowMs ? [this._bank()] : [];
  }

  /** Remaining fraction of the combo window (1 → just landed, 0 → about to bank). */
  comboTimeLeft(nowMs) {
    const c = this.combo;
    if (!c) return 0;
    return Math.min(Math.max(1 - (nowMs - c.lastLandMs) / this.config.comboWindowMs, 0), 1);
  }

  finish(nowMs) {
    if (this.combo) this._bank();
    const counts = {};
    for (const s of this.landed) counts[s.trick] = (counts[s.trick] || 0) + 1;
    const tricksLanded = this.landed.length;
    return Object.freeze({
      score: this.total,
      tricksLanded,
      attempts: this.attempts,
      bails: this.bails,
      bestComboPoints: this.bestComboPoints,
      bestComboTricks: this.bestComboTricks,
      bestTrick: this.bestTrick,
      trickCounts: counts,
      distinctTricks: Object.keys(counts).length,
      perfectCount: this.landed.filter((s) => s.perfect).length,
      averageQuality: tricksLanded ? this.landed.reduce((s, x) => s + x.result.quality, 0) / tricksLanded : 0,
      durationMs: Math.max(0, nowMs - this.startMs),
      landed: [...this.landed],
      simulated: this.anySimulated,
      accuracy: this.attempts === 0 ? 0 : tricksLanded / this.attempts,
    });
  }

  _bank() {
    const c = this.combo;
    const banked = c.total;
    this.total += banked;
    if (banked > this.bestComboPoints) this.bestComboPoints = banked;
    if (c.size > this.bestComboTricks) this.bestComboTricks = c.size;
    this.combo = null;
    return { type: 'comboBanked', combo: c, banked };
  }

  _bail(nowMs, reasonEs) {
    this.attempts++;
    this.bails++;
    const c = this.combo;
    const banked = c ? c.points : 0;
    this.total += banked;
    if (c && c.size > this.bestComboTricks) this.bestComboTricks = c.size;
    const penalty = Math.min(this.config.bailPenalty, this.total);
    this.total -= penalty;
    this.combo = null;
    return [{ type: 'bailed', lostCombo: c, banked, penalty, reasonEs }];
  }
}
