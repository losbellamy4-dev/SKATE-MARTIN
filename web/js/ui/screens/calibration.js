// Calibración: 1) postura cómoda + aviso de seguridad, 2) captura de referencia (1,5 s quieto),
// 3) pantalla de prueba: la tabla imita el móvil, barras por eje y primitivas detectadas.

import { h, clear, topbar, fmtInt } from '../dom.js';
import { SkateEngine } from '../../engine/pipeline.js';
import { BoardAnimator } from '../../engine/animator.js';
import { trickName } from '../../engine/tricks.js';
import { captureCalibration } from '../../game/session.js';
import { CALIBRATION_ISSUES } from '../../engine/calibration.js';

const issueText = (id) => (CALIBRATION_ISSUES[id] ? CALIBRATION_ISSUES[id].messageEs : String(id));
import { axisBars, primitiveChips, simPanel, simKeyToKind, triggerSim } from '../widgets.js';

export const SAFETY_NOTE = 'Sujeta siempre el móvil; giros cortos de muñeca. Nunca lo lances ni lo sueltes.';

export function calibrationScreen(app, params) {
  const next = params.next ? decodeURIComponent(params.next) : null;
  const stage = h('div', { class: 'stage', 'data-testid': 'calib-stage' });
  const stepsBar = h('div', { class: 'steps' }, h('i'), h('i'), h('i'));
  const panel = h('div', { class: 'stack' });
  let engine = null;
  let animator = null;
  let release = null;
  let step = 0;
  let disposed = false;
  let bars = null;
  let chips = null;
  let tiltTxt = null;
  let detTxt = null;

  const setStep = (n) => {
    step = n;
    [...stepsBar.children].forEach((c, i) => c.classList.toggle('on', i <= n));
  };
  const stopTest = () => { if (release) { release(); release = null; } };
  const newEngine = () => {
    engine = new SkateEngine(app.engineSettings());
    const es = engine.settings;
    app.input.sim.setMapper({ rotation: es.screenRotation, stance: es.stance, invertFlip: es.invertFlip, invertShove: es.invertShove });
    animator = new BoardAnimator(es.stance);
    animator.sensitivity = es.sensitivity;
    app.board.setStance(es.stance);
  };

  const showIntro = () => {
    stopTest();
    setStep(0);
    clear(panel).append(
      h('h2', { text: '1 · Posición cómoda' }),
      h('p', { text: 'Sujeta el móvil en horizontal, con la pantalla hacia arriba, como si llevaras la tabla en la mano. Esa será tu posición neutra: todos los trucos parten de ella y vuelven a ella.' }),
      h('div', { class: 'notice safety', 'data-testid': 'safety-note' }, h('b', { text: 'Seguridad: ' }), SAFETY_NOTE),
      app.input.simulated
        ? h('div', { class: 'notice' }, h('span', { class: 'tag-sim', text: 'SIMULACIÓN' }), ' ', app.input.reason || 'Sin sensores: la calibración usará datos simulados.')
        : h('p', { class: 'dim small', text: `Sensores activos · ${Math.round(app.input.rateHz) || '—'} Hz medidos.` }),
      h('div', { class: 'row' },
        h('button', { class: 'btn', 'data-testid': 'calib-start', text: 'Capturar referencia', onclick: () => { app.sfx.click(); capture(); } }),
        next ? h('button', { class: 'btn btn-ghost', text: 'Cancelar', onclick: () => app.go('#/inicio') }) : null));
  };

  const capture = async () => {
    setStep(1);
    newEngine();
    const ring = h('div', { class: 'ring', style: { '--p': 0 } }, h('span', { text: '0 %' }));
    const noise = h('p', { class: 'dim small center', text: 'Mantén el móvil quieto…' });
    clear(panel).append(h('h2', { text: '2 · Capturando referencia' }), h('p', { text: 'No muevas el móvil durante 1,5 segundos.' }), ring, noise);
    const result = await captureCalibration(app, engine, {
      onProgress(p, cal) {
        ring.style.setProperty('--p', p);
        ring.firstChild.textContent = `${Math.round(p * 100)} %`;
        const std = cal.currentGyroStd;
        noise.textContent = std > 0.08 ? 'Demasiado movimiento: quédate quieto' : 'Muy bien, sigue así…';
      },
    });
    if (disposed) return;
    if (!result.ok) {
      app.sfx.bail();
      clear(panel).append(
        h('h2', { text: 'Calibración no válida' }),
        ...result.issues.map((i) => h('div', { class: 'notice warn', text: issueText(i) })),
        h('div', { class: 'row' }, h('button', { class: 'btn', text: 'Repetir', onclick: capture })));
      return;
    }
    engine.applyCalibration(result);
    if (!app.input.simulated) app.markCalibrated(result);
    else app.simCalibrated = true;
    app.sfx.success();
    showTest(result);
  };

  const showTest = (result) => {
    setStep(2);
    bars = axisBars({ max: 10 });
    chips = primitiveChips();
    tiltTxt = h('p', { class: 'mono small', text: '' });
    detTxt = h('p', { class: 'small', 'data-testid': 'calib-detected', text: 'Prueba: inclina, gira o haz un ollie corto.' });
    const warnings = (result.warnings || []).map((w) => h('div', { class: 'notice', text: issueText(w) }));
    clear(panel).append(
      h('h2', { text: '3 · Prueba' }),
      h('p', { class: 'dim', text: `Referencia guardada · ${Math.round(result.sampleRateHz || app.input.rateHz)} Hz · inclinación ${Math.round(result.tiltFromFlatDeg || 0)}° respecto a plano.` }),
      ...warnings,
      h('h3', { text: 'Velocidad por eje' }), bars.el,
      tiltTxt,
      h('h3', { text: 'Primitivas detectadas' }), chips.el,
      detTxt,
      app.input.simulated ? simPanel(app, { tricks: ['OLLIE', 'KICKFLIP', 'HEELFLIP', 'SHUVIT'], title: 'SIMULADO' }) : null,
      h('div', { class: 'row' },
        h('button', { class: 'btn btn-ghost', text: 'Repetir calibración', onclick: () => { app.sfx.click(); capture(); } }),
        h('button', { class: 'btn', 'data-testid': 'calib-continue', text: next ? 'Continuar' : 'Hecho', onclick: () => { app.sfx.click(); app.go(next || '#/inicio'); } })));
    release = app.input.acquire((frame, simulated) => {
      const { events } = engine.process(frame, simulated);
      for (const e of events) {
        if (e.type === 'pop') animator.onPop(e.t);
        else if (e.type === 'recognized') { animator.onRecognized(e.result.trick, e.t); detTxt.textContent = `Detectado: ${trickName(e.result.trick)}${e.result.simulated ? ' · SIMULADO' : ''}`; }
        else if (e.type === 'landed') animator.onLanded(e.result.landed, e.t);
        else if (e.type === 'rejected') detTxt.textContent = `Movimiento descartado: ${e.reason === 'FREE_FALL' ? '¡No sueltes el móvil!' : e.reason}`;
      }
    });
  };

  const el = h('section', { class: 'screen' },
    h('div', { class: 'content' },
      topbar(app, 'Calibración', { back: next ? '#/modos' : '#/inicio' }),
      stepsBar,
      h('div', { class: 'calib' }, stage, h('div', { class: 'card' }, panel))));
  showIntro();
  const idlePose = { rotation: [0, 1, 0, 0], height: 0, shadow: 1, distance: 0, phase: 'RIDING' };
  return {
    el, stage, preset: 'demo', landscape: true,
    frame(now) {
      if (step === 2 && engine) {
        app.board.setPose(animator.update(now, engine.relativeWorldRotation()));
        bars.update(engine.lastRates);
        const s = engine.lastSnapshot;
        chips.update(s.primitives);
        tiltTxt.textContent = `Inclinación derecha ${fmtInt(s.tiltRightDeg)}° · adelante ${fmtInt(s.tiltForwardDeg)}° · giro ${fmtInt(s.yawDeg)}°`;
      } else {
        app.board.setPose(idlePose);
      }
    },
    onKey(e) { const k = simKeyToKind(e); if (k && step === 2) triggerSim(app, k); },
    dispose() { disposed = true; stopTest(); },
  };
}
