// Partida (Libre / Contrarreloj / Desafío) with full HUD, and Resultados.

import { h, clear, icon, iconBtn, fmtInt, fmtTime, fmtPct, fmtDuration, progressBar } from '../dom.js';
import { GameSession, captureCalibration } from '../../game/session.js';
import { challengeById } from '../../engine/challenges.js';
import { trickName, TRICK_BY_ID } from '../../engine/tricks.js';
import { qualityLabel } from '../../engine/config.js';
import { progressInLevel, titleForLevel } from '../../engine/progression.js';
import { feedbackLayer, simPanel, simKeyToKind, triggerSim, pointsText } from '../widgets.js';
import { enterFullscreenLandscape, exitFullscreen } from '../../platform/device.js';
import { isTouchDevice } from '../../platform/sensors.js';
import { SAFETY_NOTE } from './calibration.js';

const plural = (n, word) => `${n} ${word}${n === 1 ? '' : 's'}`;

export function modeInfo(params) {
  const modo = params.modo || 'libre';
  if (modo === 'crono') { const s = Number(params.s) === 120 ? 120 : 60; return { mode: 'crono', label: `Contrarreloj ${s === 120 ? '2 min' : '60 s'}`, durationMs: s * 1000 }; }
  if (modo === 'reto') {
    const c = challengeById(params.id);
    if (c) return { mode: 'reto', label: `Desafío: ${c.titleEs}`, challenge: c, durationMs: c.timeLimitSec ? c.timeLimitSec * 1000 : null };
  }
  return { mode: 'libre', label: 'Libre', durationMs: null };
}

/** Recalibration overlay used in-game (works with sensors and in SIMULATION). */
export function recalibrateOverlay(app, engine, container, done) {
  const ring = h('div', { class: 'ring', style: { '--p': 0 } }, h('span', { text: '0 %' }));
  const layer = h('div', { class: 'pause-layer' }, h('div', { class: 'pause-card' },
    h('h2', { text: 'Recalibrando' }), h('p', { text: 'Vuelve a tu posición cómoda y quédate quieto 1,5 s.' }),
    h('p', { class: 'small accent', text: SAFETY_NOTE }), ring));
  container.appendChild(layer);
  captureCalibration(app, engine, { onProgress(p) { ring.style.setProperty('--p', p); ring.firstChild.textContent = `${Math.round(p * 100)} %`; } })
    .then((r) => {
      layer.remove();
      if (r.ok) { if (!app.input.simulated) app.markCalibrated(r); app.toast('Calibración actualizada', '', 1800); }
      else app.toast('Calibración no válida: mantén el móvil quieto', 'warn');
      done(r);
    });
}

export function playScreen(app, params) {
  const info = modeInfo(params);
  if (!app.input.simulated && app.input.mode === 'sensors' && !app.calibration) {
    const el = h('section', { class: 'screen' });
    return { el, onShow: () => setTimeout(() => app.go(`#/calibrar?next=${encodeURIComponent(location.hash)}`), 0) };
  }
  const stage = h('div', { class: 'stage', 'data-testid': 'play-stage' });
  const fb = feedbackLayer();
  const scoreVal = h('div', { class: 'score-value', 'data-testid': 'score', text: '0' });
  const comboMult = h('span', { class: 'combo-mult', 'data-testid': 'combo', text: '' });
  const comboFill = h('i', { style: { width: '0%' } });
  const comboSub = h('div', { class: 'combo-sub', text: '' });
  const timer = info.durationMs ? h('div', { class: 'timer', 'data-testid': 'timer', text: fmtTime(info.durationMs) }) : null;
  const lastTxt = h('span', { 'data-testid': 'last-trick', text: 'Haz un ollie para empezar' });
  const statTxt = h('span', { class: 'dim', text: '' });
  const objTxt = h('div', { class: 'small', text: '' });
  const objBar = progressBar(0);
  const objective = info.challenge ? h('div', { class: 'objective', 'data-testid': 'objective' }, h('b', { text: info.challenge.titleEs }), h('div', { class: 'small dim', text: info.challenge.descriptionEs }), objTxt, objBar) : null;
  let paused = false;
  let ending = false;
  let pauseLayer = null;
  let shown = 0;
  let lastFrame = 0;
  let lastSecond = null;
  let multShown = '';
  let wentFullscreen = false;

  const hud = h('div', { class: 'hud' },
    h('div', { class: 'hud-top' },
      h('div', { class: 'score-box' }, h('div', { class: 'k', text: info.label }), scoreVal),
      h('div', { class: 'combo-box' }, comboMult, h('div', { class: 'combo-bar' }, comboFill), comboSub),
      h('div', { class: 'hud-right' }, timer,
        iconBtn('recal', 'Recalibrar', () => recal()),
        iconBtn('pause', 'Pausa', () => togglePause()))),
    h('div', { class: 'hud-mid' }, fb.pop),
    h('div', { class: 'hud-bottom' },
      objective,
      h('div', { class: 'last-bar' }, lastTxt, statTxt, app.input.simulated ? h('span', { class: 'tag-sim', text: 'SIMULACIÓN' }) : null),
      app.input.simulated ? simPanel(app) : null));

  const el = h('section', { class: 'screen fullbleed play' }, stage, fb.flashEl, fb.pointsLayer, hud);

  const updateStats = () => {
    const s = session.score;
    statTxt.textContent = `${plural(s.landed.length, 'aterrizado')} · ${plural(s.attempts, 'intento')} · ${plural(s.bails, 'caída')}`;
  };

  const onEvent = (e) => {
    switch (e.type) {
      case 'recognized':
        fb.showTrick(e.result.trick, { simulated: e.result.simulated });
        break;
      case 'landed': {
        const r = e.result;
        fb.showTrick(r.trick, { quality: r.quality, simulated: r.simulated, failed: !r.landed });
        if (r.landed) fb.flash('land');
        break;
      }
      case 'trickScored': {
        const sc = e.scored;
        fb.points(pointsText(sc.points));
        if (sc.newTrickBonus) setTimeout(() => fb.points(`¡Nuevo! +${sc.newTrickBonus}`), 180);
        lastTxt.textContent = `${trickName(sc.trick)} · ${qualityLabel(sc.result.quality).es} · ${fmtInt(sc.points)} pts${sc.result.simulated ? ' · SIMULADO' : ''}`;
        updateStats();
        break;
      }
      case 'comboBanked':
        if (e.combo.size > 1) { fb.points(`Combo x${e.combo.multiplier.toFixed(2).replace(/\.?0+$/, '')} ${pointsText(e.banked)}`); app.sfx.success(); }
        break;
      case 'bailed':
        fb.flash('bail');
        fb.points(e.penalty ? `−${e.penalty}` : 'Caída', true);
        lastTxt.textContent = `Caída: ${e.reasonEs || 'aterrizaje fallido'}${e.lostCombo ? ' · combo cobrado sin multiplicador' : ''}`;
        updateStats();
        break;
      case 'rejected':
        if (e.reason === 'FREE_FALL') fb.banner(el, '¡No sueltes el móvil! Truco anulado', SAFETY_NOTE, 2800);
        else if (e.bail) fb.banner(el, e.messageEs, 'Caída: −100 y el combo se cobra sin multiplicador', 1800, '#FFB13D');
        else lastTxt.textContent = `Movimiento ignorado: ${e.messageEs}`;
        break;
      case 'challengeCompleted':
        app.sfx.success();
        fb.banner(el, '¡Desafío completado!', app.input.simulated ? 'Sesión simulada: no cuenta para tu progreso' : `+${info.challenge.rewardXp} XP`, 1800, '#C6FF3D');
        setTimeout(() => end(), 1700);
        break;
      case 'timeUp':
        fb.banner(el, '¡Tiempo!', '', 1400, '#3DD6FF');
        setTimeout(() => end(), 1300);
        break;
      default: break;
    }
  };

  const session = new GameSession(app, { mode: info.mode, durationMs: info.durationMs, challenge: info.challenge || null, onEvent });

  const end = (save = true) => {
    if (ending) return;
    ending = true;
    const summary = session.finish();
    if (!save || !summary) { app.go('#/inicio'); return; }
    const report = app.finishSession(summary, { mode: info.mode, modeLabel: info.label, challenge: info.challenge || null, tracker: session.tracker });
    report.replayHash = location.hash;
    app.go('#/resultados');
  };

  const togglePause = () => (paused ? resume() : pause());
  const pause = () => {
    if (paused || ending) return;
    paused = true;
    session.pause();
    app.sfx.roll(false);
    pauseLayer = h('div', { class: 'pause-layer', 'data-testid': 'pause' }, h('div', { class: 'pause-card' },
      h('h2', { text: 'Pausa' }),
      h('p', { class: 'small dim', text: SAFETY_NOTE }),
      h('button', { class: 'btn', text: 'Reanudar', onclick: () => resume() }),
      h('button', { class: 'btn btn-info', text: 'Recalibrar', onclick: () => { resume(); recal(); } }),
      h('button', { class: 'btn btn-dark', text: 'Terminar y ver resultados', 'data-testid': 'end', onclick: () => end(true) }),
      h('button', { class: 'btn btn-ghost', text: 'Salir sin guardar', onclick: async () => { if (await app.confirm('¿Salir?', 'La sesión no se guardará.', { ok: 'Salir', danger: true })) end(false); } })));
    el.appendChild(pauseLayer);
  };
  const resume = () => {
    if (!paused) return;
    paused = false;
    if (pauseLayer) { pauseLayer.remove(); pauseLayer = null; }
    session.resume();
  };
  const recal = () => {
    if (ending) return;
    session.pause();
    recalibrateOverlay(app, session.engine, el, (r) => { if (r.ok) session.recalibrate(r); session.resume(); });
  };

  return {
    el, stage, session, preset: 'play', landscape: true,
    onShow() {
      session.start(performance.now());
      updateStats();
      fb.banner(el, info.mode === 'reto' ? info.challenge.titleEs : '¡A rodar!', info.mode === 'reto' ? info.challenge.descriptionEs : 'Giros cortos de muñeca · móvil siempre en la mano', 1600, '#C6FF3D');
      app.sfx.roll(true, 2.5);
      if (isTouchDevice() && !document.fullscreenElement) { wentFullscreen = true; enterFullscreenLandscape(); }
    },
    frame(now) {
      const dt = lastFrame ? Math.min((now - lastFrame) / 1000, 0.1) : 0;
      lastFrame = now;
      const pose = session.tick(now);
      if (pose) app.board.setPose(pose);
      const s = session.score;
      if (!s) return;
      const target = s.displayScore;
      shown += (target - shown) * Math.min(1, dt * 9);
      if (Math.abs(target - shown) < 1) shown = target;
      scoreVal.textContent = fmtInt(shown);
      const c = s.combo;
      const mult = c && c.size > 1 ? `x${c.multiplier.toFixed(2).replace(/\.?0+$/, '')}` : '';
      if (mult !== multShown) { multShown = mult; comboMult.textContent = mult; comboMult.classList.remove('bump'); void comboMult.offsetWidth; if (mult) comboMult.classList.add('bump'); }
      comboFill.style.width = `${Math.round(s.comboTimeLeft(now) * 100)}%`;
      comboSub.textContent = c ? `${c.size} ${c.size === 1 ? 'truco' : 'trucos'} · ${fmtInt(c.points)}` : '';
      if (timer) {
        const rem = session.remaining(now);
        timer.textContent = fmtTime(rem);
        timer.classList.toggle('low', rem < 10000);
        const sec = Math.ceil(rem / 1000);
        if (sec !== lastSecond) { if (sec <= 5 && sec > 0 && !paused) app.sfx.tick(); lastSecond = sec; }
      }
      if (session.tracker) { objTxt.textContent = session.tracker.progressTextEs; objBar.firstChild.style.width = `${Math.round(session.tracker.progress * 100)}%`; }
      if (pose) app.sfx.roll(!paused && !ending && pose.phase === 'RIDING', pose.speed);
    },
    onKey(e) {
      if (e.key === 'Escape' || e.key === 'p' || e.key === 'P') { e.preventDefault(); togglePause(); return; }
      if (paused) return;
      const k = simKeyToKind(e);
      if (k) { e.preventDefault(); triggerSim(app, k); }
    },
    onHidden() { pause(); },
    onRotation() { session.applySettings(); },
    onInputChanged() { end(false); },
    dispose() {
      app.sfx.roll(false);
      session.dispose();
      if (wentFullscreen) exitFullscreen();
    },
  };
}

export function resultsScreen(app) {
  const r = app.lastReport;
  if (!r) {
    return { el: h('section', { class: 'screen' }, h('div', { class: 'content' },
      h('header', { class: 'topbar' }, iconBtn('back', 'Volver', () => app.go('#/inicio')), h('h1', { text: 'Resultados' })),
      h('div', { class: 'empty' }, h('p', { text: 'Todavía no has terminado ninguna sesión.' }), h('button', { class: 'btn', text: 'Jugar', onclick: () => app.go('#/modos') })))) };
  }
  const s = r.summary;
  const tile = (k, v) => h('div', { class: 'tile' }, h('div', { class: 'k', text: k }), h('div', { class: 'v', text: v }));
  const lvlUp = r.levelAfter > r.levelBefore;
  const ch = r.challenge;
  const el = h('section', { class: 'screen' }, h('div', { class: 'content stack' },
    h('header', { class: 'topbar' }, iconBtn('back', 'Menú', () => app.go('#/inicio')), h('h1', null, h('span', { class: 'slash', text: '/' }), 'Resultados')),
    h('div', { class: 'row between' },
      h('div', null,
        h('div', { class: 'dim small', text: r.modeLabel }),
        h('div', { class: 'big-score', 'data-testid': 'final-score', text: fmtInt(s.score) }),
        h('div', { class: 'row' },
          r.newRecord ? h('span', { class: 'chip on', text: '¡Nuevo récord!' }) : null,
          r.simulated ? h('span', { class: 'tag-sim', text: 'SIMULADO' }) : null)),
      h('div', { class: 'card', style: { minWidth: 'min(320px,100%)' } },
        h('div', { class: 'xp-line' }, h('b', { text: `+${fmtInt(r.xp)} XP` }), h('span', { class: 'dim', text: `Nivel ${r.levelAfter} · ${titleForLevel(r.levelAfter)}` })),
        progressBar(progressInLevel(r.xpTotal || 0)),
        lvlUp ? h('p', { class: 'accent', text: `¡Subes a nivel ${r.levelAfter}!` }) : null)),
    r.simulated ? h('div', { class: 'notice', text: 'Sesión simulada: no cuenta para récords, trucos aterrizados, logros ni desafíos, y da el 25 % de la XP.' }) : null,
    ch ? h('div', { class: `card ${ch.completed ? 'accent-edge' : 'alert-edge'}` },
      h('h3', { text: `${ch.def.titleEs}: ${ch.completed ? 'completado' : 'no superado'}` }),
      h('p', { class: 'dim', text: ch.progressText }),
      ch.completed && ch.counted ? h('p', { class: 'accent', text: ch.first ? `Recompensa: +${ch.def.rewardXp} XP` : 'Ya lo habías completado: sin XP extra.' }) : null,
      ch.completed && !ch.counted ? h('p', { class: 'dim', text: 'Completado en simulación: no se guarda como superado.' }) : null) : null,
    h('div', { class: 'grid tight' },
      tile('Trucos', fmtInt(s.tricksLanded)),
      tile('Intentos', fmtInt(s.attempts)),
      tile('Precisión', fmtPct(s.accuracy)),
      tile('Caídas', fmtInt(s.bails)),
      tile('Mejor combo', `${s.bestComboTricks} · ${fmtInt(s.bestComboPoints)}`),
      tile('Mejor truco', s.bestTrick ? `${trickName(s.bestTrick.trick)}` : '—'),
      tile('Perfectos', fmtInt(s.perfectCount)),
      tile('Calidad media', s.tricksLanded ? qualityLabel(s.averageQuality).es : '—'),
      tile('Duración', fmtDuration(s.durationMs))),
    r.unlocked.length ? h('div', { class: 'stack' }, h('h2', { text: 'Logros desbloqueados' }),
      r.unlocked.map((a) => h('div', { class: 'unlock' }, icon('check'), h('div', null, h('b', { text: a.titleEs }), h('div', { class: 'small dim', text: a.descriptionEs }))))) : null,
    Object.keys(s.trickCounts).length ? h('div', { class: 'card' }, h('h3', { text: 'Trucos de la sesión' }),
      h('div', { class: 'row' }, Object.entries(s.trickCounts).sort((a, b) => b[1] - a[1]).map(([id, n]) => h('span', { class: 'chip', text: `${TRICK_BY_ID[id] ? TRICK_BY_ID[id].name : id} ×${n}` })))) : null,
    h('div', { class: 'row' },
      h('button', { class: 'btn', 'data-testid': 'again', text: 'Otra vez', onclick: () => app.go(r.replayHash || '#/modos') }),
      h('button', { class: 'btn btn-dark', text: 'Estadísticas', onclick: () => app.go('#/estadisticas') }),
      h('button', { class: 'btn btn-ghost', text: 'Menú', onclick: () => app.go('#/inicio') }))));
  if (r.unlocked.length || lvlUp) setTimeout(() => app.sfx.success(), 250);
  return { el };
}
