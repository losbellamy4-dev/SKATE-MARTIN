// Local persistence repository (localStorage by default; storage is injectable for tests).
// All data is plain JSON with a schema version and updatedAt so it can be synced online later:
// exportAll() / importAll() give a single document per player.

import { emptyProfileStats } from '../engine/progression.js';
import { DEFAULT_LOADOUT } from '../engine/customization.js';

export const SCHEMA_VERSION = 1;
const PREFIX = 'skatemartin.v1.';
const MAX_HISTORY = 60;

export const DEFAULT_SETTINGS = Object.freeze({
  stance: 'regular',
  invertFlip: false,
  invertShove: false,
  sensitivity: 1,
  difficulty: 1,
  haptics: true,
  sound: true,
  forceSimulation: false,
  playerName: 'Skater',
  tutorialSeen: false,
});

export function createMemoryStorage() {
  const m = new Map();
  return {
    getItem: (k) => (m.has(k) ? m.get(k) : null),
    setItem: (k, v) => { m.set(k, String(v)); },
    removeItem: (k) => { m.delete(k); },
    key: (i) => [...m.keys()][i] ?? null,
    get length() { return m.size; },
  };
}

function safeStorage() {
  try {
    if (typeof localStorage !== 'undefined') {
      const k = PREFIX + '__probe';
      localStorage.setItem(k, '1');
      localStorage.removeItem(k);
      return localStorage;
    }
  } catch (_) { /* private mode / disabled */ }
  return createMemoryStorage();
}

export class Repository {
  constructor(storage = safeStorage()) {
    this.storage = storage;
    this.listeners = new Set();
  }

  _read(key, fallback) {
    try {
      const raw = this.storage.getItem(PREFIX + key);
      if (raw == null) return fallback;
      const doc = JSON.parse(raw);
      return doc && typeof doc === 'object' && 'data' in doc ? doc.data : fallback;
    } catch (_) {
      return fallback;
    }
  }

  _write(key, data) {
    const doc = { v: SCHEMA_VERSION, updatedAt: Date.now(), data };
    try { this.storage.setItem(PREFIX + key, JSON.stringify(doc)); } catch (_) { /* quota */ }
    for (const fn of this.listeners) fn(key, data);
    return data;
  }

  onChange(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }

  getStats() { return { ...emptyProfileStats(), ...this._read('stats', {}) }; }
  saveStats(stats) { return this._write('stats', stats); }

  getSettings() { return { ...DEFAULT_SETTINGS, ...this._read('settings', {}) }; }
  saveSettings(s) { return this._write('settings', { ...this.getSettings(), ...s }); }

  getLoadout() { return { ...DEFAULT_LOADOUT, ...this._read('loadout', {}) }; }
  saveLoadout(l) { return this._write('loadout', { ...this.getLoadout(), ...l }); }

  getHistory() { return this._read('history', []); }
  addSession(entry) {
    const h = [{ ...entry, at: entry.at || Date.now() }, ...this.getHistory()].slice(0, MAX_HISTORY);
    return this._write('history', h);
  }

  getAchievementDates() { return this._read('achievementDates', {}); }
  markAchievements(ids) {
    const d = this.getAchievementDates();
    for (const id of ids) if (!d[id]) d[id] = Date.now();
    return this._write('achievementDates', d);
  }

  exportAll() {
    return {
      v: SCHEMA_VERSION, exportedAt: Date.now(),
      stats: this.getStats(), settings: this.getSettings(), loadout: this.getLoadout(),
      history: this.getHistory(), achievementDates: this.getAchievementDates(),
    };
  }

  importAll(doc) {
    if (!doc || doc.v !== SCHEMA_VERSION) throw new Error('Formato de datos no compatible');
    if (doc.stats) this.saveStats(doc.stats);
    if (doc.settings) this.saveSettings(doc.settings);
    if (doc.loadout) this.saveLoadout(doc.loadout);
    if (doc.history) this._write('history', doc.history);
    if (doc.achievementDates) this._write('achievementDates', doc.achievementDates);
  }

  reset() {
    for (const k of ['stats', 'settings', 'loadout', 'history', 'achievementDates']) {
      try { this.storage.removeItem(PREFIX + k); } catch (_) { /* ignore */ }
    }
    for (const fn of this.listeners) fn('*', null);
  }
}
