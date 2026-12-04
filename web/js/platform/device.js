// Haptics (navigator.vibrate), Screen Wake Lock, fullscreen + landscape lock helpers.

export class Haptics {
  constructor() { this.enabled = true; }
  get supported() { return typeof navigator !== 'undefined' && typeof navigator.vibrate === 'function'; }
  _v(p) { if (this.enabled && this.supported) { try { navigator.vibrate(p); } catch (_) { /* ignore */ } } }
  pop() { this._v(12); }
  land(perfect) { this._v(perfect ? [18, 40, 18] : 22); }
  bail() { this._v([45, 35, 45]); }
  alert() { this._v([120, 60, 120]); }
  tap() { this._v(6); }
}

export class WakeLock {
  constructor() { this.sentinel = null; this.wanted = false; this._onVis = () => { if (this.wanted && document.visibilityState === 'visible') this._acquire(); }; }
  get supported() { return typeof navigator !== 'undefined' && 'wakeLock' in navigator; }
  async request() {
    this.wanted = true;
    document.addEventListener('visibilitychange', this._onVis);
    await this._acquire();
  }
  async _acquire() {
    if (!this.supported || this.sentinel) return;
    try {
      this.sentinel = await navigator.wakeLock.request('screen');
      this.sentinel.addEventListener('release', () => { this.sentinel = null; });
    } catch (_) { this.sentinel = null; }
  }
  async release() {
    this.wanted = false;
    document.removeEventListener('visibilitychange', this._onVis);
    if (this.sentinel) { try { await this.sentinel.release(); } catch (_) { /* ignore */ } }
    this.sentinel = null;
  }
}

export async function enterFullscreenLandscape() {
  const el = document.documentElement;
  try {
    if (!document.fullscreenElement && el.requestFullscreen) await el.requestFullscreen({ navigationUI: 'hide' });
  } catch (_) { /* not allowed */ }
  try {
    if (screen.orientation && screen.orientation.lock) await screen.orientation.lock('landscape');
  } catch (_) { /* not supported (iOS / desktop) */ }
}

export async function exitFullscreen() {
  try { if (screen.orientation && screen.orientation.unlock) screen.orientation.unlock(); } catch (_) { /* ignore */ }
  try { if (document.fullscreenElement && document.exitFullscreen) await document.exitFullscreen(); } catch (_) { /* ignore */ }
}

/**
 * Coarse "system · browser" text stored in sensor traces (docs/TRACES.md). Never the full user agent:
 * no model, version or anything that could identify a person.
 */
export function browserSummary(ua = (typeof navigator !== 'undefined' && navigator.userAgent) || '', touchPoints = (typeof navigator !== 'undefined' && navigator.maxTouchPoints) || 0) {
  const os = /Android/i.test(ua) ? 'Android'
    : /iPhone|iPad|iPod/i.test(ua) || (/Macintosh/i.test(ua) && touchPoints > 1) ? 'iOS/iPadOS'
      : /Mac OS X|Macintosh/i.test(ua) ? 'macOS' : /Windows/i.test(ua) ? 'Windows' : /Linux|CrOS/i.test(ua) ? 'Linux/ChromeOS' : 'otro sistema';
  const browser = /Edg(e|A|iOS)?\//.test(ua) ? 'Edge' : /SamsungBrowser\//.test(ua) ? 'Samsung Internet'
    : /Firefox\/|FxiOS\//.test(ua) ? 'Firefox' : /Chrome\/|CriOS\//.test(ua) ? 'Chrome' : /Safari\//.test(ua) ? 'Safari' : 'otro navegador';
  return `${os} · ${browser} (web)`;
}
