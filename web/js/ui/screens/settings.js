// Ajustes y Personalización.

import { h, clear, topbar, icon } from '../dom.js';
import { CUSTOM_CATEGORIES, itemsByCategory, isUnlocked, describeUnlock } from '../../engine/customization.js';
import { showroomPose, VIEW_POSES } from '../../render/board3d.js';
import { qNormalize, qSlerp } from '../../engine/math.js';

export function settingsScreen(app) {
  const s = app.settings;
  const body = h('div', { class: 'card' });
  const row = (title, sub, control) => h('div', { class: 'setting' }, h('div', { class: 'txt' }, h('b', { text: title }), sub ? h('span', { text: sub }) : null), control);
  const sw = (key, onChange = null) => h('input', { type: 'checkbox', class: 'switch', checked: !!s[key], 'data-setting': key, onchange: (e) => { app.saveSettings({ [key]: e.target.checked }); app.sfx.click(); if (onChange) onChange(e.target.checked); } });
  const seg = (key, options) => {
    const box = h('div', { class: 'seg', role: 'group', 'data-setting': key });
    for (const [val, label] of options) {
      box.appendChild(h('button', { class: s[key] === val ? 'on' : '', text: label, onclick: () => { app.saveSettings({ [key]: val }); [...box.children].forEach((b) => b.classList.toggle('on', b.textContent === label)); app.sfx.click(); } }));
    }
    return box;
  };
  const range = (key, min, max, step, fmt) => {
    const out = h('span', { class: 'mono small', text: fmt(s[key]) });
    const r = h('input', { type: 'range', min, max, step, value: s[key], 'data-setting': key, oninput: (e) => { out.textContent = fmt(Number(e.target.value)); }, onchange: (e) => app.saveSettings({ [key]: Number(e.target.value) }) });
    return h('div', { class: 'row' }, r, out);
  };
  const name = h('input', { type: 'text', value: s.playerName || '', maxlength: 16, 'aria-label': 'Nombre', onchange: (e) => { app.saveSettings({ playerName: e.target.value.trim() || 'Skater' }); app.toast('Nombre guardado'); } });
  const sensorTxt = h('span', { text: '' });
  const refreshSensor = () => {
    const m = app.input.mode;
    sensorTxt.textContent = m === 'sensors' ? `Sensores activos (${Math.round(app.input.rateHz) || '—'} Hz)` : (m === 'sim' ? `SIMULACIÓN · ${app.input.reason}` : 'Pendiente de permiso');
  };
  refreshSensor();
  const fileIn = h('input', { type: 'file', accept: 'application/json,.json', hidden: true, onchange: async (e) => {
    const f = e.target.files && e.target.files[0];
    if (!f) return;
    try {
      app.repo.importAll(JSON.parse(await f.text()));
      app.settings = app.repo.getSettings(); app.loadout = app.repo.getLoadout(); app.refreshStats(); app.applySettings(); app.applyTheme();
      if (app._board) app._board.setLoadout(app.loadout);
      app.toast('Datos importados');
      app.go('#/ajustes');
    } catch (_) { app.toast('Archivo no válido', 'warn'); }
  } });

  body.append(
    h('h2', { text: 'Jugador' }),
    row('Nombre', 'Se usa en el perfil y en S.K.A.T.E.', h('div', { style: { width: 'min(220px,45vw)' } }, name)),
    h('div', { class: 'divider' }),
    h('h2', { text: 'Control' }),
    row('Postura', 'Regular: la punta (nose) a la izquierda. Goofy: a la derecha.', seg('stance', [['regular', 'Regular'], ['goofy', 'Goofy']])),
    row('Invertir flip', 'Cambia el sentido de kickflip / heelflip.', sw('invertFlip')),
    row('Invertir shove', 'Cambia el sentido de los shove-it.', sw('invertShove')),
    row('Sensibilidad visual', 'Cuánto imita la tabla las inclinaciones del móvil.', range('sensitivity', 0.5, 2, 0.1, (v) => `${v.toFixed(1)}×`)),
    row('Exigencia de detección', 'Umbral de ángulo de los trucos: menos = más fácil.', range('difficulty', 0.7, 1.3, 0.05, (v) => (v < 0.95 ? `Fácil ${v.toFixed(2)}` : v > 1.05 ? `Estricta ${v.toFixed(2)}` : `Normal ${v.toFixed(2)}`))),
    h('div', { class: 'divider' }),
    h('h2', { text: 'Sonido y vibración' }),
    row('Sonido', 'Efectos sintetizados en el dispositivo.', h('div', { class: 'row' }, h('button', { class: 'btn btn-ghost btn-sm', text: 'Probar', onclick: () => { app.sfx.unlock(); app.sfx.land(0.95); } }), sw('sound'))),
    row('Vibración', app.haptics.supported ? 'Al hacer pop, aterrizar y caer.' : 'Este navegador no permite vibración.', sw('haptics', (on) => { if (on) app.haptics.land(true); })),
    h('div', { class: 'divider' }),
    h('h2', { text: 'Sensores' }),
    row('Estado', null, sensorTxt),
    row('Forzar modo simulación', 'Juega con botones/teclado aunque haya sensores (no cuenta para récords).', sw('forceSimulation')),
    row('Detectar de nuevo', 'Vuelve a comprobar giroscopio y permisos.', h('button', { class: 'btn btn-dark btn-sm', text: 'Detectar', onclick: async () => { await app.input.detect(true); refreshSensor(); app.toast(app.input.mode === 'sensors' ? 'Sensores activos' : `SIMULACIÓN: ${app.input.reason}`, 'info'); } })),
    row('Calibración', app.calibration ? 'Calibrado en esta sesión.' : 'Sin calibrar todavía.', h('button', { class: 'btn btn-dark btn-sm', text: 'Calibrar', onclick: () => app.go('#/calibrar') })),
    h('div', { class: 'divider' }),
    h('h2', { text: 'Datos' }),
    row('Exportar', 'Descarga tu progreso en un archivo JSON.', h('button', { class: 'btn btn-dark btn-sm', text: 'Exportar', onclick: () => {
      const blob = new Blob([JSON.stringify(app.repo.exportAll(), null, 2)], { type: 'application/json' });
      const a = h('a', { href: URL.createObjectURL(blob), download: 'skate-martin-progreso.json' });
      document.body.appendChild(a); a.click(); setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 500);
    } })),
    row('Importar', 'Restaura un archivo exportado.', h('div', null, fileIn, h('button', { class: 'btn btn-dark btn-sm', text: 'Importar', onclick: () => fileIn.click() }))),
    row('Restablecer datos', 'Borra estadísticas, logros, desafíos, personalización y ajustes.', h('button', { class: 'btn btn-alert btn-sm', 'data-testid': 'reset', text: 'Restablecer', onclick: async () => {
      if (!(await app.confirm('¿Restablecer todo?', 'Se borrará todo tu progreso guardado en este navegador. No se puede deshacer.', { ok: 'Borrar todo', danger: true }))) return;
      app.repo.reset();
      app.settings = app.repo.getSettings(); app.loadout = app.repo.getLoadout(); app.refreshStats(); app.applySettings(); app.applyTheme(); app.calibration = null;
      if (app._board) { app._board.setLoadout(app.loadout); app._board.setStance(app.settings.stance); }
      app.toast('Datos restablecidos');
      app.go('#/ajustes');
    } })),
    h('div', { class: 'divider' }),
    h('div', { class: 'row' }, h('button', { class: 'btn btn-ghost btn-sm', text: 'Ver tutorial', onclick: () => app.go('#/tutorial') })),
    h('p', { class: 'footer-note', text: 'SKATE MARTIN · juego original. Gráficos procedurales, sonidos sintetizados y ninguna conexión a internet durante el juego. Three.js r170 (MIT) incluido localmente.' }));
  const el = h('section', { class: 'screen' }, h('div', { class: 'content' }, topbar(app, 'Ajustes'), body));
  return { el, onInputChanged: refreshSensor };
}

const CATEGORY_VIEW = { DECK_GRAPHIC: 'bottom', DECK_COLOR: 'bottom', WHEELS: 'side', TRUCKS: 'side', GRIP: 'top', ACCESSORY: 'side', THEME: 'side' };

export function customizeScreen(app) {
  const stats = app.refreshStats();
  let cat = 'DECK_GRAPHIC';
  let view = CATEGORY_VIEW[cat];
  let yaw = 0.4;
  let current = VIEW_POSES[view];
  let dragging = null;
  const stage = h('div', { class: 'stage custom-stage', 'data-testid': 'custom-stage' });
  const tabs = h('div', { class: 'tabs', role: 'tablist' });
  const grid = h('div', { class: 'swatches', 'data-testid': 'swatches' });
  const viewBtns = h('div', { class: 'seg' });

  const setView = (v) => { view = v; [...viewBtns.children].forEach((b) => b.classList.toggle('on', b.dataset.view === v)); };
  for (const [v, label] of [['top', 'Lija'], ['bottom', 'Gráfico'], ['side', 'Lateral']]) viewBtns.appendChild(h('button', { 'data-view': v, text: label, onclick: () => setView(v) }));

  const renderGrid = () => {
    clear(grid);
    for (const item of itemsByCategory(cat)) {
      const unlocked = isUnlocked(item, stats);
      const on = app.loadout[cat] === item.id;
      const colors = item.colors.length ? item.colors : ['transparent'];
      grid.appendChild(h('button', { class: `swatch ${on ? 'on' : ''} ${unlocked ? '' : 'locked'}`, 'data-item': item.id, 'aria-pressed': on ? 'true' : 'false', onclick: () => {
        if (!unlocked) { app.toast(`Bloqueado · ${describeUnlock(item.unlock)}`, 'warn'); app.sfx.bail(); return; }
        app.saveLoadout({ [cat]: item.id });
        app.sfx.click();
        renderGrid();
      } },
      h('div', { class: 'sw' }, colors.map((c) => h('span', { style: { background: c } }))),
      h('span', { class: 'nm', text: item.nameEs }),
      unlocked ? (on ? h('span', { class: 'small accent', text: 'Equipado' }) : h('span', { class: 'small dim', text: 'Disponible' }))
        : h('span', { class: 'badge-lock' }, icon('lock'), ` ${describeUnlock(item.unlock)}`)));
    }
  };
  const renderTabs = () => {
    clear(tabs);
    for (const [id, label] of Object.entries(CUSTOM_CATEGORIES)) {
      tabs.appendChild(h('button', { class: `tab ${id === cat ? 'on' : ''}`, role: 'tab', 'data-cat': id, text: label, onclick: () => { cat = id; setView(CATEGORY_VIEW[id]); renderTabs(); renderGrid(); } }));
    }
  };
  stage.addEventListener('pointerdown', (e) => { dragging = { x: e.clientX, yaw }; stage.setPointerCapture(e.pointerId); });
  stage.addEventListener('pointermove', (e) => { if (dragging) yaw = dragging.yaw + (e.clientX - dragging.x) / 120; });
  stage.addEventListener('pointerup', () => { dragging = null; });
  renderTabs();
  renderGrid();
  setView(view);
  const el = h('section', { class: 'screen' }, h('div', { class: 'content' },
    topbar(app, 'Personalizar'),
    h('div', { class: 'split' },
      h('div', { class: 'stack sticky' }, stage, h('div', { class: 'row between' }, viewBtns, h('span', { class: 'small dim', text: 'Arrastra para girar' }))),
      h('div', { class: 'stack' }, tabs, grid, h('p', { class: 'small dim', text: 'Desbloquea más piezas subiendo de nivel, consiguiendo logros y superando desafíos.' })))));
  let last = 0;
  return {
    el, stage, preset: 'showroom',
    frame(now) {
      const dt = last ? Math.min((now - last) / 1000, 0.1) : 0;
      last = now;
      if (!dragging) {
        if (view === 'side') yaw += dt * 0.25; // side view: slow turntable
        else {
          // Grip / graphic views: gentle sway (and spring back after a drag) so the artwork keeps facing the camera.
          yaw = Math.atan2(Math.sin(yaw), Math.cos(yaw));
          const target = 0.4 + Math.sin(now / 1000 * 0.7) * 0.3;
          yaw += (target - yaw) * Math.min(1, dt * 2.5);
        }
      }
      current = qSlerp(current, VIEW_POSES[view], Math.min(1, dt * 5));
      app.board.setPose(showroomPose(now / 1000, qNormalize(current), yaw));
    },
  };
}

