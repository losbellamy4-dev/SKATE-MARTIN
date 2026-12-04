// Customization catalog — port of engine/.../game/Customization.kt (same ids as Android).
// Colors are CSS hex strings. `pattern` names a procedural pattern drawn in code (no third-party art).

import { achievementById } from './achievements.js';
import { challengeById } from './challenges.js';
import { statsLevel } from './progression.js';

export const CUSTOM_CATEGORIES = Object.freeze({
  DECK_GRAPHIC: 'Gráfico',
  DECK_COLOR: 'Color de tabla',
  WHEELS: 'Ruedas',
  TRUCKS: 'Ejes',
  GRIP: 'Lija',
  ACCESSORY: 'Accesorio',
  THEME: 'Tema visual',
});

const FREE = Object.freeze({ type: 'Free' });
const LV = (level) => Object.freeze({ type: 'Level', level });
const ACH = (id) => Object.freeze({ type: 'Achievement', id });
const CH = (id) => Object.freeze({ type: 'Challenge', id });
const I = (id, category, nameEs, colors, unlock = FREE, pattern = null) => Object.freeze({ id, category, nameEs, colors, unlock, pattern });

export const CUSTOM_ITEMS = Object.freeze([
  I('gfx_stripes', 'DECK_GRAPHIC', 'Franjas', ['#0E0F12', '#F4F1EA'], FREE, 'stripes'),
  I('gfx_split', 'DECK_GRAPHIC', 'Partida', ['#0E0F12', '#FF4D5A'], FREE, 'split'),
  I('gfx_dots', 'DECK_GRAPHIC', 'Puntos', ['#0E0F12', '#3DD6FF'], LV(2), 'dots'),
  I('gfx_chevron', 'DECK_GRAPHIC', 'Chevron', ['#0E0F12', '#C6FF3D'], LV(3), 'chevron'),
  I('gfx_wave', 'DECK_GRAPHIC', 'Ola', ['#1A1C21', '#3DD6FF'], ACH('combo_3'), 'wave'),
  I('gfx_grid', 'DECK_GRAPHIC', 'Rejilla', ['#0E0F12', '#F4F1EA'], LV(5), 'grid'),
  I('gfx_sunburst', 'DECK_GRAPHIC', 'Sol', ['#FF8A3D', '#FF4D5A'], CH('score_2k'), 'sunburst'),
  I('gfx_mono', 'DECK_GRAPHIC', 'Monograma SM', ['#0E0F12', '#C6FF3D'], ACH('required_all'), 'mono'),
  I('deck_lime', 'DECK_COLOR', 'Lima ácida', ['#C6FF3D']),
  I('deck_maple', 'DECK_COLOR', 'Arce natural', ['#D9B98C']),
  I('deck_coral', 'DECK_COLOR', 'Coral', ['#FF4D5A']),
  I('deck_cyan', 'DECK_COLOR', 'Cian eléctrico', ['#3DD6FF'], LV(2)),
  I('deck_ink', 'DECK_COLOR', 'Tinta', ['#23262D'], LV(4)),
  I('deck_violet', 'DECK_COLOR', 'Violeta', ['#8B5CFF'], LV(6)),
  I('wheels_bone', 'WHEELS', 'Hueso', ['#F4F1EA']),
  I('wheels_coral', 'WHEELS', 'Coral', ['#FF4D5A']),
  I('wheels_lime', 'WHEELS', 'Lima', ['#C6FF3D'], LV(2)),
  I('wheels_cyan', 'WHEELS', 'Cian', ['#3DD6FF'], ACH('first_trick')),
  I('wheels_black', 'WHEELS', 'Negro mate', ['#1A1C21'], LV(4)),
  I('trucks_raw', 'TRUCKS', 'Aluminio', ['#B8BCC4']),
  I('trucks_black', 'TRUCKS', 'Negro', ['#2A2D33']),
  I('trucks_gold', 'TRUCKS', 'Oro', ['#E2B84A'], LV(7)),
  I('grip_black', 'GRIP', 'Negra clásica', ['#15161A'], FREE, 'plain'),
  I('grip_cut', 'GRIP', 'Cortes', ['#15161A', '#2C2F36'], LV(3), 'cuts'),
  I('grip_clear', 'GRIP', 'Transparente', ['rgba(21,22,26,0.6)'], ACH('perfect_10'), 'clear'),
  I('acc_none', 'ACCESSORY', 'Ninguno', []),
  I('acc_risers', 'ACCESSORY', 'Risers de color', ['#FF4D5A'], LV(2)),
  I('acc_sticker', 'ACCESSORY', 'Pegatina SM', ['#C6FF3D'], ACH('tricks_50')),
  I('acc_glow', 'ACCESSORY', 'Luz inferior LED', ['#3DD6FF'], LV(8)),
  I('theme_asphalt', 'THEME', 'Asfalto', ['#0E0F12', '#C6FF3D', '#F4F1EA']),
  I('theme_concrete', 'THEME', 'Hormigón', ['#E9E6DF', '#0E0F12', '#FF4D5A']),
  I('theme_neon', 'THEME', 'Neón', ['#0B0820', '#3DD6FF', '#FF4DD8'], LV(3)),
  I('theme_sunset', 'THEME', 'Atardecer', ['#1C0F14', '#FF8A3D', '#FFE3C2'], LV(5)),
]);

export const DEFAULT_LOADOUT = Object.freeze({
  DECK_GRAPHIC: 'gfx_stripes', DECK_COLOR: 'deck_lime', WHEELS: 'wheels_bone', TRUCKS: 'trucks_raw',
  GRIP: 'grip_black', ACCESSORY: 'acc_none', THEME: 'theme_asphalt',
});

export const customItem = (id) => CUSTOM_ITEMS.find((i) => i.id === id) || null;
export const itemsByCategory = (c) => CUSTOM_ITEMS.filter((i) => i.category === c);

export function isUnlocked(item, stats) {
  const u = item.unlock;
  switch (u.type) {
    case 'Free': return true;
    case 'Level': return statsLevel(stats) >= u.level;
    case 'Achievement': return (stats.achievements || []).includes(u.id);
    case 'Challenge': return (stats.challengesCompleted || []).includes(u.id);
    default: return false;
  }
}

export function describeUnlock(u) {
  switch (u.type) {
    case 'Free': return 'Disponible';
    case 'Level': return `Nivel ${u.level}`;
    case 'Achievement': return `Logro: ${(achievementById(u.id) || {}).titleEs || u.id}`;
    case 'Challenge': return `Desafío: ${(challengeById(u.id) || {}).titleEs || u.id}`;
    default: return '';
  }
}

/** Resolves a loadout (ids per category) into concrete colors/patterns for the renderer. */
export function resolveLoadout(loadout = DEFAULT_LOADOUT) {
  const get = (cat) => customItem(loadout[cat]) || customItem(DEFAULT_LOADOUT[cat]);
  return {
    graphic: get('DECK_GRAPHIC'), deckColor: get('DECK_COLOR'), wheels: get('WHEELS'), trucks: get('TRUCKS'),
    grip: get('GRIP'), accessory: get('ACCESSORY'), theme: get('THEME'),
  };
}
