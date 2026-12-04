// S.K.A.T.E. local a 2 jugadores (pasándose el móvil): nombres, turnos, letras, historial y ganador.

import { h, clear, topbar } from '../dom.js';
import { GameSession } from '../../game/session.js';
import { SkateGame, SKATE_OUTCOMES, SKATE_ROLES } from '../../engine/skate.js';
import { trickName } from '../../engine/tricks.js';
import { qualityLabel } from '../../engine/config.js';
import { feedbackLayer, simPanel, simKeyToKind, triggerSim } from '../widgets.js';
import { recalibrateOverlay } from './play.js';
import { SAFETY_NOTE } from './calibration.js';

export function skateScreen(app) {
  if (!app.input.simulated && app.input.mode === 'sensors' && !app.calibration) {
    return { el: h('section', { class: 'screen' }), onShow: () => setTimeout(() => app.go(`#/calibrar?next=${encodeURIComponent('#/skate')}`), 0) };
  }
  const body = h('div', { class: 'stack' });
  const stage = h('div', { class: 'stage', 'data-testid': 'skate-stage' });
  const fb = feedbackLayer();
  const playArea = h('div', { class: 'skate-play' }, stage, fb.flashEl,
    h('div', { style: { position: 'absolute', left: 0, right: 0, top: '10px', display: 'flex', justifyContent: 'center', pointerEvents: 'none', zIndex: 3 } }, fb.pop));
  let game = null;
  let session = null;
  let armed = false;
  let startedAt = 0;
  let names = [app.settings.playerName || 'Jugador 1', 'Jugador 2'];
  let retry = true;
  let recorded = false;

  const lettersEl = (i) => h('div', { class: 'letters', 'aria-label': `Letras: ${game.lettersOf(i) || 'ninguna'}` },
    game.word.split('').map((ch, k) => h('span', { class: k < game.state.players[i].letters ? 'on' : '', text: ch })));

  const playersEl = () => h('div', { class: 'players' }, game.state.players.map((p, i) => h('div', { class: `player ${game.state.activeIndex === i && game.state.phase !== 'GAME_OVER' ? 'active' : ''}` },
    h('div', { class: 'row between' }, h('b', { text: p.name }), h('span', { class: 'small dim', text: game.state.activeIndex === i && game.state.phase !== 'GAME_OVER' ? SKATE_ROLES[game.activeRole] : '' })),
    lettersEl(i))));

  const historyEl = () => h('div', { class: 'card history', 'data-testid': 'skate-history' }, h('h3', { text: 'Historial' }),
    game.state.history.length ? game.state.history.slice().reverse().map((r) => h('div', { class: 'h' },
      h('span', { class: 'dim', text: `#${r.turn}` }),
      h('b', { text: game.state.players[r.playerIndex].name }),
      h('span', { text: `${SKATE_ROLES[r.role]}: ${r.attempt.trick ? trickName(r.attempt.trick) : 'sin truco'}${r.attempt.trick && !r.attempt.landed ? ' (caída)' : ''}${r.attempt.simulated ? ' · SIM' : ''}` }),
      h('span', { class: r.outcome.includes('FAILED') || r.outcome === 'GAME_WON' ? 'alert-text' : 'accent', text: SKATE_OUTCOMES[r.outcome] }),
      r.lettersAfter ? h('span', { class: 'mono', text: r.lettersAfter }) : null))
      : h('p', { class: 'dim small', text: 'Aún no hay turnos.' }));

  const setup = () => {
    const in1 = h('input', { type: 'text', value: names[0], maxlength: 16, 'aria-label': 'Jugador 1', 'data-testid': 'p1' });
    const in2 = h('input', { type: 'text', value: names[1], maxlength: 16, 'aria-label': 'Jugador 2', 'data-testid': 'p2' });
    const sw = h('input', { type: 'checkbox', class: 'switch', checked: retry });
    clear(body).append(
      h('div', { class: 'card' },
        h('h2', { text: 'Duelo local' }),
        h('p', { class: 'dim', text: 'Un jugador MARCA un truco; el otro debe RESPONDER con el mismo truco aterrizado. Si falla, se lleva una letra. Quien completa S.K.A.T.E. pierde. Os pasáis el móvil en mano entre turnos.' }),
        h('div', { class: 'grid' }, h('label', null, h('div', { class: 'small dim', text: 'Jugador 1' }), in1), h('label', null, h('div', { class: 'small dim', text: 'Jugador 2' }), in2)),
        h('div', { class: 'setting' }, h('div', { class: 'txt' }, h('b', { text: 'Última letra con 2 intentos' }), h('span', { text: 'Con S.K.A.T. el que responde tiene una segunda oportunidad.' })), sw),
        h('div', { class: 'notice safety', text: `Entregad el móvil en mano, nunca lanzado. ${SAFETY_NOTE}` }),
        h('button', { class: 'btn btn-lg', 'data-testid': 'skate-start', text: 'Empezar duelo', onclick: () => {
          names = [in1.value.trim() || 'Jugador 1', in2.value.trim() || 'Jugador 2'];
          retry = sw.checked;
          game = new SkateGame(names, { lastLetterRetry: retry });
          startedAt = performance.now();
          recorded = false;
          app.sfx.click();
          turn();
        } })));
  };

  const turn = () => {
    armed = false;
    const s = game.state;
    if (s.phase === 'GAME_OVER') return gameOver();
    const p = game.activePlayer;
    const setter = s.phase === 'SET';
    clear(body).append(
      playersEl(),
      h('div', { class: 'card accent-edge', 'data-testid': 'skate-turn' },
        h('div', { class: 'small dim', text: `Turno ${s.history.length + 1}` }),
        h('h2', { text: setter ? `${p.name}: marca un truco` : `${p.name}: responde con ${trickName(s.targetTrick)}` }),
        h('p', { class: 'dim', text: setter ? 'Haz cualquier truco y aterrízalo limpio. Si fallas, el turno pasa al rival.' : `Tienes ${s.attemptsLeft} ${s.attemptsLeft > 1 ? 'intentos' : 'intento'}. Debe ser el mismo truco y aterrizado.` }),
        h('div', { class: 'row' },
          h('button', { class: 'btn', 'data-testid': 'skate-ready', text: app.input.simulated ? 'Listo' : 'Listo (calibrar 1,5 s)', onclick: () => ready() }),
          !setter ? h('button', { class: 'btn btn-dark', text: 'Ver truco', onclick: () => session.animator.playDemo(s.targetTrick, performance.now()) }) : null)),
      playArea,
      app.input.simulated ? simPanel(app, { title: 'SIMULADO' }) : null,
      historyEl());
    app.board.attach(stage);
  };

  const ready = () => {
    const arm = () => {
      armed = true;
      fb.banner(playArea, '¡Adelante!', game.state.phase === 'SET' ? 'Marca tu truco' : `Responde: ${trickName(game.state.targetTrick)}`, 1300, '#C6FF3D');
    };
    if (app.input.simulated) { arm(); return; }
    session.pause();
    recalibrateOverlay(app, session.engine, playArea, (r) => { if (r.ok) session.recalibrate(r); session.resume(); arm(); });
  };

  const submit = (attempt, label) => {
    armed = false;
    const rec = game.submit(attempt);
    const outcome = SKATE_OUTCOMES[rec.outcome];
    if (rec.outcome === 'MATCH_FAILED_LETTER' || rec.outcome === 'GAME_WON') app.sfx.letter(); else if (rec.outcome !== 'SET_FAILED') app.sfx.success();
    fb.banner(playArea, outcome, label, 1600, rec.outcome.includes('FAILED') || rec.outcome === 'GAME_WON' ? '#FF4D5A' : '#C6FF3D');
    setTimeout(() => turn(), 1700);
  };

  const onEvent = (e) => {
    if (e.type === 'recognized') fb.showTrick(e.result.trick, { simulated: e.result.simulated });
    if (!armed) return;
    if (e.type === 'landed') {
      const r = e.result;
      fb.showTrick(r.trick, { quality: r.quality, simulated: r.simulated, failed: !r.landed });
      submit({ trick: r.trick, landed: r.landed, quality: r.quality, simulated: r.simulated }, `${trickName(r.trick)} · ${r.landed ? qualityLabel(r.quality).es : 'caída'}`);
    } else if (e.type === 'rejected') {
      if (e.reason === 'FREE_FALL') fb.banner(playArea, '¡No sueltes el móvil! Truco anulado', SAFETY_NOTE, 2400);
      if (e.bail) setTimeout(() => submit({ trick: null, landed: false, quality: 0, simulated: e.simulated }, e.messageEs), e.reason === 'FREE_FALL' ? 2400 : 0);
    }
  };

  const gameOver = () => {
    const w = game.state.players[game.state.winnerIndex];
    if (!recorded) {
      recorded = true;
      const sim = app.input.simulated || session.anySimulated;
      app.recordPractice({ skateGame: true, simulated: sim, durationMs: performance.now() - startedAt, xp: sim ? 5 : 20 });
    }
    app.sfx.success();
    clear(body).append(
      h('div', { class: 'card accent-edge center', 'data-testid': 'skate-winner' },
        h('div', { class: 'small dim', text: 'Ganador' }),
        h('div', { class: 'big-score', text: w.name }),
        app.input.simulated ? h('span', { class: 'tag-sim', text: 'SIMULADO' }) : null),
      playersEl(),
      h('div', { class: 'row' },
        h('button', { class: 'btn', text: 'Revancha', onclick: () => { game.reset(); startedAt = performance.now(); recorded = false; turn(); } }),
        h('button', { class: 'btn btn-dark', text: 'Cambiar jugadores', onclick: () => setup() }),
        h('button', { class: 'btn btn-ghost', text: 'Menú', onclick: () => app.go('#/inicio') })),
      historyEl());
  };

  session = new GameSession(app, { mode: 'skate', onEvent });
  const el = h('section', { class: 'screen' }, h('div', { class: 'content' }, topbar(app, 'S.K.A.T.E.'), body));
  setup();
  return {
    el, stage, preset: 'demo', landscape: true,
    onShow() { session.start(performance.now()); },
    frame(now) { const pose = session.tick(now); if (pose) app.board.setPose(pose); },
    onKey(e) { if (e.target && e.target.tagName === 'INPUT') return; const k = simKeyToKind(e); if (k) { e.preventDefault(); triggerSim(app, k); } },
    onRotation() { session.applySettings(); },
    dispose() { session.dispose(); },
  };
}
