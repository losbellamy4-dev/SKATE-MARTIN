// App shell: persistence, settings, input source (sensors vs SIMULATION), shared 3D board view,
// hash router with screen lifecycle, render loop, toasts/modals and end-of-session bookkeeping.

import { Repository } from './data/repository.js';
import { SensorHub, currentScreenAngle, isTouchDevice } from './platform/sensors.js';
import { SimFeeder } from './platform/simfeeder.js';
import { Sfx } from './platform/audio.js';
import { Haptics, WakeLock } from './platform/device.js';
import { createBoardView } from './render/board3d.js';
import { resolveLoadout } from './engine/customization.js';
import { sessionXp, withSession, levelForXp } from './engine/progression.js';
import { newlyUnlocked, achievementById } from './engine/achievements.js';
import { h } from './ui/dom.js';

/** Inside an iframe (e.g. an embedded preview) the browser only delivers motion events if the parent allows it. */
function isEmbedded() {
  try { return window.self !== window.top; } catch (_) { return true; }
}
const EMBEDDED_REASON = 'Esta vista integrada no deja leer los sensores de movimiento. Abre la web directamente en el navegador del móvil (con HTTPS) para jugar con el móvil.';

export class InputManager {
  constructor(app) {
    this.app = app;
    this.sensors = new SensorHub();
    this.sim = new SimFeeder();
    this.mode = 'pending'; // pending | needs-permission | sensors | sim
    this.reason = '';
    this.consumers = new Set();
    this.sensors.subscribe((f) => { if (this.mode === 'sensors') this._dispatch(f, false); });
    this.sim.subscribe((f) => { if (this.mode === 'sim') this._dispatch(f, true); });
  }

  get simulated() { return this.mode === 'sim'; }
  get rateHz() { return this.mode === 'sim' ? this.sim.hz : this.sensors.rate.rateHz; }

  /** Decides the input source. On iOS the permission prompt needs `fromGesture`. */
  async detect(fromGesture = false) {
    const s = this.sensors;
    if (this.app.settings.forceSimulation) return this._setSim('Simulación activada en Ajustes.');
    if (!s.supported) return this._setSim(isEmbedded() ? EMBEDDED_REASON : 'Este navegador no ofrece sensores de movimiento.');
    if (!s.secure) return this._setSim('Los sensores del móvil solo funcionan con HTTPS (o localhost). Abre la app con https:// para jugar con el móvil.');
    if (s.needsPermission) {
      if (!fromGesture) { this.mode = 'needs-permission'; this.reason = 'Toca para permitir el acceso al movimiento.'; return this.mode; }
      const ok = await s.requestPermission();
      if (!ok) return this._setSim(isEmbedded() ? EMBEDDED_REASON : (isTouchDevice() ? 'Permiso de movimiento denegado. Actívalo en los ajustes del navegador para usar el móvil.' : 'No se detectan sensores de movimiento (¿estás en un ordenador?).'));
    }
    const ok = await s.probe(1600);
    if (ok) {
      this.mode = 'sensors';
      this.reason = '';
      this.sim.stop();
    } else {
      s.stop();
      this._setSim(isEmbedded() ? EMBEDDED_REASON : (isTouchDevice() ? 'No llegan datos del giroscopio de este dispositivo.' : 'No se detectan sensores de movimiento (¿estás en un ordenador?).'));
    }
    this._sync();
    return this.mode;
  }

  _setSim(reason) {
    this.mode = 'sim';
    this.reason = reason;
    this._sync();
    return this.mode;
  }

  /** Registers a frame consumer; the simulator only runs while someone listens. */
  acquire(fn) {
    this.consumers.add(fn);
    this._sync();
    return () => { this.consumers.delete(fn); this._sync(); };
  }

  _sync() {
    if (this.mode === 'sim' && this.consumers.size > 0) this.sim.start();
    else this.sim.stop();
  }

  _dispatch(frame, simulated) {
    for (const fn of [...this.consumers]) fn(frame, simulated);
  }
}

export class App {
  constructor(root) {
    this.root = root;
    this.screenRoot = root.querySelector('#screen-root');
    this.repo = new Repository();
    this.settings = this.repo.getSettings();
    this.stats = this.repo.getStats();
    this.loadout = this.repo.getLoadout();
    this.sfx = new Sfx();
    this.haptics = new Haptics();
    this.wakeLock = new WakeLock();
    this.input = new InputManager(this);
    this.calibration = null;
    this.lastReport = null;
    this.screens = new Map();
    this.current = null;
    this.started = false;
    this._board = null;
    this.rotateDismissed = false;
    this.applySettings();
    this.applyTheme();
    window.addEventListener('hashchange', () => this.route());
    window.addEventListener('keydown', (e) => { if (this.current && this.current.onKey) this.current.onKey(e); });
    const onRot = () => { this.updateRotateHint(); if (this.current && this.current.onRotation) this.current.onRotation(currentScreenAngle()); };
    window.addEventListener('orientationchange', onRot);
    window.addEventListener('resize', onRot);
    if (screen.orientation && screen.orientation.addEventListener) screen.orientation.addEventListener('change', onRot);
    root.querySelector('[data-action="dismiss-rotate"]').addEventListener('click', () => { this.rotateDismissed = true; this.updateRotateHint(); });
    document.addEventListener('visibilitychange', () => { if (document.hidden && this.current && this.current.onHidden) this.current.onHidden(); });
    this._loop = this._loop.bind(this);
    requestAnimationFrame(this._loop);
  }

  /** Lazily created shared board view (WebGL or 2D fallback). */
  get board() {
    if (!this._board) {
      this._board = createBoardView();
      this._board.setLoadout(this.loadout);
      this._board.setStance(this.settings.stance);
    }
    return this._board;
  }

  register(name, factory) { this.screens.set(name, factory); }

  go(hash) {
    if (location.hash === hash) this.route();
    else location.hash = hash;
  }

  parseHash() {
    const raw = (location.hash || '#/').slice(1);
    const [path, query = ''] = raw.split('?');
    const name = path.replace(/^\//, '') || 'inicio';
    return { name, params: Object.fromEntries(new URLSearchParams(query)) };
  }

  /** Where a screen's "Volver" goes: back to "Elige modo" if the screen was opened from it, else home. */
  backTarget() { return this.prevName === 'modos' ? '#/modos' : '#/inicio'; }

  route() {
    let { name, params } = this.parseHash();
    if (this.current && this.current.name !== name) this.prevName = this.current.name;
    if (!this.started && name !== 'splash') {
      this.pendingRoute = location.hash;
      name = 'splash';
      params = {};
    }
    const factory = this.screens.get(name) || this.screens.get('inicio');
    if (this.current) {
      try { if (this.current.dispose) this.current.dispose(); } catch (err) { console.warn(err); }
      const old = this.current.el;
      old.classList.add('leaving');
      setTimeout(() => old.remove(), 200);
    }
    if (this._board) this._board.detach();
    const scr = factory(this, params);
    scr.name = name;
    this.current = scr;
    this.screenRoot.appendChild(scr.el);
    if (scr.stage) {
      this.board.setPreset(scr.preset || 'showroom');
      this.board.attach(scr.stage);
    }
    if (scr.onShow) scr.onShow();
    this.updateRotateHint();
    const focusable = scr.el.querySelector('h1, [autofocus]');
    if (focusable) { focusable.setAttribute('tabindex', '-1'); focusable.focus({ preventScroll: true }); }
  }

  /** Splash finished (user gesture): unlock audio, detect sensors, continue to the wanted route. */
  async begin() {
    this.sfx.unlock();
    const mode = await this.input.detect(true);
    this.started = true;
    const target = this.pendingRoute && !this.pendingRoute.includes('splash') ? this.pendingRoute : null;
    if (mode === 'sim' && this.input.reason) this.toast(`Modo SIMULACIÓN: ${this.input.reason}`, 'info', 5200);
    if (target && target !== '#/' && target !== '#/inicio') this.go(target);
    else if (!this.settings.tutorialSeen) this.go('#/tutorial');
    else this.go('#/inicio');
  }

  _loop(now) {
    requestAnimationFrame(this._loop);
    const scr = this.current;
    if (!scr) return;
    try {
      if (scr.frame) scr.frame(now);
      if (scr.stage && this._board && this._board.container === scr.stage) this._board.render(now);
    } catch (err) {
      console.error(err);
    }
  }

  engineSettings() {
    const s = this.settings;
    return {
      stance: s.stance, screenRotation: currentScreenAngle(), invertFlip: !!s.invertFlip, invertShove: !!s.invertShove,
      sensitivity: s.sensitivity, difficulty: s.difficulty,
    };
  }

  saveSettings(patch) {
    const prevSim = this.settings.forceSimulation;
    this.repo.saveSettings(patch);
    this.settings = this.repo.getSettings();
    this.applySettings();
    if (this._board) this._board.setStance(this.settings.stance);
    if (prevSim !== this.settings.forceSimulation && this.started) this.input.detect(true).then(() => { if (this.current && this.current.onInputChanged) this.current.onInputChanged(); });
  }

  applySettings() {
    this.sfx.enabled = !!this.settings.sound;
    this.haptics.enabled = !!this.settings.haptics;
  }

  saveLoadout(patch) {
    this.repo.saveLoadout(patch);
    this.loadout = this.repo.getLoadout();
    this.applyTheme();
    if (this._board) this._board.setLoadout(this.loadout);
  }

  applyTheme() {
    const theme = resolveLoadout(this.loadout).theme;
    this.root.className = theme.id.replace('_', '-');
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', theme.colors[0]);
  }

  refreshStats() { this.stats = this.repo.getStats(); return this.stats; }

  updateRotateHint() {
    const el = this.root.querySelector('#rotate-hint');
    const wants = this.current && this.current.landscape;
    const portrait = window.innerHeight > window.innerWidth;
    el.hidden = !(wants && portrait && isTouchDevice() && !this.rotateDismissed);
  }

  toast(text, kind = '', ms = 2600) {
    const box = this.root.querySelector('#toasts');
    const t = h('div', { class: `toast ${kind}`, text });
    box.appendChild(t);
    while (box.children.length > 3) box.firstChild.remove();
    setTimeout(() => { t.classList.add('out'); setTimeout(() => t.remove(), 260); }, ms);
  }

  confirm(title, text, { ok = 'Aceptar', cancel = 'Cancelar', danger = false } = {}) {
    return new Promise((resolve) => {
      const root = this.root.querySelector('#modal-root');
      const close = (v) => { m.remove(); resolve(v); };
      const m = h('div', { class: 'modal', role: 'dialog', 'aria-modal': 'true' },
        h('div', { class: 'card' },
          h('h2', { text: title }),
          h('p', { class: 'dim', text }),
          h('div', { class: 'row end' },
            h('button', { class: 'btn btn-ghost btn-sm', text: cancel, onclick: () => close(false) }),
            h('button', { class: `btn btn-sm ${danger ? 'btn-alert' : ''}`, text: ok, onclick: () => close(true) }))));
      root.appendChild(m);
      m.querySelector('.btn:last-child').focus();
    });
  }

  markCalibrated(result) {
    this.calibration = result;
    const st = this.repo.getStats();
    this.repo.saveStats({ ...st, calibrations: (st.calibrations || 0) + 1 });
    this.refreshStats();
  }

  /**
   * End-of-session bookkeeping (stats, XP, challenges, achievements, history).
   * Simulated sessions only add session count, play time and 25 % XP (spec §9 / ProfileStats.withSession).
   */
  finishSession(summary, { mode, modeLabel, challenge = null, tracker = null, extraXp = 0 } = {}) {
    const before = this.repo.getStats();
    const sim = !!summary.simulated;
    const already = challenge ? (before.challengesCompleted || []).includes(challenge.id) : false;
    const challengeDone = !!(tracker && tracker.completed);
    const challengeCounts = challengeDone && !sim;
    const challengeXp = challengeCounts && !already ? challenge.rewardXp : 0;
    const xp = sessionXp(summary, challengeXp) + extraXp;
    let stats = withSession(before, summary, xp);
    if (challengeCounts && !already) stats = { ...stats, challengesCompleted: [...(stats.challengesCompleted || []), challenge.id] };
    let unlocked = [];
    if (!sim) {
      unlocked = newlyUnlocked(stats);
      if (unlocked.length) stats = { ...stats, achievements: [...(stats.achievements || []), ...unlocked] };
    }
    this.repo.saveStats(stats);
    if (unlocked.length) this.repo.markAchievements(unlocked);
    this.repo.addSession({
      at: Date.now(), mode, modeLabel, score: summary.score, tricksLanded: summary.tricksLanded, attempts: summary.attempts,
      bestComboTricks: summary.bestComboTricks, durationMs: summary.durationMs, simulated: sim, xp,
      challenge: challenge ? challenge.id : null, challengeDone,
    });
    this.refreshStats();
    const report = {
      summary, mode, modeLabel, xp, simulated: sim,
      levelBefore: levelForXp(before.xp || 0), levelAfter: levelForXp(stats.xp || 0), xpTotal: stats.xp,
      unlocked: unlocked.map((id) => achievementById(id)).filter(Boolean),
      challenge: challenge ? { def: challenge, completed: challengeDone, counted: challengeCounts, first: !already, xp: challengeXp, failed: tracker ? tracker.failed : false, progressText: tracker ? tracker.progressTextEs : '' } : null,
      newRecord: !sim && summary.score > (before.bestScore || 0) && summary.score > 0,
    };
    this.lastReport = report;
    return report;
  }

  /** Bookkeeping for modes without a ScoreEngine summary (training, S.K.A.T.E.). */
  recordPractice({ trainingAttempts = 0, trainingHits = 0, skateGame = false, simulated = false, durationMs = 0, xp = 0 }) {
    const before = this.repo.getStats();
    let stats = { ...before, xp: before.xp + xp, playTimeMs: before.playTimeMs + durationMs, sessions: before.sessions + 1 };
    if (simulated) stats.simulatedSessions = (before.simulatedSessions || 0) + 1;
    else {
      stats.trainingAttempts = (before.trainingAttempts || 0) + trainingAttempts;
      stats.trainingHits = (before.trainingHits || 0) + trainingHits;
      if (skateGame) stats.skateGames = (before.skateGames || 0) + 1;
    }
    let unlocked = [];
    if (!simulated) {
      unlocked = newlyUnlocked(stats);
      if (unlocked.length) stats.achievements = [...(stats.achievements || []), ...unlocked];
    }
    this.repo.saveStats(stats);
    if (unlocked.length) this.repo.markAchievements(unlocked);
    this.refreshStats();
    for (const id of unlocked) { const a = achievementById(id); if (a) this.toast(`Logro desbloqueado: ${a.titleEs}`, '', 4000); }
    return unlocked;
  }
}
