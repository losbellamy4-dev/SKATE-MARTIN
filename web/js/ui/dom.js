// Tiny DOM toolkit: h() element builder (text is always set via textContent → no HTML injection),
// trusted inline SVG icons, number/time formatting in Spanish.

export function h(tag, props = null, ...children) {
  const el = document.createElement(tag);
  if (props) {
    for (const [k, v] of Object.entries(props)) {
      if (v === null || v === undefined || v === false) continue;
      if (k === 'class') el.className = v;
      else if (k === 'text') el.textContent = v;
      else if (k === 'style' && typeof v === 'object') Object.assign(el.style, v);
      else if (k === 'dataset') Object.assign(el.dataset, v);
      else if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2).toLowerCase(), v);
      else if (k === 'checked' || k === 'value' || k === 'disabled' || k === 'hidden') el[k] = v;
      else el.setAttribute(k, v === true ? '' : String(v));
    }
  }
  append(el, children);
  return el;
}

export function append(el, children) {
  for (const c of children.flat(Infinity)) {
    if (c === null || c === undefined || c === false) continue;
    el.appendChild(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return el;
}

export function clear(el) { while (el.firstChild) el.removeChild(el.firstChild); return el; }

const ICONS = {
  back: '<path d="M15 4 7 12l8 8" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="square"/>',
  pause: '<path d="M7 5h3.5v14H7zM13.5 5H17v14h-3.5z" fill="currentColor"/>',
  play: '<path d="M7 4.5 19 12 7 19.5z" fill="currentColor"/>',
  target: '<circle cx="12" cy="12" r="8" fill="none" stroke="currentColor" stroke-width="2.2"/><circle cx="12" cy="12" r="3" fill="currentColor"/>',
  gear: '<path d="M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7Zm8 3.5-2.1-.6-.5-1.3 1-1.9-1.6-1.6-1.9 1-1.3-.5L13 4.4h-2l-.6 2.1-1.3.5-1.9-1-1.6 1.6 1 1.9-.5 1.3-2.1.6v2l2.1.6.5 1.3-1 1.9 1.6 1.6 1.9-1 1.3.5.6 2.1h2l.6-2.1 1.3-.5 1.9 1 1.6-1.6-1-1.9.5-1.3 2.1-.6z" fill="currentColor"/>',
  recal: '<path d="M4 12a8 8 0 0 1 14-5.3M20 12a8 8 0 0 1-14 5.3" fill="none" stroke="currentColor" stroke-width="2.4"/><path d="M18 3v4h-4M6 21v-4h4" fill="none" stroke="currentColor" stroke-width="2.4"/>',
  stop: '<rect x="6" y="6" width="12" height="12" fill="currentColor"/>',
  lock: '<rect x="5" y="10.5" width="14" height="10" fill="currentColor"/><path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" fill="none" stroke="currentColor" stroke-width="2.4"/>',
  check: '<path d="m4.5 12.5 5 5 10-11" fill="none" stroke="currentColor" stroke-width="3"/>',
  sound: '<path d="M4 9h4l5-4v14l-5-4H4z" fill="currentColor"/><path d="M16 8.5a5 5 0 0 1 0 7" fill="none" stroke="currentColor" stroke-width="2.2"/>',
  phone: '<rect x="7" y="2.5" width="10" height="19" rx="2" fill="none" stroke="currentColor" stroke-width="2.2"/><path d="M10.5 18.5h3" stroke="currentColor" stroke-width="2"/>',
  board: '<path d="M2.5 13.5c0-1.5 1-2 2.5-2h14c1.5 0 2.5.5 2.5 2" fill="none" stroke="currentColor" stroke-width="2.4"/><circle cx="7" cy="17" r="2" fill="currentColor"/><circle cx="17" cy="17" r="2" fill="currentColor"/>',
};

export function icon(name) {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  s.setAttribute('viewBox', '0 0 24 24');
  s.setAttribute('aria-hidden', 'true');
  s.innerHTML = ICONS[name] || ''; // trusted constant markup only
  return s;
}

export function iconBtn(name, label, onClick, extraClass = '') {
  return h('button', { class: `icon-btn ${extraClass}`, 'aria-label': label, title: label, onclick: onClick }, icon(name));
}

/** "2000" → "2.000" (Spanish grouping, also for 4-digit numbers). */
export function fmtInt(n) {
  const v = Math.round(Number(n) || 0);
  const neg = v < 0;
  const s = String(Math.abs(v)).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return neg ? `−${s}` : s;
}

export function fmtTime(ms) {
  const t = Math.max(0, Math.ceil(ms / 1000));
  return `${Math.floor(t / 60)}:${String(t % 60).padStart(2, '0')}`;
}

export function fmtDuration(ms) {
  const m = Math.floor(ms / 60000);
  if (m >= 60) return `${Math.floor(m / 60)} h ${m % 60} min`;
  if (m >= 1) return `${m} min`;
  return `${Math.round(ms / 1000)} s`;
}

export const fmtPct = (x) => `${Math.round((x || 0) * 100)} %`;

export function progressBar(fraction, cls = '') {
  return h('div', { class: `progress ${cls}` }, h('i', { style: { width: `${Math.round(Math.min(Math.max(fraction, 0), 1) * 100)}%` } }));
}

export function topbar(app, title, { back = null, right = null, onBack = null } = {}) {
  const target = back || app.backTarget(); // default: the screen this one was opened from (modes or home)
  return h('header', { class: 'topbar' },
    iconBtn('back', 'Volver', () => (onBack ? onBack() : app.go(target))),
    h('h1', null, h('span', { class: 'slash', text: '/' }), title),
    right);
}

export function difficultyPips(level, max = 5) {
  return h('span', { class: 'trick-diff', title: `Dificultad ${level}/${max}` }, Array.from({ length: max }, (_, i) => h('i', { class: i < level ? 'on' : '' })));
}
