// SKATE MARTIN — math helpers (vec3 as [x,y,z], quaternions as [x,y,z,w]).
// Pure module: no DOM access, runs in Node and in the browser.

export const DEG = Math.PI / 180;
export const RAD = 180 / Math.PI;

export const clamp = (x, a, b) => (x < a ? a : x > b ? b : x);
export const lerp = (a, b, t) => a + (b - a) * t;
export const smoothstep = (t) => {
  const u = clamp(t, 0, 1);
  return u * u * (3 - 2 * u);
};
export const easeInOutCubic = (t) => {
  const u = clamp(t, 0, 1);
  return u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2;
};
export const easeOutCubic = (t) => 1 - Math.pow(1 - clamp(t, 0, 1), 3);

// ---------- vec3 ----------
export const v3 = (x = 0, y = 0, z = 0) => [x, y, z];
export const vAdd = (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
export const vSub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
export const vScale = (a, s) => [a[0] * s, a[1] * s, a[2] * s];
export const vDot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
export const vCross = (a, b) => [
  a[1] * b[2] - a[2] * b[1],
  a[2] * b[0] - a[0] * b[2],
  a[0] * b[1] - a[1] * b[0],
];
export const vLen = (a) => Math.hypot(a[0], a[1], a[2]);
export function vNorm(a) {
  const l = vLen(a);
  return l > 1e-12 ? [a[0] / l, a[1] / l, a[2] / l] : [0, 0, 0];
}

// ---------- quaternions ----------
export const qIdentity = () => [0, 0, 0, 1];

export function qMul(a, b) {
  const ax = a[0], ay = a[1], az = a[2], aw = a[3];
  const bx = b[0], by = b[1], bz = b[2], bw = b[3];
  return [
    aw * bx + ax * bw + ay * bz - az * by,
    aw * by - ax * bz + ay * bw + az * bx,
    aw * bz + ax * by - ay * bx + az * bw,
    aw * bw - ax * bx - ay * by - az * bz,
  ];
}

export const qConj = (q) => [-q[0], -q[1], -q[2], q[3]];

export function qNormalize(q) {
  const l = Math.hypot(q[0], q[1], q[2], q[3]);
  return l > 1e-12 ? [q[0] / l, q[1] / l, q[2] / l, q[3] / l] : qIdentity();
}

export function qFromAxisAngle(axis, angle) {
  const n = vNorm(axis);
  const s = Math.sin(angle / 2);
  return [n[0] * s, n[1] * s, n[2] * s, Math.cos(angle / 2)];
}

/** Returns {axis, angle} with angle in [0, PI]. */
export function qToAxisAngle(q) {
  let [x, y, z, w] = qNormalize(q);
  if (w < 0) { x = -x; y = -y; z = -z; w = -w; }
  const s = Math.sqrt(Math.max(0, 1 - w * w));
  const angle = 2 * Math.atan2(s, w);
  if (s < 1e-9) return { axis: [1, 0, 0], angle: 0 };
  return { axis: [x / s, y / s, z / s], angle };
}

/** Rotates vector v by quaternion q (q v q*). */
export function qRotate(q, v) {
  const x = q[0], y = q[1], z = q[2], w = q[3];
  const vx = v[0], vy = v[1], vz = v[2];
  const tx = 2 * (y * vz - z * vy);
  const ty = 2 * (z * vx - x * vz);
  const tz = 2 * (x * vy - y * vx);
  return [
    vx + w * tx + (y * tz - z * ty),
    vy + w * ty + (z * tx - x * tz),
    vz + w * tz + (x * ty - y * tx),
  ];
}

export function qFromRotVec(r) {
  const a = vLen(r);
  if (a < 1e-12) return qNormalize([r[0] / 2, r[1] / 2, r[2] / 2, 1]);
  return qFromAxisAngle(r, a);
}

export function qToRotVec(q) {
  const { axis, angle } = qToAxisAngle(q);
  return vScale(axis, angle);
}

/** Body-frame integration: q <- q ⊗ exp(w·dt/2). w in rad/s, dt in s. */
export function qIntegrateBody(q, w, dt) {
  return qNormalize(qMul(q, qFromRotVec(vScale(w, dt))));
}

export function qSlerp(a, b, t) {
  let bx = b[0], by = b[1], bz = b[2], bw = b[3];
  let cos = a[0] * bx + a[1] * by + a[2] * bz + a[3] * bw;
  if (cos < 0) { cos = -cos; bx = -bx; by = -by; bz = -bz; bw = -bw; }
  let k0, k1;
  if (cos > 0.9995) {
    k0 = 1 - t; k1 = t;
  } else {
    const th = Math.acos(clamp(cos, -1, 1));
    const s = Math.sin(th);
    k0 = Math.sin((1 - t) * th) / s;
    k1 = Math.sin(t * th) / s;
  }
  return qNormalize([
    a[0] * k0 + bx * k1,
    a[1] * k0 + by * k1,
    a[2] * k0 + bz * k1,
    a[3] * k0 + bw * k1,
  ]);
}

/** Shortest rotation that takes direction u onto direction v. */
export function qFromTwoVectors(u, v) {
  const a = vNorm(u), b = vNorm(v);
  const d = vDot(a, b);
  if (d < -0.999999) {
    let axis = vCross([1, 0, 0], a);
    if (vLen(axis) < 1e-6) axis = vCross([0, 1, 0], a);
    return qFromAxisAngle(axis, Math.PI);
  }
  const c = vCross(a, b);
  return qNormalize([c[0], c[1], c[2], 1 + d]);
}

export const qAngle = (q) => qToAxisAngle(q).angle;

/** Splits q into swing (perpendicular to axis) and twist (about axis): q = swing ⊗ twist. */
export function qSwingTwist(q, axis) {
  const n = vNorm(axis);
  const p = vScale(n, vDot([q[0], q[1], q[2]], n));
  let twist = qNormalize([p[0], p[1], p[2], q[3]]);
  if (Math.hypot(p[0], p[1], p[2], q[3]) < 1e-9) twist = qIdentity();
  const swing = qMul(q, qConj(twist));
  return { swing, twist };
}

// ---------- helpers mirroring engine/.../core/MathTypes.kt ----------
/** Same rotation with w >= 0. */
export const qCanonical = (q) => (q[3] < 0 ? [-q[0], -q[1], -q[2], -q[3]] : q);

/** Scales the rotation angle by f keeping the axis. */
export function qScaled(q, f) {
  const { axis, angle } = qToAxisAngle(q);
  if (angle < 1e-6) return qIdentity();
  return qFromAxisAngle(axis, angle * f);
}

/** Limits the rotation angle to maxRad. */
export function qClampAngle(q, maxRad) {
  const { axis, angle } = qToAxisAngle(q);
  return angle <= maxRad ? qCanonical(qNormalize(q)) : qFromAxisAngle(axis, maxRad);
}

/** Twist part of q about unit axis (swing-twist decomposition). */
export function qTwist(q, axis) {
  const d = q[0] * axis[0] + q[1] * axis[1] + q[2] * axis[2];
  const t = [axis[0] * d, axis[1] * d, axis[2] * d, q[3]];
  return Math.hypot(t[0], t[1], t[2], t[3]) < 1e-9 ? qIdentity() : qNormalize(t);
}

/** Signed twist angle (rad) about unit axis. */
export function qTwistAngle(q, axis) {
  const t = qCanonical(qTwist(q, axis));
  const s = t[0] * axis[0] + t[1] * axis[1] + t[2] * axis[2];
  return 2 * Math.atan2(s, t[3]);
}

/** Exponential smoothing factor for a time constant tauMs and step dtMs. */
export const expAlpha = (dtMs, tauMs) => (tauMs <= 0 ? 1 : 1 - Math.exp(-dtMs / tauMs));
