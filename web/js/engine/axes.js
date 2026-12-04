// Axis mapping: device frame -> screen frame -> rider axes (ENGINE_SPEC §2).
//
// Device frame (W3C/Android): X right, Y up, Z out of the screen, natural (portrait) orientation.
// Screen frame: X right of the screen as seen, Y up the screen, Z out.
// Rider axes (rad/s, skater sign), st = +1 regular, -1 goofy:
//   flip  = -ωs.x        (+ = kickflip direction: heel/near edge rises)
//   shove = -st * ωs.z   (+ = backside: tail goes towards the heels)
//   pitch =  st * ωs.y   (+ = nose up)
// invertFlip / invertShove multiply the corresponding axis by -1.

export const AXES = ['flip', 'shove', 'pitch'];

/** Normalises any angle (deg) to 0 / 90 / 180 / 270. -90 => 270. */
export function normAngle(angle) {
  const a = Number(angle) || 0;
  return (((Math.round(a / 90) * 90) % 360) + 360) % 360;
}

export function deviceToScreen(d, angle) {
  switch (normAngle(angle)) {
    case 90: return [-d[1], d[0], d[2]];
    case 180: return [-d[0], -d[1], d[2]];
    case 270: return [d[1], -d[0], d[2]];
    default: return [d[0], d[1], d[2]];
  }
}

export function screenToDevice(s, angle) {
  switch (normAngle(angle)) {
    case 90: return [s[1], -s[0], s[2]];
    case 180: return [-s[0], -s[1], s[2]];
    case 270: return [-s[1], s[0], s[2]];
    default: return [s[0], s[1], s[2]];
  }
}

export const stanceSign = (stance) => (stance === 'goofy' ? -1 : 1);

export function screenToRider(ws, opts = {}) {
  const st = stanceSign(opts.stance);
  const fi = opts.invertFlip ? -1 : 1;
  const si = opts.invertShove ? -1 : 1;
  return {
    flip: fi * -ws[0],
    shove: si * -st * ws[2],
    pitch: st * ws[1],
  };
}

/** Exact inverse of screenToRider (used by the simulator). */
export function riderToScreen(r, opts = {}) {
  const st = stanceSign(opts.stance);
  const fi = opts.invertFlip ? -1 : 1;
  const si = opts.invertShove ? -1 : 1;
  return [-fi * r.flip, st * r.pitch, -si * st * r.shove];
}

export const deviceToRider = (d, angle, opts) => screenToRider(deviceToScreen(d, angle), opts);
export const riderToDevice = (r, angle, opts) => screenToDevice(riderToScreen(r, opts), angle);
export const riderMagnitude = (r) => Math.hypot(r.flip, r.shove, r.pitch);

/** Converts a DeviceMotionEvent.rotationRate (deg/s) to device-frame rad/s [x,y,z]. */
export function rotationRateToDevice(rr) {
  const k = Math.PI / 180;
  // alpha = about Z, beta = about X, gamma = about Y
  return [(rr.beta || 0) * k, (rr.gamma || 0) * k, (rr.alpha || 0) * k];
}
