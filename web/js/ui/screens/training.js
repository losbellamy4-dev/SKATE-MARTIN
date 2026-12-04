// Entrenamiento: truco objetivo, telemetría por eje (en vivo y del último intento), contador de aciertos.

import { h, clear, topbar, fmtPct, difficultyPips } from '../dom.js';
import { GameSession } from '../../game/session.js';
import { TRICKS, TRICK_BY_ID, trickName } from '../../engine/tricks.js';
import { qualityLabel } from '../../engine/config.js';
import { axisBars, feedbackLayer, simPanel, simKeyToKind, triggerSim } from '../widgets.js';
import { recalibrateOverlay } from './play.js';
import { SAFETY_NOTE } from './calibration.js';

export function trainingScreen(app, params) {
  if (!app.input.simulated && app.input.mode === 'sensors' && !app.calibration) {
    return { el: h('section', { class: 'screen' }), onShow: () => setTimeout(() => app.go(`#/calibrar?next=${encodeURIComponent(location.hash)}`), 0) };
  }
  const backTo = app.backTarget();
  let target = TRICK_BY_ID[params.truco] ? params.truco : 'OLLIE';
  let attempts = 0;
  let hits = 0;
  let streak = 0;
  const startedAt = performance.now();
  const stage = h('div', { class: 'stage demo-stage', 'data-testid': 'train-stage' });
  const fb = feedbackLayer();
  const live = axisBars({ max: 10 });
  const counter = h('div', { class: 'big-score', 'data-testid': 'train-counter', text: '0 / 0' });
  const rate = h('div', { class: 'dim', text: 'Precisión —' });
  const lastBox = h('div', { class: 'stack', 'data-testid': 'train-last' }, h('p', { class: 'dim', text: 'Aún no hay intentos. Haz el gesto del truco objetivo.' }));
  const targetBox = h('div', { class: 'stack' });
  const picker = h('div', { class: 'row' });
  let excBars = null;

  const session = new GameSession(app, { mode: 'training', onEvent: (e) => onEvent(e) });

  const thresholds = () => {
    const c = session.engine.detector.config;
    return { flip: c.flipMinDeg, shove: c.shoveMinDeg, pitch: c.popMinDeg };
  };

  const renderTarget = () => {
    const t = TRICK_BY_ID[target];
    clear(targetBox).append(
      h('div', { class: 'row between' }, h('h2', { text: t.name }), difficultyPips(t.difficulty)),
      h('p', { text: t.gestureEs }),
      h('p', { class: 'dim small', text: `${t.descriptionEs} · ${t.base} pts base${app.input.simulated ? ` · tecla ${t.key}` : ''}` }));
    [...picker.children].forEach((b) => b.classList.toggle('on', b.dataset.trick === target));
  };

  const updateCounter = () => {
    counter.textContent = `${hits} / ${attempts}`;
    rate.textContent = attempts ? `Precisión ${fmtPct(hits / attempts)} · racha ${streak}` : 'Precisión —';
  };

  const showAttempt = (ok, title, detail, features) => {
    const t = thresholds();
    excBars = axisBars({ max: 220, unit: '°', thresholds: t });
    if (features) excBars.update({ flip: features.flip.excursionDeg, shove: features.shove.excursionDeg, pitch: features.pitch.excursionDeg });
    clear(lastBox).append(
      h('div', { class: `card ${ok ? 'accent-edge' : 'alert-edge'}` }, h('h3', { text: title }), h('p', { class: 'small', text: detail })),
      features ? h('div', null, h('div', { class: 'small dim', text: `Giro máximo por eje en el intento (marcas = umbral mínimo) · ${Math.round(features.durationMs)} ms` }), excBars.el) : null);
  };

  const onEvent = (e) => {
    if (e.type === 'recognized') fb.showTrick(e.result.trick, { simulated: e.result.simulated });
    if (e.type === 'landed') {
      const r = e.result;
      attempts++;
      const ok = r.landed && r.trick === target;
      if (ok) { hits++; streak++; app.sfx.success(); } else streak = 0;
      fb.showTrick(r.trick, { quality: r.quality, simulated: r.simulated, failed: !r.landed });
      const ql = qualityLabel(r.quality).es;
      const detail = ok
        ? `¡Acierto! Calidad ${ql} (${Math.round(r.quality * 100)} %) · aterrizaje ${Math.round(r.landing * 100)} %${r.simulated ? ' · SIMULADO' : ''}`
        : (r.trick !== target
          ? `Has hecho ${trickName(r.trick)} en vez de ${trickName(target)}. ${TRICK_BY_ID[target].gestureEs}`
          : `Aterrizaje fallido (${Math.round(r.landing * 100)} %): vuelve a la posición neutra y quédate quieto un instante.`);
      showAttempt(ok, ok ? `${trickName(r.trick)} ✓` : (r.trick === target ? 'Caída' : `${trickName(r.trick)} ✗`), detail, r.features);
      updateCounter();
    }
    if (e.type === 'rejected') {
      if (e.bail) { attempts++; streak = 0; updateCounter(); }
      const title = e.reason === 'FREE_FALL' ? '¡No sueltes el móvil! Truco anulado' : (e.bail ? e.messageEs : `Ignorado: ${e.messageEs}`);
      showAttempt(false, title, e.reason === 'FREE_FALL' ? SAFETY_NOTE : (e.bail ? 'Cuenta como intento fallido.' : 'No cuenta como intento.'), e.features);
      if (e.reason === 'FREE_FALL') fb.banner(el, '¡No sueltes el móvil! Truco anulado', SAFETY_NOTE, 2600);
    }
  };

  for (const t of TRICKS) {
    picker.appendChild(h('button', { class: 'chip', 'data-trick': t.id, style: { cursor: 'pointer', border: 0 }, text: t.name, onclick: () => { target = t.id; attempts = 0; hits = 0; streak = 0; updateCounter(); renderTarget(); app.sfx.click(); } }));
  }

  const finish = () => {
    const sim = app.input.simulated || session.anySimulated;
    const durationMs = performance.now() - startedAt;
    session.dispose();
    if (attempts > 0) {
      const xp = sim ? Math.trunc((hits * 4) / 4) : hits * 4;
      app.recordPractice({ trainingAttempts: attempts, trainingHits: hits, simulated: sim, durationMs, xp });
      app.toast(`Entrenamiento guardado: ${hits}/${attempts} aciertos · +${xp} XP${sim ? ' (simulado)' : ''}`);
    }
  };

  const el = h('section', { class: 'screen' }, h('div', { class: 'content' },
    topbar(app, 'Entrenamiento', { onBack: () => { finish(); app.go(backTo); } }),
    h('div', { class: 'split' },
      h('div', { class: 'stack sticky' },
        h('div', { style: { position: 'relative' } }, stage, fb.flashEl, h('div', { style: { position: 'absolute', left: 0, right: 0, top: '8px', display: 'flex', justifyContent: 'center', pointerEvents: 'none' } }, fb.pop)),
        h('div', { class: 'card' }, h('h3', { text: 'Velocidad en vivo por eje' }), live.el),
        app.input.simulated ? simPanel(app, { title: 'SIMULADO' }) : h('p', { class: 'small dim', text: SAFETY_NOTE })),
      h('div', { class: 'stack' },
        h('div', { class: 'card accent-edge' }, h('div', { class: 'small dim', text: 'Truco objetivo' }), targetBox),
        h('div', { class: 'card' }, h('div', { class: 'small dim', text: 'Aciertos / intentos' }), counter, rate),
        h('div', { class: 'card' }, h('h3', { text: 'Último intento' }), lastBox),
        h('div', { class: 'card' }, h('h3', { text: 'Cambiar objetivo' }), picker),
        h('div', { class: 'row' },
          h('button', { class: 'btn btn-dark', text: 'Reiniciar contador', onclick: () => { attempts = 0; hits = 0; streak = 0; updateCounter(); } }),
          h('button', { class: 'btn btn-info', text: 'Recalibrar', onclick: () => { session.pause(); recalibrateOverlay(app, session.engine, el, (r) => { if (r.ok) session.recalibrate(r); session.resume(); }); } }),
          h('button', { class: 'btn', 'data-testid': 'train-finish', text: 'Terminar', onclick: () => { finish(); app.go('#/inicio'); } }))))));
  renderTarget();
  updateCounter();
  let finished = false;
  return {
    el, stage, preset: 'demo', landscape: true,
    onShow() { session.start(performance.now()); },
    frame(now) {
      const pose = session.tick(now);
      if (pose) app.board.setPose(pose);
      live.update(session.engine.lastRates);
    },
    onKey(e) { const k = simKeyToKind(e); if (k) { e.preventDefault(); triggerSim(app, k); } },
    onRotation() { session.applySettings(); },
    onHidden() { /* keep counting; frames stop while hidden */ },
    dispose() { if (!finished) { finished = true; if (session.running) finish(); } },
  };
}
