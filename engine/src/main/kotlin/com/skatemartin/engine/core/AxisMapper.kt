package com.skatemartin.engine.core

/**
 * Maps vectors between DEVICE frame, SCREEN frame (as the user sees the display),
 * RIDER axes (flip/shove/pitch) and the 3D WORLD frame used by the renderer.
 * All formulas are documented in docs/ENGINE_SPEC.md §2 and §7.
 */
class AxisMapper(
    val rotation: ScreenRotation = ScreenRotation.ROT_90,
    val stance: Stance = Stance.REGULAR,
    val invertFlip: Boolean = false,
    val invertShove: Boolean = false,
) {
    fun deviceToScreen(d: Vec3): Vec3 = when (rotation) {
        ScreenRotation.ROT_0 -> d
        ScreenRotation.ROT_90 -> Vec3(-d.y, d.x, d.z)
        ScreenRotation.ROT_180 -> Vec3(-d.x, -d.y, d.z)
        ScreenRotation.ROT_270 -> Vec3(d.y, -d.x, d.z)
    }

    fun screenToDevice(s: Vec3): Vec3 = when (rotation) {
        ScreenRotation.ROT_0 -> s
        ScreenRotation.ROT_90 -> Vec3(s.y, -s.x, s.z)
        ScreenRotation.ROT_180 -> Vec3(-s.x, -s.y, s.z)
        ScreenRotation.ROT_270 -> Vec3(-s.y, s.x, s.z)
    }

    /** Screen-frame angular velocity → rider rates. */
    fun screenToRider(ws: Vec3): RiderRates {
        val st = stance.sign
        var flip = -ws.x
        var shove = -st * ws.z
        val pitch = st * ws.y
        if (invertFlip) flip = -flip
        if (invertShove) shove = -shove
        return RiderRates(flip, shove, pitch)
    }

    fun riderToScreen(r: RiderRates): Vec3 {
        val st = stance.sign
        val flip = if (invertFlip) -r.flip else r.flip
        val shove = if (invertShove) -r.shove else r.shove
        return Vec3(-flip, st * r.pitch, -st * shove)
    }

    fun deviceToRider(wd: Vec3): RiderRates = screenToRider(deviceToScreen(wd))
    fun riderToDevice(r: RiderRates): Vec3 = screenToDevice(riderToScreen(r))

    /** Quaternion of the device→screen basis change (rotation about Z by the display rotation). */
    val deviceToScreenQuat: Quat = Quat.fromAxisAngleDeg(Vec3.Z, rotation.degrees.toFloat())

    /** Quaternion of the device→world basis change: world = Rx(-90°) · Rz(rot) · device. */
    val deviceToWorldQuat: Quat = Quat.fromAxisAngleDeg(Vec3.X, -90f) * deviceToScreenQuat

    /** Re-expresses a rotation given in device frame into screen frame. */
    fun rotationDeviceToScreen(q: Quat): Quat = (deviceToScreenQuat * q * deviceToScreenQuat.conjugate()).normalized()

    /** Re-expresses a rotation given in device frame into the 3D world frame (X right, Y up, Z to viewer). */
    fun rotationDeviceToWorld(q: Quat): Quat = (deviceToWorldQuat * q * deviceToWorldQuat.conjugate()).normalized()

    fun with(
        rotation: ScreenRotation = this.rotation,
        stance: Stance = this.stance,
        invertFlip: Boolean = this.invertFlip,
        invertShove: Boolean = this.invertShove,
    ) = AxisMapper(rotation, stance, invertFlip, invertShove)

    companion object {
        /** Screen vector → world vector: w = (s.x, s.z, -s.y). */
        fun screenToWorld(s: Vec3) = Vec3(s.x, s.z, -s.y)
    }
}
