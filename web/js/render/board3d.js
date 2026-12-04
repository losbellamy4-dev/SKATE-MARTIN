// Procedural 3D skateboard (Three.js r170, vendored). One shared view whose canvas is re-parented
// into the active screen. Deck with kicktails + concave, grip, printed underside graphic, plies,
// trucks, 4 wheels, accessories; lit scene with ground, blob shadow and scrolling asphalt.
// Model space: nose at +X, grip on +Y (docs/ENGINE_SPEC.md §7). Falls back to a 2D canvas if WebGL fails.

import * as THREE from '../../vendor/three/three.module.min.js';
import {
  graphicCanvas, gripCanvas, plyCanvas, groundCanvas, envCanvas, shadowCanvas, glowCanvas, stickerCanvas, paintGraphic,
} from './textures.js';
import { resolveLoadout, DEFAULT_LOADOUT } from '../engine/customization.js';
import { qRotate, qFromAxisAngle, qMul, qNormalize } from '../engine/math.js';

export const DECK = Object.freeze({ L: 2.0, W: 0.52, T: 0.034, endStart: 0.74, kickStart: 0.6, kickH: 0.14, concave: 0.016, truckX: 0.54 });
const WHEEL_R = 0.062;
const WHEEL_W = 0.055;
const WHEEL_Z = 0.215;
const AXLE_Y = -0.095;
const TILE = 4; // world units per ground texture tile

export function deckHalfWidth(x) {
  const a = Math.abs(x);
  const hw = DECK.W / 2;
  if (a <= DECK.endStart) return hw;
  const u = Math.min((a - DECK.endStart) / (DECK.L / 2 - DECK.endStart), 1);
  return hw * Math.sqrt(Math.max(0, 1 - u * u));
}

export function deckCenterY(x, zn) {
  const a = Math.abs(x);
  const k = a <= DECK.kickStart ? 0 : DECK.kickH * Math.pow((a - DECK.kickStart) / (DECK.L / 2 - DECK.kickStart), 1.5);
  return k + DECK.concave * zn * zn;
}

function buildDeckGeometry(nx = 120, nz = 12) {
  const pos = [];
  const uv = [];
  const idx = [];
  const geo = new THREE.BufferGeometry();
  const L = DECK.L;
  const hw = DECK.W / 2;
  const T = DECK.T;
  const xs = [];
  for (let i = 0; i <= nx; i++) {
    const s = -1 + (2 * i) / nx; // denser sampling near the rounded tips
    xs.push((L / 2) * Math.sign(s) * Math.sin(Math.min(Math.abs(s), 0.999) * Math.PI / 2));
  }
  const vert = (x, z, top) => {
    pos.push(x, deckCenterY(x, z / hw) + (top ? T / 2 : -T / 2), z);
    return pos.length / 3 - 1;
  };
  const surface = (top, material) => {
    const start = pos.length / 3;
    for (let i = 0; i <= nx; i++) {
      const w = deckHalfWidth(xs[i]);
      for (let j = 0; j <= nz; j++) {
        const z = (-1 + (2 * j) / nz) * w;
        vert(xs[i], z, top);
        // Oriented so the art reads upright from above (grip) and from below (graphic), never mirrored.
        uv.push((xs[i] + L / 2) / L, top ? 0.5 - z / DECK.W : 0.5 + z / DECK.W);
      }
    }
    const first = idx.length;
    for (let i = 0; i < nx; i++) {
      for (let j = 0; j < nz; j++) {
        const a = start + i * (nz + 1) + j;
        const b = a + nz + 1;
        const c = b + 1;
        const d = a + 1;
        if (top) idx.push(a, d, b, d, c, b);
        else idx.push(a, b, d, d, b, c);
      }
    }
    geo.addGroup(first, idx.length - first, material);
  };
  surface(true, 0);
  surface(false, 1);
  const first = idx.length;
  for (const side of [1, -1]) { // long edges
    const start = pos.length / 3;
    for (let i = 0; i <= nx; i++) {
      const z = side * deckHalfWidth(xs[i]);
      vert(xs[i], z, true); uv.push((xs[i] + L / 2) / L, 1);
      vert(xs[i], z, false); uv.push((xs[i] + L / 2) / L, 0);
    }
    for (let i = 0; i < nx; i++) {
      const t0 = start + 2 * i; const b0 = t0 + 1; const t1 = t0 + 2; const b1 = t0 + 3;
      if (side > 0) idx.push(t0, b0, t1, b0, b1, t1);
      else idx.push(t0, t1, b0, b0, t1, b1);
    }
  }
  for (const end of [1, -1]) { // tiny end caps at the tips
    const i = end > 0 ? nx : 0;
    const w = deckHalfWidth(xs[i]);
    const start = pos.length / 3;
    for (let j = 0; j <= nz; j++) {
      const z = (-1 + (2 * j) / nz) * w;
      vert(xs[i], z, true); uv.push(j / nz, 1);
      vert(xs[i], z, false); uv.push(j / nz, 0);
    }
    for (let j = 0; j < nz; j++) {
      const t0 = start + 2 * j; const b0 = t0 + 1; const t1 = t0 + 2; const b1 = t0 + 3;
      if (end > 0) idx.push(t0, t1, b0, t1, b1, b0);
      else idx.push(t0, b0, t1, t1, b0, b1);
    }
  }
  geo.addGroup(first, idx.length - first, 2);
  geo.setIndex(idx);
  geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
  geo.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  geo.computeVertexNormals();
  return geo;
}

function canvasTex(canvas, { repeat = null, aniso = 4 } = {}) {
  const t = new THREE.CanvasTexture(canvas);
  t.colorSpace = THREE.SRGBColorSpace;
  t.anisotropy = aniso;
  if (repeat) { t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(repeat[0], repeat[1]); }
  return t;
}

function disposeTree(obj) {
  obj.traverse((o) => {
    if (o.geometry) o.geometry.dispose();
    if (o.material) {
      const mats = Array.isArray(o.material) ? o.material : [o.material];
      for (const m of mats) { if (m.map) m.map.dispose(); m.dispose(); }
    }
  });
}

export function webglAvailable() {
  try {
    const c = document.createElement('canvas');
    return !!(c.getContext('webgl2') || c.getContext('webgl'));
  } catch (_) { return false; }
}

/** Neutral display poses for menus / customization (quaternions [x,y,z,w]). */
export const VIEW_POSES = {
  top: qNormalize(qMul(qFromAxisAngle([1, 0, 0], 0.95), qFromAxisAngle([0, 1, 0], 0))),
  bottom: qFromAxisAngle([1, 0, 0], -2.2),
  side: qNormalize(qMul(qFromAxisAngle([1, 0, 0], 0.32), qFromAxisAngle([0, 1, 0], 0.5))),
};

export function showroomPose(tSec, base = VIEW_POSES.side, yaw = 0) {
  const spin = qFromAxisAngle([0, 1, 0], yaw);
  const bob = 0.1 + Math.sin(tSec * 1.6) * 0.03;
  return { rotation: qNormalize(qMul(spin, base)), height: bob, shadow: 0.8, distance: 0, speed: 0, phase: 'RIDING' };
}

class Board3D {
  constructor() {
    this.kind = '3d';
    this.renderer = new THREE.WebGLRenderer({ antialias: true, powerPreference: 'high-performance' });
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.NeutralToneMapping;
    this.renderer.toneMappingExposure = 1.05;
    this.canvas = this.renderer.domElement;
    this.canvas.className = 'board-canvas';
    this.canvas.addEventListener('webglcontextlost', (e) => e.preventDefault(), false);

    this.scene = new THREE.Scene();
    this.camera = new THREE.PerspectiveCamera(35, 16 / 9, 0.1, 100);
    this.preset = 'play';
    this.stance = 'regular';
    this.pmrem = new THREE.PMREMGenerator(this.renderer);

    const hemi = new THREE.HemisphereLight(0xffffff, 0x1a1c21, 0.9);
    const key = new THREE.DirectionalLight(0xffffff, 2.4);
    key.position.set(2.5, 5, 4);
    const rim = new THREE.DirectionalLight(0x3dd6ff, 1.3);
    rim.position.set(-4, 2.5, -3);
    const fill = new THREE.DirectionalLight(0xc6ff3d, 0.35);
    fill.position.set(3, -1, 2);
    this.scene.add(hemi, key, rim, fill);

    this.groundTex = null;
    this.ground = new THREE.Mesh(new THREE.PlaneGeometry(90, 90), new THREE.MeshStandardMaterial({ color: 0xffffff, roughness: 0.95 }));
    this.ground.rotation.x = -Math.PI / 2;
    this.scene.add(this.ground);

    this.shadowPivot = new THREE.Group();
    this.shadow = new THREE.Mesh(
      new THREE.PlaneGeometry(2.25, 0.78),
      new THREE.MeshBasicMaterial({ map: canvasTex(shadowCanvas()), transparent: true, depthWrite: false, opacity: 0.6 }),
    );
    this.shadow.rotation.x = -Math.PI / 2;
    this.shadowPivot.add(this.shadow);
    this.glow = null;
    this.scene.add(this.shadowPivot);

    this.root = new THREE.Group();
    this.scene.add(this.root);
    this.wheels = [];
    this.rideHeight = -(AXLE_Y - WHEEL_R);
    this.pose = showroomPose(0);
    this.container = null;
    this.ro = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(() => this.resize()) : null;
    this.loadoutKey = '';
    this.setLoadout(DEFAULT_LOADOUT);
  }

  setTheme(theme) {
    const bg = new THREE.Color(theme.colors[0]);
    this.scene.background = bg;
    this.scene.fog = new THREE.Fog(bg, 6, 24);
    if (this.groundTex) this.groundTex.dispose();
    this.groundTex = canvasTex(groundCanvas(theme.id), { repeat: [90 / TILE, 90 / TILE], aniso: 8 });
    this.ground.material.map = this.groundTex;
    this.ground.material.needsUpdate = true;
    if (this.envRT) this.envRT.dispose();
    const envTex = canvasTex(envCanvas(theme));
    envTex.mapping = THREE.EquirectangularReflectionMapping;
    this.envRT = this.pmrem.fromEquirectangular(envTex);
    envTex.dispose();
    this.scene.environment = this.envRT.texture;
    this.scene.environmentIntensity = 0.55;
  }

  setLoadout(loadout) {
    const key = JSON.stringify(loadout);
    if (key === this.loadoutKey) return;
    this.loadoutKey = key;
    const r = resolveLoadout(loadout);
    if (this.board) { this.root.remove(this.board); disposeTree(this.board); }
    if (this.glow) { this.shadowPivot.remove(this.glow); disposeTree(this.glow); this.glow = null; }
    if (this.glowLight) { this.root.remove(this.glowLight); this.glowLight = null; }
    if (!this.theme || this.theme.id !== r.theme.id) { this.theme = r.theme; this.setTheme(r.theme); }

    const deckColor = r.deckColor.colors[0];
    const board = new THREE.Group();
    const deckMats = [
      new THREE.MeshStandardMaterial({ map: canvasTex(gripCanvas(r.grip, r.graphic, deckColor), { aniso: 8 }), roughness: 0.96, metalness: 0 }),
      new THREE.MeshStandardMaterial({ map: canvasTex(graphicCanvas(r.graphic.pattern, deckColor, r.graphic.colors), { aniso: 8 }), roughness: 0.42, metalness: 0 }),
      new THREE.MeshStandardMaterial({ map: canvasTex(plyCanvas(deckColor)), roughness: 0.75 }),
    ];
    board.add(new THREE.Mesh(buildDeckGeometry(), deckMats));

    const metal = r.trucks.id === 'trucks_black' ? { metalness: 0.35, roughness: 0.5 } : { metalness: 0.9, roughness: 0.32 };
    const truckMat = new THREE.MeshStandardMaterial({ color: r.trucks.colors[0], ...metal });
    const axleMat = new THREE.MeshStandardMaterial({ color: 0xd8dade, metalness: 0.95, roughness: 0.25 });
    const bushMat = new THREE.MeshStandardMaterial({ color: 0xff4d5a, roughness: 0.6 });
    const wheelMat = new THREE.MeshStandardMaterial({ color: r.wheels.colors[0], roughness: 0.55 });
    const coreMat = new THREE.MeshStandardMaterial({ color: 0x2a2d33, roughness: 0.5, metalness: 0.4 });
    const markMat = new THREE.MeshStandardMaterial({ color: 0x0e0f12, roughness: 0.6 });
    const risers = r.accessory.id === 'acc_risers';
    const riserH = risers ? 0.016 : 0;
    this.wheels = [];
    for (const sx of [-1, 1]) {
      const truck = new THREE.Group();
      truck.position.x = sx * DECK.truckX;
      if (risers) {
        const riser = new THREE.Mesh(new THREE.BoxGeometry(0.19, riserH, 0.13), new THREE.MeshStandardMaterial({ color: r.accessory.colors[0], roughness: 0.6 }));
        riser.position.y = -DECK.T / 2 - riserH / 2;
        truck.add(riser);
      }
      const baseY = -DECK.T / 2 - riserH - 0.008;
      const base = new THREE.Mesh(new THREE.BoxGeometry(0.17, 0.016, 0.11), truckMat);
      base.position.y = baseY;
      const body = new THREE.Mesh(new THREE.BoxGeometry(0.07, 0.05, 0.085), truckMat);
      body.position.set(-sx * 0.01, baseY - 0.032, 0);
      const bush = new THREE.Mesh(new THREE.CylinderGeometry(0.022, 0.022, 0.03, 14), bushMat);
      bush.position.set(sx * 0.035, baseY - 0.028, 0);
      const hanger = new THREE.Mesh(new THREE.CylinderGeometry(0.026, 0.02, 0.36, 16), truckMat);
      hanger.rotation.x = Math.PI / 2;
      hanger.position.y = AXLE_Y - riserH + 0.014;
      const axle = new THREE.Mesh(new THREE.CylinderGeometry(0.007, 0.007, 0.5, 8), axleMat);
      axle.rotation.x = Math.PI / 2;
      axle.position.y = AXLE_Y - riserH;
      truck.add(base, body, bush, hanger, axle);
      for (const sz of [-1, 1]) {
        const wheel = new THREE.Group();
        wheel.position.set(0, AXLE_Y - riserH, sz * WHEEL_Z);
        const tire = new THREE.Mesh(new THREE.CylinderGeometry(WHEEL_R, WHEEL_R, WHEEL_W, 30), wheelMat);
        tire.rotation.x = Math.PI / 2;
        const core = new THREE.Mesh(new THREE.CylinderGeometry(0.026, 0.026, WHEEL_W + 0.004, 18), coreMat);
        core.rotation.x = Math.PI / 2;
        const mark = new THREE.Mesh(new THREE.BoxGeometry(0.075, 0.012, 0.003), markMat);
        mark.position.z = sz * (WHEEL_W / 2 + 0.0015);
        wheel.add(tire, core, mark);
        truck.add(wheel);
        this.wheels.push(wheel);
      }
      board.add(truck);
    }
    if (r.accessory.id === 'acc_sticker') {
      const st = new THREE.Mesh(
        new THREE.PlaneGeometry(0.17, 0.17),
        new THREE.MeshStandardMaterial({ map: canvasTex(stickerCanvas(r.accessory.colors[0])), transparent: true, roughness: 0.4, polygonOffset: true, polygonOffsetFactor: -2 }),
      );
      st.rotation.x = -Math.PI / 2;
      st.position.set(-0.36, deckCenterY(-0.36, 0) + DECK.T / 2 + 0.0015, 0);
      board.add(st);
    }
    if (r.accessory.id === 'acc_glow') {
      const color = r.accessory.colors[0];
      this.glowLight = new THREE.PointLight(color, 1.6, 2.6, 1.5);
      this.glowLight.position.set(0, AXLE_Y, 0);
      this.root.add(this.glowLight);
      this.glow = new THREE.Mesh(
        new THREE.PlaneGeometry(2.6, 1.2),
        new THREE.MeshBasicMaterial({ map: canvasTex(glowCanvas(color)), transparent: true, depthWrite: false, blending: THREE.AdditiveBlending, opacity: 0.9 }),
      );
      this.glow.rotation.x = -Math.PI / 2;
      this.glow.position.y = 0.003;
      this.shadowPivot.add(this.glow);
      const under = new THREE.Mesh(new THREE.BoxGeometry(1.0, 0.004, 0.06), new THREE.MeshBasicMaterial({ color }));
      under.position.y = -DECK.T / 2 - 0.004;
      board.add(under);
    }
    this.rideHeight = -(AXLE_Y - riserH - WHEEL_R);
    this.board = board;
    this.root.add(board);
  }

  setStance(stance) { this.stance = stance === 'goofy' ? 'goofy' : 'regular'; }
  setPreset(p) { this.preset = p; this.resize(); }
  setPose(pose) { if (pose) this.pose = pose; }

  attach(el) {
    if (this.container === el) { this.resize(); return; }
    this.detach();
    this.container = el;
    el.appendChild(this.canvas);
    if (this.ro) this.ro.observe(el);
    this.resize();
  }

  detach() {
    if (!this.container) return;
    if (this.ro) this.ro.unobserve(this.container);
    if (this.canvas.parentNode) this.canvas.parentNode.removeChild(this.canvas);
    this.container = null;
  }

  resize() {
    if (!this.container) return;
    const w = Math.max(this.container.clientWidth, 1);
    const h = Math.max(this.container.clientHeight, 1);
    this.renderer.setSize(w, h, false);
    this.canvas.style.width = '100%';
    this.canvas.style.height = '100%';
    const aspect = w / h;
    const cam = this.camera;
    cam.aspect = aspect;
    const presets = {
      play: { target: [0, 0.42, 0], dir: [0.14, 0.42, 1], dist: 3.7, halfW: 1.4 },
      showroom: { target: [0, 0.2, 0], dir: [0.1, 0.5, 1], dist: 3.0, halfW: 1.15 },
      demo: { target: [0, 0.36, 0], dir: [0.14, 0.44, 1], dist: 3.3, halfW: 1.25 },
    };
    const p = presets[this.preset] || presets.play;
    const tanH = Math.tan((cam.fov * Math.PI) / 360);
    const dist = Math.max(p.dist, p.halfW / (tanH * aspect));
    const n = Math.hypot(...p.dir);
    cam.position.set(p.target[0] + (p.dir[0] / n) * dist, p.target[1] + (p.dir[1] / n) * dist, p.target[2] + (p.dir[2] / n) * dist);
    cam.lookAt(p.target[0], p.target[1], p.target[2]);
    cam.updateProjectionMatrix();
  }

  render() {
    if (!this.container) return;
    const p = this.pose;
    const q = p.rotation;
    this.root.quaternion.set(q[0], q[1], q[2], q[3]);
    this.root.position.y = this.rideHeight + (p.height || 0);
    const ax = qRotate(q, [1, 0, 0]);
    const az = qRotate(q, [0, 0, 1]);
    this.shadowPivot.rotation.y = Math.atan2(-ax[2], ax[0]);
    const sh = p.shadow ?? 1;
    this.shadow.scale.set(Math.max(0.3, Math.hypot(ax[0], ax[2])) * (1 + (1 - sh) * 0.35), Math.max(0.25, Math.hypot(az[0], az[2])) * (1 + (1 - sh) * 0.35), 1);
    this.shadow.material.opacity = 0.62 * (0.35 + 0.65 * sh);
    if (this.glow) this.glow.material.opacity = 0.9 * sh;
    const dist = p.distance || 0;
    for (const w of this.wheels) w.rotation.z = -dist / WHEEL_R;
    if (this.groundTex) this.groundTex.offset.x = (this.stance === 'regular' ? -1 : 1) * (dist / TILE);
    this.renderer.render(this.scene, this.camera);
  }
}

/** Minimal 2D fallback (no WebGL): projected deck outline, wheels and shadow. */
class Board2D {
  constructor() {
    this.kind = '2d';
    this.canvas = document.createElement('canvas');
    this.canvas.className = 'board-canvas board-canvas-2d';
    this.ctx = this.canvas.getContext('2d');
    this.pose = showroomPose(0);
    this.container = null;
    this.stance = 'regular';
    this.preset = 'play';
    this.loadout = resolveLoadout(DEFAULT_LOADOUT);
    this.outline = [];
    for (let i = 0; i <= 40; i++) { const x = -DECK.L / 2 + (DECK.L * i) / 40; this.outline.push([x, deckCenterY(x, 0), deckHalfWidth(x)]); }
    this.graphic = document.createElement('canvas');
    this.ro = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(() => this.resize()) : null;
  }
  setLoadout(l) {
    this.loadout = resolveLoadout(l);
    this.graphic.width = 256; this.graphic.height = 64;
    paintGraphic(this.graphic.getContext('2d'), this.loadout.graphic.pattern, this.loadout.deckColor.colors[0], this.loadout.graphic.colors);
  }
  setStance(s) { this.stance = s; }
  setPreset(p) { this.preset = p; }
  setPose(p) { if (p) this.pose = p; }
  attach(el) { this.detach(); this.container = el; el.appendChild(this.canvas); if (this.ro) this.ro.observe(el); this.resize(); }
  detach() { if (!this.container) return; if (this.ro) this.ro.unobserve(this.container); this.canvas.remove(); this.container = null; }
  resize() {
    if (!this.container) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    this.canvas.width = Math.max(1, this.container.clientWidth * dpr);
    this.canvas.height = Math.max(1, this.container.clientHeight * dpr);
    this.canvas.style.width = '100%'; this.canvas.style.height = '100%';
  }
  render() {
    if (!this.container) return;
    const { ctx, canvas } = this;
    const W = canvas.width; const H = canvas.height;
    const th = this.loadout.theme.colors;
    ctx.fillStyle = th[0]; ctx.fillRect(0, 0, W, H);
    const s = Math.min(W / 3.2, H / 2.2);
    const cx = W / 2; const gy = H * 0.72;
    ctx.fillStyle = 'rgba(255,255,255,0.06)'; ctx.fillRect(0, gy, W, H - gy);
    const p = this.pose; const q = p.rotation;
    const lift = (0.16 + (p.height || 0)) * s;
    const proj = (v) => { const r = qRotate(q, v); return [cx + r[0] * s, gy - lift - r[1] * s - r[2] * s * 0.35]; };
    ctx.fillStyle = 'rgba(0,0,0,0.35)';
    ctx.beginPath(); ctx.ellipse(cx, gy, s * 1.0 * (0.6 + 0.4 * (p.shadow ?? 1)), s * 0.12, 0, 0, Math.PI * 2); ctx.fill();
    const up = qRotate(q, [0, 1, 0]);
    const facing = up[1] * 0.35 + up[2];
    const pts = [...this.outline.map(([x, y, w]) => proj([x, y, w])), ...this.outline.slice().reverse().map(([x, y, w]) => proj([x, y, -w]))];
    ctx.beginPath(); pts.forEach(([x, y], i) => (i ? ctx.lineTo(x, y) : ctx.moveTo(x, y))); ctx.closePath();
    if (facing >= 0) { ctx.fillStyle = this.loadout.grip.colors[0].startsWith('rgba') ? '#2a2b30' : this.loadout.grip.colors[0]; ctx.fill(); }
    else { ctx.save(); ctx.clip(); const b = pts.reduce((a, [x, y]) => [Math.min(a[0], x), Math.min(a[1], y), Math.max(a[2], x), Math.max(a[3], y)], [1e9, 1e9, -1e9, -1e9]); ctx.drawImage(this.graphic, b[0], b[1], b[2] - b[0], b[3] - b[1]); ctx.restore(); }
    ctx.strokeStyle = this.loadout.deckColor.colors[0]; ctx.lineWidth = Math.max(2, s * 0.02); ctx.stroke();
    ctx.fillStyle = this.loadout.wheels.colors[0];
    for (const x of [-DECK.truckX, DECK.truckX]) for (const z of [-WHEEL_Z, WHEEL_Z]) { const [px, py] = proj([x, AXLE_Y, z]); ctx.beginPath(); ctx.arc(px, py, WHEEL_R * s, 0, Math.PI * 2); ctx.fill(); }
  }
}

export function createBoardView() {
  if (webglAvailable()) {
    try { return new Board3D(); } catch (_) { /* fall through to 2D */ }
  }
  return new Board2D();
}
