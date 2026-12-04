// Procedural canvas textures (all original artwork drawn in code): deck graphics, grip tape,
// ply edge, ground tiles, environment gradient, blob shadow, sticker.
// Deck canvases map u → board length (tail at u=0, nose at u=1) and v → board width.

const mk = (w, h) => {
  const c = document.createElement('canvas');
  c.width = w; c.height = h;
  return c;
};

function rngFrom(seed) {
  let s = seed >>> 0 || 1;
  return () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; };
}

function noise(ctx, w, h, amount, seed = 3, mono = true) {
  const img = ctx.getImageData(0, 0, w, h);
  const d = img.data;
  const r = rngFrom(seed);
  for (let i = 0; i < d.length; i += 4) {
    const n = (r() - 0.5) * amount;
    const m = mono ? n : (r() - 0.5) * amount;
    d[i] = Math.max(0, Math.min(255, d[i] + n));
    d[i + 1] = Math.max(0, Math.min(255, d[i + 1] + m));
    d[i + 2] = Math.max(0, Math.min(255, d[i + 2] + n));
  }
  ctx.putImageData(img, 0, 0);
}

const DECK_W = 1024;
const DECK_H = 256;

function wordmark(ctx, color, x, y, size, angle = 0) {
  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(angle);
  ctx.fillStyle = color;
  ctx.font = `900 ${size}px "Arial Narrow", "Roboto Condensed", "Helvetica Neue", system-ui, sans-serif`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('SKATE MARTIN', 0, 0);
  ctx.restore();
}

/** Geometric "SM" monogram drawn with strokes (font independent). */
function monogram(ctx, cx, cy, s, c0, c1) {
  ctx.save();
  ctx.translate(cx, cy);
  ctx.lineCap = 'square';
  ctx.lineJoin = 'miter';
  const draw = (color, off) => {
    ctx.strokeStyle = color;
    ctx.lineWidth = s * 0.16;
    ctx.beginPath(); // S
    ctx.moveTo(-0.15 * s + off, -0.45 * s + off);
    ctx.lineTo(-0.85 * s + off, -0.45 * s + off);
    ctx.lineTo(-0.85 * s + off, 0 + off);
    ctx.lineTo(-0.15 * s + off, 0 + off);
    ctx.lineTo(-0.15 * s + off, 0.45 * s + off);
    ctx.lineTo(-0.85 * s + off, 0.45 * s + off);
    ctx.stroke();
    ctx.beginPath(); // M
    ctx.moveTo(0.1 * s + off, 0.45 * s + off);
    ctx.lineTo(0.1 * s + off, -0.45 * s + off);
    ctx.lineTo(0.5 * s + off, 0.05 * s + off);
    ctx.lineTo(0.9 * s + off, -0.45 * s + off);
    ctx.lineTo(0.9 * s + off, 0.45 * s + off);
    ctx.stroke();
  };
  draw(c1, s * 0.06);
  draw(c0, 0);
  ctx.restore();
}

/** Paints the printed underside graphic: deck colour + pattern in the graphic's two colours. */
export function paintGraphic(ctx, pattern, deckColor, colors) {
  const W = ctx.canvas.width;
  const H = ctx.canvas.height;
  const [c0, c1] = colors && colors.length ? colors : ['#0E0F12', '#F4F1EA'];
  ctx.save();
  ctx.fillStyle = deckColor;
  ctx.fillRect(0, 0, W, H);
  switch (pattern) {
    case 'stripes': {
      for (let i = 0; i < 4; i++) {
        const x = W * (0.3 + i * 0.12);
        ctx.fillStyle = i % 2 ? c1 : c0;
        ctx.beginPath();
        ctx.moveTo(x, 0); ctx.lineTo(x + W * 0.07, 0); ctx.lineTo(x + W * 0.07 - H * 0.6, H); ctx.lineTo(x - H * 0.6, H);
        ctx.fill();
      }
      wordmark(ctx, c0, W * 0.16, H * 0.5, H * 0.17);
      break;
    }
    case 'split': {
      ctx.fillStyle = c0;
      ctx.beginPath();
      ctx.moveTo(0, 0); ctx.lineTo(W * 0.58, 0); ctx.lineTo(W * 0.42, H); ctx.lineTo(0, H);
      ctx.fill();
      ctx.strokeStyle = c1; ctx.lineWidth = H * 0.05;
      ctx.beginPath(); ctx.moveTo(W * 0.6, 0); ctx.lineTo(W * 0.44, H); ctx.stroke();
      wordmark(ctx, deckColor, W * 0.22, H * 0.5, H * 0.16);
      break;
    }
    case 'dots': {
      const step = H / 7;
      for (let x = step / 2; x < W; x += step) {
        for (let y = step / 2; y < H; y += step) {
          const d = Math.abs(x - W / 2) / (W / 2);
          const r = step * 0.42 * (1 - d * 0.85);
          ctx.fillStyle = c0;
          ctx.beginPath(); ctx.arc(x, y, Math.max(r, 1), 0, Math.PI * 2); ctx.fill();
          if (r > step * 0.3) { ctx.fillStyle = c1; ctx.beginPath(); ctx.arc(x, y, r * 0.35, 0, Math.PI * 2); ctx.fill(); }
        }
      }
      break;
    }
    case 'chevron': {
      ctx.lineWidth = H * 0.11;
      for (let i = 0; i < 6; i++) {
        const x = W * (0.25 + i * 0.09);
        ctx.strokeStyle = i % 2 ? c1 : c0;
        ctx.beginPath(); ctx.moveTo(x, H * 0.08); ctx.lineTo(x + H * 0.32, H * 0.5); ctx.lineTo(x, H * 0.92); ctx.stroke();
      }
      wordmark(ctx, c0, W * 0.12, H * 0.5, H * 0.13);
      break;
    }
    case 'wave': {
      for (let b = 0; b < 5; b++) {
        ctx.fillStyle = b % 2 ? c1 : c0;
        ctx.beginPath();
        const y0 = H * (0.1 + b * 0.18);
        ctx.moveTo(0, y0);
        for (let x = 0; x <= W; x += 8) ctx.lineTo(x, y0 + Math.sin(x / W * Math.PI * 6 + b) * H * 0.07);
        for (let x = W; x >= 0; x -= 8) ctx.lineTo(x, y0 + H * 0.08 + Math.sin(x / W * Math.PI * 6 + b + 0.6) * H * 0.07);
        ctx.closePath(); ctx.fill();
      }
      break;
    }
    case 'grid': {
      const s = H / 6;
      const r = rngFrom(11);
      for (let x = 0; x < W; x += s) {
        for (let y = 0; y < H; y += s) if (r() < 0.12) { ctx.fillStyle = c1; ctx.fillRect(x, y, s, s); }
      }
      ctx.strokeStyle = c0; ctx.lineWidth = 3;
      for (let x = 0; x <= W; x += s) { ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, H); ctx.stroke(); }
      for (let y = 0; y <= H; y += s) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(W, y); ctx.stroke(); }
      break;
    }
    case 'sunburst': {
      const cx = W / 2;
      const cy = H / 2;
      for (let i = 0; i < 28; i++) {
        const a0 = (i / 28) * Math.PI * 2;
        const a1 = ((i + 0.5) / 28) * Math.PI * 2;
        ctx.fillStyle = i % 2 ? c1 : c0;
        ctx.globalAlpha = 0.85;
        ctx.beginPath(); ctx.moveTo(cx, cy);
        ctx.lineTo(cx + Math.cos(a0) * W, cy + Math.sin(a0) * W);
        ctx.lineTo(cx + Math.cos(a1) * W, cy + Math.sin(a1) * W);
        ctx.fill();
      }
      ctx.globalAlpha = 1;
      ctx.fillStyle = deckColor;
      ctx.beginPath(); ctx.arc(cx, cy, H * 0.3, 0, Math.PI * 2); ctx.fill();
      ctx.fillStyle = c1;
      ctx.beginPath(); ctx.arc(cx, cy, H * 0.22, 0, Math.PI * 2); ctx.fill();
      break;
    }
    case 'mono': {
      ctx.strokeStyle = c0; ctx.lineWidth = H * 0.04;
      ctx.beginPath(); ctx.arc(W / 2, H / 2, H * 0.44, 0, Math.PI * 2); ctx.stroke();
      monogram(ctx, W / 2, H / 2, H * 0.36, c0, c1);
      wordmark(ctx, c0, W * 0.15, H * 0.5, H * 0.12);
      wordmark(ctx, c0, W * 0.85, H * 0.5, H * 0.12, Math.PI);
      break;
    }
    default:
      break;
  }
  ctx.restore();
}

export function graphicCanvas(pattern, deckColor, colors) {
  const c = mk(DECK_W, DECK_H);
  paintGraphic(c.getContext('2d'), pattern, deckColor, colors);
  return c;
}

/** Grip tape: 'plain' (black sandpaper), 'cuts' (classic cut lines), 'clear' (graphic shows through). */
export function gripCanvas(gripItem, graphicItem, deckColor) {
  const c = mk(DECK_W, DECK_H);
  const ctx = c.getContext('2d');
  const pattern = gripItem && gripItem.pattern ? gripItem.pattern : 'plain';
  const base = gripItem && gripItem.colors[0] ? gripItem.colors[0] : '#15161A';
  if (pattern === 'clear') {
    paintGraphic(ctx, graphicItem.pattern, deckColor, graphicItem.colors);
    ctx.fillStyle = 'rgba(21,22,26,0.62)';
    ctx.fillRect(0, 0, DECK_W, DECK_H);
    noise(ctx, DECK_W, DECK_H, 50, 7);
  } else {
    ctx.fillStyle = base;
    ctx.fillRect(0, 0, DECK_W, DECK_H);
    if (pattern === 'cuts') {
      ctx.strokeStyle = gripItem.colors[1] || '#2C2F36';
      ctx.lineWidth = 6;
      for (const x of [0.3, 0.7]) {
        ctx.beginPath(); ctx.moveTo(DECK_W * x - 40, 0); ctx.lineTo(DECK_W * x + 40, DECK_H); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(DECK_W * x - 10, 0); ctx.lineTo(DECK_W * x + 70, DECK_H); ctx.stroke();
      }
      ctx.lineWidth = 3;
      ctx.beginPath(); ctx.moveTo(DECK_W * 0.45, DECK_H * 0.5); ctx.lineTo(DECK_W * 0.55, DECK_H * 0.5); ctx.stroke();
    }
    noise(ctx, DECK_W, DECK_H, 70, 5);
  }
  return c;
}

/** Edge of the deck: maple plies with a coloured core ply. */
export function plyCanvas(deckColor) {
  const c = mk(64, 32);
  const ctx = c.getContext('2d');
  const plies = ['#E3C79C', '#C9A574', '#E3C79C', deckColor, '#E3C79C', '#C9A574', '#E3C79C'];
  plies.forEach((col, i) => { ctx.fillStyle = col; ctx.fillRect(0, (i * 32) / plies.length, 64, 32 / plies.length + 1); });
  return c;
}

const GROUND_STYLES = {
  theme_asphalt: { base: '#24262B', grain: 46, line: '#C6FF3D', joint: null },
  theme_concrete: { base: '#B9B6AE', grain: 26, line: '#FF4D5A', joint: '#9C998F' },
  theme_neon: { base: '#17122E', grain: 30, line: '#3DD6FF', joint: '#FF4DD8' },
  theme_sunset: { base: '#3A2626', grain: 34, line: '#FF8A3D', joint: '#4C3030' },
};

export function groundCanvas(themeId) {
  const st = GROUND_STYLES[themeId] || GROUND_STYLES.theme_asphalt;
  const c = mk(512, 512);
  const ctx = c.getContext('2d');
  ctx.fillStyle = st.base;
  ctx.fillRect(0, 0, 512, 512);
  noise(ctx, 512, 512, st.grain, 9);
  if (st.joint) {
    ctx.strokeStyle = st.joint; ctx.lineWidth = 3;
    ctx.beginPath(); ctx.moveTo(256, 0); ctx.lineTo(256, 512); ctx.moveTo(0, 256); ctx.lineTo(512, 256); ctx.stroke();
  }
  // Dashed painted line running along the riding direction (texture u = world X).
  ctx.fillStyle = st.line;
  ctx.globalAlpha = 0.5;
  for (let x = 0; x < 512; x += 128) ctx.fillRect(x + 20, 60, 70, 7);
  ctx.globalAlpha = 1;
  return c;
}

export function envCanvas(theme) {
  const c = mk(512, 256);
  const ctx = c.getContext('2d');
  const g = ctx.createLinearGradient(0, 0, 0, 256);
  const accent = theme && theme.colors[1] ? theme.colors[1] : '#C6FF3D';
  g.addColorStop(0, '#F4F1EA');
  g.addColorStop(0.42, '#9AA3AE');
  g.addColorStop(0.52, '#3A3D44');
  g.addColorStop(1, '#0E0F12');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, 512, 256);
  ctx.fillStyle = '#FFFFFF';
  ctx.fillRect(170, 18, 170, 34); // soft box
  ctx.globalAlpha = 0.5;
  ctx.fillStyle = accent;
  ctx.fillRect(0, 110, 512, 8);
  ctx.globalAlpha = 1;
  return c;
}

export function shadowCanvas() {
  const c = mk(256, 128);
  const ctx = c.getContext('2d');
  const g = ctx.createRadialGradient(128, 64, 4, 128, 64, 124);
  g.addColorStop(0, 'rgba(0,0,0,0.85)');
  g.addColorStop(0.5, 'rgba(0,0,0,0.45)');
  g.addColorStop(1, 'rgba(0,0,0,0)');
  ctx.fillStyle = g;
  ctx.save();
  ctx.scale(1, 1);
  ctx.fillRect(0, 0, 256, 128);
  ctx.restore();
  return c;
}

export function glowCanvas(color) {
  const c = mk(256, 128);
  const ctx = c.getContext('2d');
  const g = ctx.createRadialGradient(128, 64, 2, 128, 64, 124);
  g.addColorStop(0, color);
  g.addColorStop(1, 'rgba(0,0,0,0)');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, 256, 128);
  return c;
}

export function stickerCanvas(color) {
  const c = mk(256, 256);
  const ctx = c.getContext('2d');
  ctx.fillStyle = color;
  ctx.beginPath(); ctx.arc(128, 128, 118, 0, Math.PI * 2); ctx.fill();
  ctx.fillStyle = '#0E0F12';
  ctx.beginPath(); ctx.arc(128, 128, 96, 0, Math.PI * 2); ctx.fill();
  monogram(ctx, 128, 128, 70, color, '#3A3D44');
  return c;
}
