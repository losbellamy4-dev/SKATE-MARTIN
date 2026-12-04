// AxisMapper — mirrors engine/.../core/AxisMapper.kt.
// Maps vectors between DEVICE frame, SCREEN frame, RIDER axes and the 3D WORLD frame.

import { deviceToScreen, screenToDevice, screenToRider, riderToScreen, normAngle } from './axes.js';
import { qFromAxisAngle, qMul, qConj, qNormalize, DEG } from './math.js';

export function createMapper({ rotation = 90, stance = 'regular', invertFlip = false, invertShove = false } = {}) {
  const rot = normAngle(rotation);
  const opts = { stance, invertFlip, invertShove };
  /** Quaternion of the device→screen basis change (rotation about Z by the display rotation). */
  const deviceToScreenQuat = qFromAxisAngle([0, 0, 1], rot * DEG);
  /** device→world basis change: world = Rx(-90°) · Rz(rot) · device. */
  const deviceToWorldQuat = qMul(qFromAxisAngle([1, 0, 0], -90 * DEG), deviceToScreenQuat);
  return Object.freeze({
    rotation: rot,
    stance,
    invertFlip,
    invertShove,
    deviceToScreen: (d) => deviceToScreen(d, rot),
    screenToDevice: (s) => screenToDevice(s, rot),
    screenToRider: (ws) => screenToRider(ws, opts),
    riderToScreen: (r) => riderToScreen(r, opts),
    deviceToRider: (d) => screenToRider(deviceToScreen(d, rot), opts),
    riderToDevice: (r) => screenToDevice(riderToScreen(r, opts), rot),
    rotationDeviceToScreen: (q) => qNormalize(qMul(qMul(deviceToScreenQuat, q), qConj(deviceToScreenQuat))),
    rotationDeviceToWorld: (q) => qNormalize(qMul(qMul(deviceToWorldQuat, q), qConj(deviceToWorldQuat))),
  });
}

/** Screen vector → world vector: w = (s.x, s.z, -s.y). */
export const screenToWorld = (s) => [s[0], s[2], -s[1]];
