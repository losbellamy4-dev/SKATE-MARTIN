// Reusable UI pieces: SIMULATION panel (+ keyboard shortcuts), axis telemetry bars, motion
// primitive chips and HUD feedback (trick popup, points, flashes, banners).

import { h, clear, fmtInt } from './dom.js';
import { TRICKS, TRICK_BY_ID, trickName } from '../engine/tricks.js';
import { MOTION_PRIMITIVES } from '../engine/interpreter.js';
import { qualityLabel } from '../engine/config.js';

export const SIM_SPECIAL = Object.freeze({
  SHAKE: { key: 'X', label: 'Sacudir', title: 'Simula una sacudida (debe ignorarse)' },
  FREE_FALL: { key: 'Z', label: 'Prueba anti-caída', title: 'Simula la lectura de un móvil suelto (el truco se anula por seguridad)' },
});

/** Sends a simulated gesture through the SAME pipeline. Returns false if nothing was queued. */
export function triggerSim(app, kind) {
  if (!app.input.simulated) return false;
  if (kind === 'FREE_FALL') return app.input.sim.trigger('KICKFLIP', { freeFallAtMs: 40 });
  return app.input.sim.trigger(kind);
}

/** Maps a keyboard event to a simulated gesture id (or null). */
export function simKeyToKind(e) {
  if (e.ctrlKey || e.metaKey || e.altKey || e.repeat) return null;
  const k = (e.key || '').toUpperCase();
  const t = TRICKS.find((x) => x.key === k);
  if (t) return t.id;
  if (k === SIM_SPECIAL.SHAKE.key) return 'SHAKE';
  if (k === SIM_SPECIAL.FREE_FALL.key) return 'FREE_FALL';
  return null;
}

export function simPanel(app, { tricks = TRICKS.map((t) => t.id), specials = true, title = 'SIMULACIÓN', onTrigger = null } = {}) {
  const fire = (id) => { app.sfx.click(); if (triggerSim(app, id) && onTrigger) onTrigger(id); };
  const btn = (id, label, key, cls = '', titleText = '') => h('button', { class: `sim-btn ${cls}`, title: titleText || `${label} (tecla ${key})`, onclick: () => fire(id), 'data-sim': id }, label, h('kbd', { text: key }));
  return h('div', { class: 'sim-panel', 'data-testid': 'sim-panel' },
    h('div', { class: 'sim-head' },
      h('span', { class: 'tag-sim', text: title }),
      h('span', { class: 'dim', text: 'Sin sensores: los botones (o el teclado) generan el movimiento de muñeca simulado que pasa por el mismo motor.' })),
    h('div', { class: 'sim-buttons' },
      tricks.map((id) => { const t = TRICK_BY_ID[id]; return btn(id, t.name, t.key, t.required ? 'req' : ''); }),
      specials ? [
        btn('SHAKE', SIM_SPECIAL.SHAKE.label, SIM_SPECIAL.SHAKE.key, 'special', SIM_SPECIAL.SHAKE.title),
        btn('FREE_FALL', SIM_SPECIAL.FREE_FALL.label, SIM_SPECIAL.FREE_FALL.key, 'special', SIM_SPECIAL.FREE_FALL.title),
      ] : null));
}

/** Three horizontal bars centred at zero (rider axes). */
export function axisBars({ max = 12, unit = 'rad/s', labels = { flip: 'Flip', shove: 'Shove', pitch: 'Pitch' }, thresholds = null } = {}) {
  const rows = {};
  const colors = { flip: '', shove: 'cyan', pitch: 'coral' };
  const el = h('div', { class: 'axes' }, Object.keys(labels).map((k) => {
    const fill = h('i');
    const val = h('span', { class: 'val', text: '0' });
    const bar = h('div', { class: `axis-bar ${colors[k]}` }, fill);
    if (thresholds && thresholds[k]) {
      for (const sgn of [-1, 1]) bar.appendChild(h('span', { class: 'th', style: { left: `${50 + (sgn * 50 * Math.min(thresholds[k], max)) / max}%` } }));
    }
    rows[k] = { fill, val };
    return h('div', { class: 'axis' }, h('span', { class: 'lbl', text: labels[k] }), bar, val);
  }));
  return {
    el,
    update(values) {
      for (const k of Object.keys(rows)) {
        const v = values[k] || 0;
        const f = Math.max(-1, Math.min(1, v / max));
        const r = rows[k];
        r.fill.style.left = f >= 0 ? '50%' : `${50 + f * 50}%`;
        r.fill.style.width = `${Math.abs(f) * 50}%`;
        r.val.textContent = `${v >= 0 ? '+' : ''}${v.toFixed(unit === '°' ? 0 : 1)}${unit === '°' ? '°' : ''}`;
      }
    },
  };
}

export function primitiveChips(ids = Object.keys(MOTION_PRIMITIVES)) {
  const chips = {};
  const el = h('div', { class: 'prims' }, ids.map((id) => (chips[id] = h('span', { class: 'chip', 'data-prim': id, text: MOTION_PRIMITIVES[id] }))));
  return {
    el,
    update(active) {
      const set = new Set(active || []);
      for (const [id, c] of Object.entries(chips)) {
        const on = set.has(id);
        c.classList.toggle('on', on && id !== 'SHAKE' && id !== 'TREMOR');
        c.classList.toggle('warn', on && (id === 'SHAKE' || id === 'TREMOR'));
      }
    },
  };
}

/** HUD feedback layer (popups, flashes, banners). */
export function feedbackLayer() {
  const name = h('div', { class: 'trick-name' });
  const meta = h('div', { class: 'trick-meta' });
  const pop = h('div', { class: 'trick-pop', 'data-testid': 'trick-pop' }, name, meta);
  const pointsLayer = h('div', { class: 'points-layer' });
  const flashEl = h('div', { class: 'flash' });
  let hideT = null;
  let bannerEl = null;
  let bannerT = null;
  let popRow = 0;
  let lastPopAt = -1e9;
  const api = {
    pop, pointsLayer, flashEl,
    showTrick(trickId, { quality = null, simulated = false, sub = null, failed = false } = {}) {
      name.textContent = trickName(trickId);
      clear(meta);
      if (quality !== null) {
        const ql = qualityLabel(quality);
        meta.appendChild(h('span', { class: `quality q-${ql.id}`, text: failed ? 'Caída' : ql.es }));
      }
      if (sub) meta.appendChild(h('span', { class: 'combo-sub', text: sub }));
      if (simulated) meta.appendChild(h('span', { class: 'tag-sim', text: 'SIMULADO' }));
      pop.classList.add('show');
      clearTimeout(hideT);
      hideT = setTimeout(() => pop.classList.remove('show'), 1700);
    },
    points(text, bad = false) {
      // Pops spawned close together (points + "¡Nuevo!" bonus, combo bank) stack in rows instead of overlapping.
      const now = performance.now();
      popRow = now - lastPopAt < 700 ? (popRow + 1) % 3 : 0;
      lastPopAt = now;
      const p = h('div', { class: `points-pop ${bad ? 'bad' : ''}`, text });
      p.style.left = `${44 + Math.random() * 12}%`;
      p.style.top = `calc(46% + ${popRow * 2.7}rem)`;
      pointsLayer.appendChild(p);
      setTimeout(() => p.remove(), 1200);
    },
    flash(kind) {
      flashEl.className = 'flash';
      void flashEl.offsetWidth; // restart animation
      flashEl.className = `flash ${kind}`;
    },
    banner(container, text, sub = '', ms = 2200, color = null) {
      if (bannerEl) bannerEl.remove();
      clearTimeout(bannerT);
      bannerEl = h('div', { class: 'banner', role: 'alert', 'data-testid': 'banner', style: color ? { background: color, color: '#0E0F12' } : null }, text, sub ? h('small', { text: sub }) : null);
      container.appendChild(bannerEl);
      bannerT = setTimeout(() => { if (bannerEl) { bannerEl.remove(); bannerEl = null; } }, ms);
    },
  };
  return api;
}

export const pointsText = (n) => `+${fmtInt(n)}`;
