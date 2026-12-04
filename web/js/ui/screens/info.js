// Estadísticas, Índice de trucos (con demo 3D animada), Logros y Desafíos.

import { h, clear, topbar, fmtInt, fmtPct, fmtDuration, progressBar, difficultyPips, icon } from '../dom.js';
import { TRICKS, TRICK_BY_ID } from '../../engine/tricks.js';
import { ACHIEVEMENTS } from '../../engine/achievements.js';
import { CHALLENGES } from '../../engine/challenges.js';
import { BoardAnimator } from '../../engine/animator.js';
import { statsLevel, statsAccuracy, distinctTricks, titleForLevel } from '../../engine/progression.js';
import { startMode } from './menu.js';

const tile = (k, v, testid = null) => h('div', { class: 'tile', 'data-testid': testid }, h('div', { class: 'k', text: k }), h('div', { class: 'v', text: v }));

export function statsScreen(app) {
  const s = app.refreshStats();
  const lvl = statsLevel(s);
  const max = Math.max(1, ...TRICKS.map((t) => s.trickCounts[t.id] || 0));
  const hist = app.repo.getHistory().slice(0, 12);
  const el = h('section', { class: 'screen' }, h('div', { class: 'content stack' },
    topbar(app, 'Estadísticas'),
    h('div', { class: 'grid tight' },
      tile('Nivel', `${lvl} · ${titleForLevel(lvl)}`),
      tile('XP total', fmtInt(s.xp)),
      tile('Récord', fmtInt(s.bestScore), 'stat-best'),
      tile('Mejor combo', `${s.bestComboTricks} · ${fmtInt(s.bestComboPoints)}`),
      tile('Mejor truco', `${fmtInt(s.bestTrickPoints)} pts`),
      tile('Trucos aterrizados', fmtInt(s.tricksLanded)),
      tile('Intentos', fmtInt(s.attempts)),
      tile('Caídas', fmtInt(s.bails)),
      tile('Precisión', fmtPct(statsAccuracy(s))),
      tile('Perfectos', fmtInt(s.perfectCount)),
      tile('Trucos distintos', `${distinctTricks(s)} / ${TRICKS.length}`),
      tile('Sesiones', `${fmtInt(s.sessions)} (${fmtInt(s.simulatedSessions || 0)} sim.)`),
      tile('Tiempo de juego', fmtDuration(s.playTimeMs)),
      tile('Desafíos', `${(s.challengesCompleted || []).length} / ${CHALLENGES.length}`),
      tile('Logros', `${(s.achievements || []).length} / ${ACHIEVEMENTS.length}`),
      tile('S.K.A.T.E.', fmtInt(s.skateGames)),
      tile('Entrenamiento', `${fmtInt(s.trainingHits || 0)} / ${fmtInt(s.trainingAttempts || 0)}`),
      tile('Calibraciones', fmtInt(s.calibrations))),
    h('p', { class: 'small dim', text: 'Las sesiones simuladas solo suman tiempo, número de sesiones y el 25 % de la XP: nunca cuentan como trucos, récords, logros ni desafíos.' }),
    h('div', { class: 'card' }, h('h3', { text: 'Trucos aterrizados' }),
      TRICKS.map((t) => { const n = s.trickCounts[t.id] || 0; return h('div', { class: 'axis' }, h('span', { class: 'lbl', text: t.name }), progressBar(n / max), h('span', { class: 'val', text: fmtInt(n) })); })),
    h('div', { class: 'card' }, h('h3', { text: 'Últimas sesiones' }),
      hist.length ? hist.map((x) => h('div', { class: 'row between', style: { padding: '6px 0', borderBottom: '1px solid var(--line)' } },
        h('span', { class: 'small', text: `${new Date(x.at).toLocaleDateString('es-ES')} · ${x.modeLabel || x.mode}` }),
        h('span', null, h('b', { text: fmtInt(x.score) }), ' ', h('span', { class: 'dim small', text: `${x.tricksLanded} trucos · +${x.xp} XP` }), x.simulated ? h('span', { class: 'tag-sim', style: { marginLeft: '6px' }, text: 'SIM' }) : null)))
        : h('p', { class: 'dim', text: 'Juega una sesión para ver tu historial.' }))));
  return { el };
}

export function tricksScreen(app, params) {
  const stats = app.refreshStats();
  let sel = TRICK_BY_ID[params.id] ? params.id : 'OLLIE';
  const stage = h('div', { class: 'stage demo-stage', 'data-testid': 'trick-stage' });
  const detail = h('div', { class: 'stack' });
  const list = h('div', { class: 'list', 'data-testid': 'trick-list' });
  const animator = new BoardAnimator(app.settings.stance);
  let nextDemo = 0;

  const renderDetail = () => {
    const t = TRICK_BY_ID[sel];
    const parts = [];
    if (t.flips) parts.push(`${Math.abs(t.flips) === 2 ? 'doble giro' : 'giro'} de flip ${t.flips > 0 ? '(kickflip)' : '(heelflip)'}`);
    if (t.shoveDeg) parts.push(`${Math.abs(t.shoveDeg)}° de shove ${t.shoveDeg > 0 ? 'backside' : 'frontside'}`);
    if (t.pitchDeg) parts.push(`${Math.abs(t.pitchDeg)}° de pitch`);
    clear(detail).append(
      h('div', { class: 'row between' }, h('h2', { text: t.name }), difficultyPips(t.difficulty)),
      h('div', { class: 'row' },
        h('span', { class: 'chip', text: `${t.base} pts` }),
        t.required ? h('span', { class: 'chip on', text: 'Básico' }) : null,
        h('span', { class: 'chip', text: `Aterrizado ×${stats.trickCounts[t.id] || 0}` }),
        app.input.simulated ? h('span', { class: 'chip info', text: `Tecla ${t.key}` }) : null),
      h('div', { class: 'card info-edge' }, h('h3', { text: 'Gesto' }), h('p', { 'data-testid': 'trick-gesture', text: t.gestureEs })),
      h('p', { text: t.descriptionEs }),
      h('p', { class: 'small dim', text: `La tabla hace: ${parts.length ? parts.join(' + ') : 'salto sin giro'}. Vuelve siempre a la posición neutra para aterrizar.` }),
      h('div', { class: 'row' },
        h('button', { class: 'btn btn-dark', text: 'Ver demo', onclick: () => { nextDemo = 0; } }),
        h('button', { class: 'btn', text: 'Entrenar este truco', onclick: () => startMode(app, `#/entrenamiento?truco=${t.id}`) })));
    [...list.children].forEach((b) => b.classList.toggle('active', b.dataset.trick === sel));
  };

  for (const t of TRICKS) {
    list.appendChild(h('button', { class: 'list-item', 'data-trick': t.id, onclick: () => { sel = t.id; nextDemo = 0; renderDetail(); app.sfx.click(); } },
      h('div', { class: 'grow' }, h('b', { text: t.name }), h('div', { class: 'small dim', text: t.descriptionEs })),
      difficultyPips(t.difficulty),
      h('span', { class: 'small mono', text: `${t.base}` })));
  }
  renderDetail();
  const el = h('section', { class: 'screen' }, h('div', { class: 'content' },
    topbar(app, 'Índice de trucos'),
    h('div', { class: 'split' }, h('div', { class: 'stack sticky' }, stage, detail), list)));
  return {
    el, stage, preset: 'demo',
    frame(now) {
      if (now >= nextDemo) { animator.playDemo(sel, now); nextDemo = now + 2300; }
      app.board.setPose(animator.update(now, null));
    },
  };
}

export function achievementsScreen(app) {
  const s = app.refreshStats();
  const dates = app.repo.getAchievementDates();
  const have = new Set(s.achievements || []);
  const el = h('section', { class: 'screen' }, h('div', { class: 'content stack' },
    topbar(app, 'Logros'),
    h('div', { class: 'row between' }, h('h2', { text: `${have.size} / ${ACHIEVEMENTS.length} desbloqueados` })),
    progressBar(have.size / ACHIEVEMENTS.length),
    h('div', { class: 'grid' }, ACHIEVEMENTS.map((a) => {
      const done = have.has(a.id);
      const p = done ? 1 : a.progress(s);
      return h('div', { class: `card ach ${done ? 'done' : ''}`, 'data-ach': a.id },
        h('div', { class: 'ach-ico' }, done ? icon('check') : `${Math.floor(p * 100)}`),
        h('div', { style: { flex: 1, minWidth: 0 } },
          h('b', { text: a.titleEs }),
          h('div', { class: 'small dim', text: a.descriptionEs }),
          done && dates[a.id] ? h('div', { class: 'small accent', text: `Desbloqueado el ${new Date(dates[a.id]).toLocaleDateString('es-ES')}` }) : progressBar(p)));
    })),
    h('p', { class: 'small dim', text: 'Los logros solo se consiguen con sensores reales: las sesiones simuladas no cuentan.' })));
  return { el };
}

export function challengesScreen(app) {
  const s = app.refreshStats();
  const done = new Set(s.challengesCompleted || []);
  const tiers = [1, 2, 3, 4];
  const goalText = (c) => (c.goal.type === 'BeatPersonalBest' ? `Objetivo: ${fmtInt(s.bestScore > 0 ? s.bestScore + 1 : 1000)} pts` : '');
  const el = h('section', { class: 'screen' }, h('div', { class: 'content stack' },
    topbar(app, 'Desafíos'),
    h('div', { class: 'row between' }, h('h2', { text: `${done.size} / ${CHALLENGES.length} completados` }), h('span', { class: 'dim', text: `${fmtInt(CHALLENGES.filter((c) => done.has(c.id)).reduce((a, c) => a + c.rewardXp, 0))} XP ganada` })),
    progressBar(done.size / CHALLENGES.length),
    app.input.simulated ? h('div', { class: 'notice', text: 'Modo SIMULACIÓN: puedes jugar los desafíos, pero solo se guardan como completados con sensores reales.' }) : null,
    tiers.map((tier) => h('div', { class: 'stack' },
      h('h3', { class: 'dim', text: `Nivel ${tier}` }),
      h('div', { class: 'grid' }, CHALLENGES.filter((c) => c.tier === tier).map((c) => h('div', { class: `card ${done.has(c.id) ? 'accent-edge' : ''}`, 'data-challenge': c.id },
        h('div', { class: 'row between' }, h('h3', { text: c.titleEs }), done.has(c.id) ? h('span', { class: 'chip on' }, icon('check'), 'Hecho') : h('span', { class: 'chip', text: `+${c.rewardXp} XP` })),
        h('p', { class: 'dim', text: c.descriptionEs }),
        h('div', { class: 'row between' },
          h('span', { class: 'small', text: [c.timeLimitSec ? `⏱ ${c.timeLimitSec} s` : 'Sin límite de tiempo', goalText(c)].filter(Boolean).join(' · ') }),
          h('button', { class: 'btn btn-sm', text: done.has(c.id) ? 'Repetir' : 'Jugar', onclick: () => startMode(app, `#/jugar?modo=reto&id=${c.id}`) })))))))));
  return { el };
}
