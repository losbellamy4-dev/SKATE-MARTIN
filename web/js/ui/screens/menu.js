// Splash, Inicio (home) and Selección de modo.

import { h, icon, iconBtn, fmtInt, progressBar } from '../dom.js';
import { showroomPose, VIEW_POSES } from '../../render/board3d.js';
import { statsLevel, progressInLevel, titleForLevel, xpToReach } from '../../engine/progression.js';

const LOGO_BOARD = `<svg viewBox="0 0 420 120" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
  <path d="M18 52 Q8 30 30 34 L60 46 H360 L390 34 Q412 30 402 52 Q396 64 372 64 H48 Q24 64 18 52 Z" fill="#C6FF3D"/>
  <path d="M60 46 H360" stroke="#0E0F12" stroke-width="5" stroke-dasharray="26 14"/>
  <rect x="96" y="64" width="44" height="10" fill="#B8BCC4"/><rect x="280" y="64" width="44" height="10" fill="#B8BCC4"/>
  <circle cx="104" cy="92" r="18" fill="#F4F1EA"/><circle cx="132" cy="92" r="18" fill="#E2DED4"/>
  <circle cx="288" cy="92" r="18" fill="#F4F1EA"/><circle cx="316" cy="92" r="18" fill="#E2DED4"/>
  <circle cx="104" cy="92" r="6" fill="#23262D"/><circle cx="288" cy="92" r="6" fill="#23262D"/>
</svg>`;

function svgFrom(markup) {
  const t = document.createElement('template');
  t.innerHTML = markup.trim(); // trusted constant markup
  return t.content.firstChild;
}

export function wordmark(size = '') {
  return h('div', { class: `logo-word ${size}` }, h('span', { text: 'Skate' }), h('span', { class: 'l2', text: 'Martin' }));
}

export function splashScreen(app) {
  let starting = false;
  const btn = h('button', { class: 'btn btn-lg', 'data-testid': 'start', text: 'Empezar' });
  const status = h('p', { class: 'dim small', text: 'Tu móvil es la tabla. Giros cortos de muñeca, el móvil siempre en la mano.' });
  const start = async () => {
    if (starting) return;
    starting = true;
    btn.disabled = true;
    btn.textContent = 'Detectando sensores…';
    status.textContent = 'Comprobando giroscopio y acelerómetro…';
    await app.begin();
  };
  btn.addEventListener('click', (e) => { e.stopPropagation(); start(); });
  const el = h('section', { class: 'screen splash', onclick: start },
    h('div', { class: 'logo' }, svgFrom(LOGO_BOARD), wordmark()),
    btn,
    h('div', { class: 'tap-hint', text: 'Toca para empezar' }),
    status,
    h('div', { class: 'splash-foot', text: 'Juego original · gráficos y sonidos generados en tu dispositivo · sin conexión' }));
  el.querySelector('svg').classList.add('logo-board');
  return { el, onKey: (e) => { if (e.key === 'Enter' || e.key === ' ') start(); } };
}

export function inputStatus(app) {
  const m = app.input.mode;
  if (m === 'sensors') return h('div', { class: 'input-status' }, h('span', { class: 'dot ok' }), h('span', { text: `Sensores activos · ${Math.round(app.input.rateHz) || '—'} Hz` }));
  if (m === 'needs-permission') {
    return h('div', { class: 'input-status' }, h('span', { class: 'dot' }),
      h('button', { class: 'btn btn-info btn-sm', text: 'Activar sensores', onclick: async () => { await app.input.detect(true); app.go('#/inicio'); } }));
  }
  return h('div', { class: 'input-status' }, h('span', { class: 'dot sim' }), h('span', { class: 'tag-sim', text: 'SIMULACIÓN' }), h('span', { class: 'dim', text: app.input.reason || '' }));
}

export function profileCard(app) {
  const st = app.refreshStats();
  const lvl = statsLevel(st);
  const xp = st.xp || 0;
  const p = { current: xp - xpToReach(lvl), needed: xpToReach(lvl + 1) - xpToReach(lvl), fraction: progressInLevel(xp) };
  return h('div', { class: 'card accent-edge' },
    h('div', { class: 'profile' },
      h('div', { class: 'level-badge', text: String(lvl) }),
      h('div', { style: { flex: 1, minWidth: 0 } },
        h('h3', { text: `${app.settings.playerName || 'Skater'} · ${titleForLevel(lvl)}` }),
        h('div', { class: 'xp-line' }, h('span', { class: 'dim', text: `Nivel ${lvl}` }), h('span', { class: 'dim', text: `${fmtInt(p.current)} / ${fmtInt(p.needed)} XP` })),
        progressBar(p.fraction))),
    h('div', { class: 'row', style: { marginTop: '8px' } },
      h('span', { class: 'chip', text: `Récord ${fmtInt(st.bestScore)}` }),
      h('span', { class: 'chip', text: `${fmtInt(st.tricksLanded)} trucos` }),
      h('span', { class: 'chip', text: `${(st.achievements || []).length} logros` })));
}

/** Navigates to a playable route, calibrating first when real sensors are in use. */
export function startMode(app, hash) {
  if (!app.input.simulated && app.input.mode === 'sensors' && !app.calibration) app.go(`#/calibrar?next=${encodeURIComponent(hash)}`);
  else app.go(hash);
}

export function homeScreen(app) {
  const stage = h('div', { class: 'stage', 'data-testid': 'home-stage' });
  const m = (label, hash, cls = 'btn-dark', ic = null) => h('button', { class: `btn ${cls}`, onclick: () => { app.sfx.click(); app.go(hash); } }, ic ? icon(ic) : null, label);
  const el = h('section', { class: 'screen' },
    h('header', { class: 'topbar' },
      h('div', { style: { flex: 1 } }, h('div', { class: 'logo-word', style: { fontSize: 'clamp(1.8rem,5vw,2.6rem)' } }, h('span', { text: 'Skate ' }), h('span', { class: 'l2', style: { display: 'inline-block' }, text: 'Martin' }))),
      iconBtn('gear', 'Ajustes', () => app.go('#/ajustes'))),
    h('div', { class: 'content home' },
      h('div', { class: 'hero' }, stage, profileCard(app), inputStatus(app)),
      h('nav', { class: 'menu', 'aria-label': 'Menú principal' },
        h('button', { class: 'btn btn-lg', 'data-testid': 'play', onclick: () => { app.sfx.click(); app.go('#/modos'); } }, icon('play'), 'Jugar'),
        m('Desafíos', '#/desafios'),
        m('Entrenar', '#/entrenamiento'),
        m('S.K.A.T.E.', '#/skate'),
        m('Trucos', '#/trucos'),
        m('Logros', '#/logros'),
        m('Estadísticas', '#/estadisticas'),
        m('Personalizar', '#/personalizar'),
        m('Calibrar', '#/calibrar', 'btn-dark', 'phone'),
        m('Tutorial', '#/tutorial'),
        m('Ajustes', '#/ajustes', 'btn-dark', 'gear'))));
  let yaw = 0;
  let last = 0;
  return {
    el, stage, preset: 'showroom',
    frame(now) {
      const dt = last ? (now - last) / 1000 : 0;
      last = now;
      yaw += dt * 0.5;
      app.board.setPose(showroomPose(now / 1000, VIEW_POSES.side, yaw));
    },
    onInputChanged() { app.go('#/inicio'); },
  };
}

export function modesScreen(app) {
  const calibrated = app.input.simulated ? 'SIMULACIÓN: sin calibración real (se usa una calibración simulada).' : (app.calibration ? 'Calibrado ✓ — puedes recalibrar durante la partida.' : 'Antes de jugar se calibrará tu posición cómoda (1,5 s).');
  const card = (n, title, desc, hash, playable = true) => h('button', { class: 'card mode-card', 'data-mode': hash, onclick: () => { app.sfx.click(); if (playable) startMode(app, hash); else app.go(hash); } },
    h('span', { class: 'num', text: n }), h('h2', { text: title }), h('p', { class: 'dim', text: desc }));
  const el = h('section', { class: 'screen' },
    h('div', { class: 'content' },
      (() => { const t = h('header', { class: 'topbar' }, iconBtn('back', 'Volver', () => app.go('#/inicio')), h('h1', null, h('span', { class: 'slash', text: '/' }), 'Elige modo')); return t; })(),
      h('div', { class: `notice ${app.input.simulated ? '' : 'safety'}`, text: calibrated }),
      h('div', { class: 'grid' },
        card('01', 'Libre', 'Sin tiempo. Encadena trucos, sube el combo y termina cuando quieras.', '#/jugar?modo=libre'),
        card('02', 'Contrarreloj 60 s', 'Máxima puntuación en un minuto.', '#/jugar?modo=crono&s=60'),
        card('03', 'Contrarreloj 2 min', 'Más tiempo para combos largos.', '#/jugar?modo=crono&s=120'),
        card('04', 'Entrenamiento', 'Elige un truco y practícalo con telemetría por eje.', '#/entrenamiento'),
        card('05', 'S.K.A.T.E.', 'Duelo local a 2 jugadores pasándoos el móvil.', '#/skate'),
        card('06', 'Desafíos', 'Objetivos con recompensa de XP.', '#/desafios', false),
        card('07', 'Tutorial', 'Aprende los gestos básicos paso a paso.', '#/tutorial', false))));
  return { el };
}
