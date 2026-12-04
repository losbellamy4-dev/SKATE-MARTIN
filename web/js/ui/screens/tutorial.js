// Tutorial paso a paso: postura, seguridad, ollie, flips, shove-it, aterrizaje/combos y calibración.

import { h, clear, topbar } from '../dom.js';
import { BoardAnimator } from '../../engine/animator.js';
import { showroomPose, VIEW_POSES } from '../../render/board3d.js';
import { startMode } from './menu.js';
import { SAFETY_NOTE } from './calibration.js';

const PHONE = (cls) => `<svg viewBox="0 0 200 140" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
  <g class="wrist ${cls}"><rect x="40" y="48" width="120" height="58" rx="10" fill="#23262D" stroke="#C6FF3D" stroke-width="4"/>
  <rect x="52" y="58" width="96" height="38" rx="3" fill="#0E0F12"/><path d="M62 82 Q60 72 70 74 L80 78 H120 L130 74 Q140 72 138 82 Q136 86 128 86 H72 Q64 86 62 82Z" fill="#C6FF3D"/>
  <circle cx="84" cy="90" r="3" fill="#F4F1EA"/><circle cx="116" cy="90" r="3" fill="#F4F1EA"/></g>
  <path d="M60 128 Q100 112 140 128" fill="none" stroke="#8A8F98" stroke-width="3" stroke-dasharray="6 6"/></svg>`;

const svg = (markup) => { const t = document.createElement('template'); t.innerHTML = markup.trim(); return t.content.firstChild; }; // trusted constants

export function tutorialScreen(app) {
  const animator = new BoardAnimator(app.settings.stance);
  const stage = h('div', { class: 'stage tut-illu', 'data-testid': 'tut-stage' });
  const illu = h('div', { class: 'tut-illu' });
  const text = h('div', { class: 'stack' });
  const dots = h('div', { class: 'steps' });
  let i = 0;
  let nextDemo = 0;
  const finish = (hash) => { app.saveSettings({ tutorialSeen: true }); if (/^#\/(inicio|tutorial|calibrar)/.test(hash)) app.go(hash); else startMode(app, hash); };
  const stanceSeg = () => {
    const box = h('div', { class: 'seg' });
    for (const [v, l] of [['regular', 'Regular'], ['goofy', 'Goofy']]) box.appendChild(h('button', { class: app.settings.stance === v ? 'on' : '', text: l, onclick: () => { app.saveSettings({ stance: v }); animator.stance = v; [...box.children].forEach((b) => b.classList.toggle('on', b.textContent === l)); } }));
    return box;
  };
  const slides = [
    { title: 'Tu móvil es la tabla', demo: null, wrist: '', body: () => [
      h('p', { text: 'Sujeta el móvil en horizontal, con la pantalla hacia arriba, como si llevaras un skate en la mano. La pantalla es la lija; la parte de abajo, el gráfico.' }),
      h('p', { text: 'Elige tu postura: Regular (punta a la izquierda) o Goofy (punta a la derecha).' }), stanceSeg()] },
    { title: 'Seguridad primero', demo: null, wrist: '', body: () => [
      h('div', { class: 'notice safety', 'data-testid': 'tut-safety' }, h('b', { text: SAFETY_NOTE })),
      h('p', { text: 'Todos los trucos son giros cortos de muñeca que empiezan y terminan en tu posición cómoda. El móvil nunca sale de tu mano.' }),
      h('p', { class: 'dim', text: 'Si el móvil detecta que se ha soltado, el truco se anula: «¡No sueltes el móvil! Truco anulado».' })] },
    { title: 'Ollie', demo: 'OLLIE', wrist: '', body: () => [
      h('p', { text: 'Golpe corto de muñeca levantando la punta 25–40° y vuelta a plano. Es el «pop» de casi todos los trucos.' }),
      h('p', { class: 'dim', text: 'Nollie: lo mismo bajando la punta.' })] },
    { title: 'Flips', demo: 'KICKFLIP', wrist: 'flip', body: () => [
      h('p', { text: 'Gira el móvil sobre su eje largo (como girar una llave) y vuelve: hacia un lado es Kickflip, hacia el otro Heelflip.' }),
      h('p', { class: 'dim', text: 'Con un giro más amplio (casi media vuelta de muñeca) llegas al doble flip.' })] },
    { title: 'Shove-it', demo: 'SHUVIT', wrist: 'spin', body: () => [
      h('p', { text: 'Gira el móvil en plano, como un volante pequeño, y vuelve: la tabla rota 180° bajo tus pies.' }),
      h('p', { class: 'dim', text: 'Combínalo con un flip para Varial, Hardflip, 360 Flip o Laser Flip (ver Índice de trucos).' })] },
    { title: 'Aterriza y encadena', demo: 'VARIAL_KICKFLIP', wrist: '', body: () => [
      h('p', { text: 'Para aterrizar, vuelve a la posición neutra y quédate quieto casi medio segundo antes del siguiente truco (si empiezas antes, se ignora). Cuanto más limpio, mejor calidad: Sucio, Limpio, Fluido o Perfecto.' }),
      h('p', { text: 'Encadena trucos en menos de 2,5 s para subir el multiplicador de combo. Repetir el mismo truco puntúa menos.' }),
      h('p', { class: 'dim', text: 'Las sacudidas y los movimientos involuntarios se ignoran; un truco dudoso o un aterrizaje fallido es una caída (−100).' })] },
    { title: '¡A calibrar!', demo: null, wrist: '', body: () => [
      h('p', { text: 'Antes de jugar capturamos tu posición cómoda (1,5 s quieto). Puedes recalibrar en cualquier momento desde la partida.' }),
      app.input.simulated ? h('div', { class: 'notice' }, h('span', { class: 'tag-sim', text: 'SIMULACIÓN' }), ` ${app.input.reason} Practica con los botones o el teclado.`) : null,
      h('div', { class: 'row' },
        h('button', { class: 'btn', 'data-testid': 'tut-calibrate', text: 'Calibrar ahora', onclick: () => finish('#/calibrar?next=' + encodeURIComponent('#/entrenamiento?truco=OLLIE')) }),
        h('button', { class: 'btn btn-dark', text: 'Practicar Ollie', onclick: () => finish('#/entrenamiento?truco=OLLIE') }),
        h('button', { class: 'btn btn-ghost', text: 'Ir al inicio', onclick: () => finish('#/inicio') }))] },
  ];
  slides.forEach(() => dots.appendChild(h('i')));
  const prev = h('button', { class: 'btn btn-ghost', text: 'Anterior', onclick: () => show(i - 1) });
  const next = h('button', { class: 'btn', 'data-testid': 'tut-next', text: 'Siguiente', onclick: () => show(i + 1) });
  const show = (n) => {
    i = Math.max(0, Math.min(slides.length - 1, n));
    const sl = slides[i];
    [...dots.children].forEach((d, k) => d.classList.toggle('on', k <= i));
    clear(text).append(h('div', { class: 'small dim', text: `Paso ${i + 1} de ${slides.length}` }), h('h2', { text: sl.title }), ...sl.body());
    clear(illu).append(svg(PHONE(sl.wrist)));
    prev.disabled = i === 0;
    next.hidden = i === slides.length - 1;
    nextDemo = 0;
    app.sfx.click();
  };
  const el = h('section', { class: 'screen' }, h('div', { class: 'content' },
    topbar(app, 'Tutorial', { right: h('button', { class: 'btn btn-ghost btn-sm', text: 'Saltar', onclick: () => finish('#/inicio') }) }),
    dots,
    h('div', { class: 'tut' },
      h('div', { class: 'stack' }, stage, illu),
      h('div', { class: 'card' }, text, h('div', { class: 'row between', style: { marginTop: '12px' } }, prev, next)))));
  show(0);
  return {
    el, stage, preset: 'demo',
    frame(now) {
      const sl = slides[i];
      if (sl.demo) {
        if (now >= nextDemo) { animator.playDemo(sl.demo, now); nextDemo = now + 2300; }
        app.board.setPose(animator.update(now, null));
      } else {
        app.board.setPose(showroomPose(now / 1000, i === 0 ? VIEW_POSES.top : VIEW_POSES.side, Math.sin(now / 1600) * 0.4));
      }
    },
    onKey(e) { if (e.key === 'ArrowRight') show(i + 1); if (e.key === 'ArrowLeft') show(i - 1); },
  };
}
