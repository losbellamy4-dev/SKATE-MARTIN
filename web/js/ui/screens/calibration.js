// Calibración: 1) postura cómoda + aviso de seguridad, 2) captura de referencia (1,5 s quieto),
// 3) pantalla de prueba: la tabla imita el móvil, barras por eje y primitivas detectadas, y
//    grabación de trazas de sensores (CSV, docs/TRACES.md) para medir el reconocimiento con datos reales.

import { h, clear, topbar, fmtInt } from '../dom.js';
import { SkateEngine } from '../../engine/pipeline.js';
import { BoardAnimator } from '../../engine/animator.js';
import { TRICKS, trickName } from '../../engine/tricks.js';
import { TraceRecorder } from '../../engine/trace.js';
import { browserSummary } from '../../platform/device.js';
import { captureCalibration } from '../../game/session.js';
import { CALIBRATION_ISSUES } from '../../engine/calibration.js';

const issueText = (id) => (CALIBRATION_ISSUES[id] ? CALIBRATION_ISSUES[id].messageEs : String(id));
import { axisBars, primitiveChips, simPanel, simKeyToKind, triggerSim } from '../widgets.js';

export const SAFETY_NOTE = 'Sujeta siempre el móvil; giros cortos de muñeca. Nunca lo lances ni lo sueltes.';

/** Saves a trace through the browser's download (a CSV file in the Downloads folder). */
function downloadTrace(t) {
  const url = URL.createObjectURL(new Blob([t.text], { type: 'text/csv' }));
  const a = h('a', { href: url, download: t.name, style: { display: 'none' } });
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60000);
}

const traceFile = (t) => new File([t.text], t.name, { type: 'text/csv' });

/** True if the system share sheet can take a CSV file (Web Share with files: most phones). */
function canShareFiles() {
  try {
    return typeof navigator !== 'undefined' && typeof navigator.share === 'function' && typeof navigator.canShare === 'function'
      && navigator.canShare({ files: [traceFile({ text: 'x', name: 'x.csv' })] });
  } catch (_) {
    return false;
  }
}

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
  // Sensor-trace recorder (step 3). Every frame goes through it while recording.
  let recorder = null;
  let recLabel = '';
  let recUi = null;
  let recError = '';
  let lastTrace = null;
  let lastRecUiAt = 0;
  const shareOk = canShareFiles();

  const setStep = (n) => {
    step = n;
    [...stepsBar.children].forEach((c, i) => c.classList.toggle('on', i <= n));
  };
  const stopTest = () => {
    finishRecording(); // leaving the test (new calibration, other screen): save what was recorded
    if (release) { release(); release = null; }
  };

  const recStatusText = (rec) => `● Grabando ${rec.header.label ? trickName(rec.header.label) : 'libre'} · ${Math.floor(rec.elapsedMs / 1000)} s · `
    + `${rec.frames.length} muestras · ${rec.tricks} ${rec.tricks === 1 ? 'truco' : 'trucos'}`;

  const updateRecUi = () => {
    if (!recUi) return;
    const rec = recorder;
    recUi.toggle.textContent = rec ? 'Parar y descargar' : 'Grabar traza';
    recUi.toggle.classList.toggle('btn-rec', !!rec);
    recUi.select.disabled = !!rec;
    recUi.badge.hidden = !rec;
    // The live counter changes every 200 ms: only end-of-recording messages are announced to screen readers.
    recUi.status.setAttribute('aria-live', rec ? 'off' : 'polite');
    recUi.status.textContent = rec ? recStatusText(rec) : recError;
    recUi.status.classList.toggle('rec-on', !!rec);
    if (rec) { recUi.badge.textContent = `● GRABANDO ${Math.floor(rec.elapsedMs / 1000)} s`; return; }
    clear(recUi.last);
    if (!lastTrace) return;
    recUi.last.append(
      h('p', { class: 'small' }, h('b', { text: 'Última traza: ' }), h('span', { class: 'mono', 'data-testid': 'rec-file', text: lastTrace.name })),
      h('p', { class: 'dim small', 'data-testid': 'rec-summary', text: lastTrace.summary }),
      h('div', { class: 'row' },
        h('button', { class: 'btn btn-ghost', 'data-testid': 'rec-download', text: 'Descargar CSV', onclick: () => { app.sfx.click(); downloadTrace(lastTrace); } }),
        shareOk ? h('button', {
          class: 'btn btn-ghost', 'data-testid': 'rec-share', text: 'Compartir',
          onclick: () => {
            app.sfx.click();
            navigator.share({ files: [traceFile(lastTrace)], title: lastTrace.name, text: 'Traza de sensores de Skate Martin' })
              .catch((e) => { if (e && e.name !== 'AbortError') { recError = `No se pudo compartir: ${e.message || e}`; updateRecUi(); } });
          },
        }) : null));
  };

  const startRecording = () => {
    if (recorder || !engine || step !== 2) return;
    recError = '';
    recorder = new TraceRecorder(engine, { label: recLabel || null, simulated: app.input.simulated, device: browserSummary(), source: 'web' });
    updateRecUi();
  };

  /** Ends the recording (if any). `download` = save the file now (needs the user's tap on most browsers). */
  function finishRecording({ download = true } = {}) {
    const rec = recorder;
    if (!rec) return;
    recorder = null;
    if (!rec.frames.length) {
      recError = 'No ha llegado ningún dato de los sensores: no se ha guardado nada.';
      updateRecUi();
      return;
    }
    lastTrace = { name: rec.fileName(), text: rec.toText(), summary: rec.summary() };
    recError = download ? '' : 'La grabación se ha detenido sola: pulsa «Descargar CSV» para guardarla.';
    if (download) downloadTrace(lastTrace);
    updateRecUi();
  }

  const recordingBlock = () => {
    const select = h('select', { 'data-testid': 'rec-label', 'aria-label': 'Truco que vas a repetir en la grabación', onchange: (e) => { recLabel = e.target.value; } },
      h('option', { value: '', text: 'Libre (sin etiqueta)' }),
      TRICKS.map((t) => h('option', { value: t.id, text: t.name })));
    select.value = recLabel;
    recUi = {
      select,
      toggle: h('button', { class: 'btn btn-ghost', 'data-testid': 'rec-toggle', text: 'Grabar traza', onclick: () => { app.sfx.click(); if (recorder) finishRecording(); else startRecording(); } }),
      status: h('p', { class: 'small', 'data-testid': 'rec-status', text: '' }),
      last: h('div', { 'data-testid': 'rec-last' }),
      badge: recUi && recUi.badge,
    };
    if (!recUi.badge) { recUi.badge = h('div', { class: 'rec-badge', 'data-testid': 'rec-badge', hidden: true }); stage.appendChild(recUi.badge); }
    updateRecUi();
    return h('div', { class: 'rec-block' },
      h('h3', { text: 'Grabación de trazas' }),
      h('p', { class: 'dim small', text: 'Graba los datos crudos de los sensores mientras repites un truco (elige cuál): el fichero CSV sirve para medir y ajustar el reconocimiento en un ordenador. '
        + 'Solo guarda datos de movimiento, los ajustes del juego y el tipo de navegador. Máximo 2 minutos por grabación.' }),
      h('div', { class: 'row' }, select, recUi.toggle),
      recUi.status,
      recUi.last);
  };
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
    stopTest(); // "Repetir calibración" from the test step: its frame consumer must not stay registered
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
      recordingBlock(),
      h('div', { class: 'row' },
        h('button', { class: 'btn btn-ghost', text: 'Repetir calibración', onclick: () => { app.sfx.click(); capture(); } }),
        h('button', { class: 'btn', 'data-testid': 'calib-continue', text: next ? 'Continuar' : 'Hecho', onclick: () => { app.sfx.click(); app.go(next || '#/inicio'); } })));
    release = app.input.acquire((frame, simulated) => {
      const { events } = recorder ? recorder.process(frame, simulated) : engine.process(frame, simulated);
      if (recorder && recorder.done) finishRecording({ download: false }); // 2-minute limit or source change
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
        if (recorder && now - lastRecUiAt >= 200) { lastRecUiAt = now; updateRecUi(); }
      } else {
        app.board.setPose(idlePose);
      }
    },
    onKey(e) { const k = simKeyToKind(e); if (k && step === 2) triggerSim(app, k); },
    dispose() { disposed = true; stopTest(); },
  };
}
