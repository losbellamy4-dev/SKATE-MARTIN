// Original sound effects synthesized with WebAudio (no samples, no external files).

export class Sfx {
  constructor() {
    this.ctx = null;
    this.enabled = true;
    this.master = null;
    this.rollGain = null;
    this.rollSrc = null;
  }

  /** Call from a user gesture (browser autoplay policies). */
  unlock() {
    if (this.ctx) { if (this.ctx.state === 'suspended') this.ctx.resume(); return; }
    const AC = typeof window !== 'undefined' && (window.AudioContext || window.webkitAudioContext);
    if (!AC) return;
    try {
      this.ctx = new AC();
      this.master = this.ctx.createGain();
      this.master.gain.value = 0.7;
      const comp = this.ctx.createDynamicsCompressor();
      this.master.connect(comp);
      comp.connect(this.ctx.destination);
      this._noise = this._makeNoise();
    } catch (_) { this.ctx = null; }
  }

  _ok() { return this.enabled && this.ctx && this.ctx.state !== 'closed'; }

  _makeNoise() {
    const len = this.ctx.sampleRate;
    const buf = this.ctx.createBuffer(1, len, this.ctx.sampleRate);
    const d = buf.getChannelData(0);
    let s = 12345;
    for (let i = 0; i < len; i++) { s = (s * 16807) % 2147483647; d[i] = (s / 2147483647) * 2 - 1; }
    return buf;
  }

  _env(node, t, a, peak, d, end = 0.0001) {
    node.gain.setValueAtTime(0.0001, t);
    node.gain.exponentialRampToValueAtTime(peak, t + a);
    node.gain.exponentialRampToValueAtTime(end, t + a + d);
  }

  _tone(type, f0, f1, dur, vol = 0.3, when = 0) {
    if (!this._ok()) return;
    const t = this.ctx.currentTime + when;
    const o = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    o.type = type;
    o.frequency.setValueAtTime(f0, t);
    if (f1 !== f0) o.frequency.exponentialRampToValueAtTime(Math.max(f1, 1), t + dur);
    this._env(g, t, 0.005, vol, dur);
    o.connect(g); g.connect(this.master);
    o.start(t); o.stop(t + dur + 0.05);
  }

  _burst(freq, q, dur, vol = 0.4, when = 0, type = 'bandpass') {
    if (!this._ok()) return;
    const t = this.ctx.currentTime + when;
    const src = this.ctx.createBufferSource();
    src.buffer = this._noise;
    const f = this.ctx.createBiquadFilter();
    f.type = type; f.frequency.value = freq; f.Q.value = q;
    const g = this.ctx.createGain();
    this._env(g, t, 0.003, vol, dur);
    src.connect(f); f.connect(g); g.connect(this.master);
    src.start(t, Math.random() * 0.5); src.stop(t + dur + 0.05);
  }

  click() { this._tone('square', 1800, 1200, 0.03, 0.08); }
  pop() { this._burst(2400, 1.2, 0.05, 0.5); this._tone('sine', 180, 60, 0.12, 0.6); }
  land(quality = 0.6) {
    this._tone('sine', 120, 45, 0.18, 0.7);
    this._burst(900, 0.8, 0.09, 0.45);
    if (quality >= 0.88) { this._tone('triangle', 880, 880, 0.12, 0.18, 0.05); this._tone('triangle', 1320, 1320, 0.16, 0.16, 0.12); }
  }
  trick() { this._tone('triangle', 520, 1040, 0.14, 0.22); }
  combo(level = 1) {
    const base = 440 * Math.pow(2, Math.min(level, 8) / 12);
    [0, 4, 7].forEach((st, i) => this._tone('square', base * Math.pow(2, st / 12), base * Math.pow(2, st / 12), 0.07, 0.07, i * 0.05));
  }
  bail() { this._burst(400, 0.6, 0.35, 0.5, 0, 'lowpass'); this._tone('sawtooth', 220, 70, 0.35, 0.18); }
  alert() { [0, 0.16, 0.32].forEach((w) => this._tone('square', 980, 980, 0.1, 0.2, w)); }
  letter() { this._tone('sawtooth', 160, 120, 0.3, 0.25); this._burst(300, 0.7, 0.2, 0.3); }
  success() { [0, 4, 7, 12].forEach((st, i) => this._tone('triangle', 523 * Math.pow(2, st / 12), 523 * Math.pow(2, st / 12), 0.18, 0.2, i * 0.08)); }
  tick() { this._tone('sine', 1000, 1000, 0.05, 0.12); }

  /** Continuous rolling noise (wheels on concrete) — speed 0..8. */
  roll(on, speed = 2.5) {
    if (!this._ok()) return;
    if (on && !this.rollSrc) {
      const src = this.ctx.createBufferSource();
      src.buffer = this._noise; src.loop = true;
      const f = this.ctx.createBiquadFilter(); f.type = 'lowpass'; f.frequency.value = 500;
      const g = this.ctx.createGain(); g.gain.value = 0.0001;
      src.connect(f); f.connect(g); g.connect(this.master);
      src.start();
      this.rollSrc = src; this.rollGain = g; this.rollFilter = f;
    }
    if (this.rollGain) {
      const target = on ? Math.min(0.05 + speed * 0.012, 0.14) : 0.0001;
      this.rollGain.gain.setTargetAtTime(target, this.ctx.currentTime, 0.15);
      if (this.rollFilter) this.rollFilter.frequency.setTargetAtTime(300 + speed * 80, this.ctx.currentTime, 0.2);
    }
    if (!on && this.rollSrc) {
      const src = this.rollSrc;
      this.rollSrc = null;
      setTimeout(() => { try { src.stop(); } catch (_) { /* already stopped */ } }, 600);
    }
  }
}
