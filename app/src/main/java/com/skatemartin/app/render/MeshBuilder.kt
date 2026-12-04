package com.skatemartin.app.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Interleaved mesh: position(3) normal(3) uv(2). Pure Kotlin so it can be unit-tested on the JVM. */
class MeshData(val vertices: FloatArray, val indices: ShortArray) {
    val vertexCount: Int get() = vertices.size / STRIDE

    companion object {
        const val STRIDE = 8
    }
}

class MeshBuilder {
    private var v = FloatArray(1024)
    private var vn = 0
    private var idx = ShortArray(1024)
    private var inN = 0

    val vertexCount: Int get() = vn / MeshData.STRIDE

    fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, w: Float): Int {
        if (vn + 8 > v.size) v = v.copyOf(v.size * 2)
        val l = sqrt(nx * nx + ny * ny + nz * nz).takeIf { it > 1e-6f } ?: 1f
        v[vn++] = x; v[vn++] = y; v[vn++] = z
        v[vn++] = nx / l; v[vn++] = ny / l; v[vn++] = nz / l
        v[vn++] = u; v[vn++] = w
        val i = vertexCount - 1
        check(i <= Short.MAX_VALUE.toInt()) { "mesh too large" }
        return i
    }

    fun tri(a: Int, b: Int, c: Int) {
        if (inN + 3 > idx.size) idx = idx.copyOf(idx.size * 2)
        idx[inN++] = a.toShort(); idx[inN++] = b.toShort(); idx[inN++] = c.toShort()
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        tri(a, b, c); tri(a, c, d)
    }

    fun build() = MeshData(v.copyOf(vn), idx.copyOf(inN))

    /** Axis-aligned box centred at (cx,cy,cz). */
    fun box(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float): MeshBuilder {
        val hx = sx / 2; val hy = sy / 2; val hz = sz / 2
        fun face(nx: Float, ny: Float, nz: Float, p: Array<FloatArray>) {
            val a = vertex(cx + p[0][0], cy + p[0][1], cz + p[0][2], nx, ny, nz, 0f, 0f)
            val b = vertex(cx + p[1][0], cy + p[1][1], cz + p[1][2], nx, ny, nz, 1f, 0f)
            val c = vertex(cx + p[2][0], cy + p[2][1], cz + p[2][2], nx, ny, nz, 1f, 1f)
            val d = vertex(cx + p[3][0], cy + p[3][1], cz + p[3][2], nx, ny, nz, 0f, 1f)
            quad(a, b, c, d)
        }
        face(1f, 0f, 0f, arrayOf(floatArrayOf(hx, -hy, hz), floatArrayOf(hx, -hy, -hz), floatArrayOf(hx, hy, -hz), floatArrayOf(hx, hy, hz)))
        face(-1f, 0f, 0f, arrayOf(floatArrayOf(-hx, -hy, -hz), floatArrayOf(-hx, -hy, hz), floatArrayOf(-hx, hy, hz), floatArrayOf(-hx, hy, -hz)))
        face(0f, 1f, 0f, arrayOf(floatArrayOf(-hx, hy, hz), floatArrayOf(hx, hy, hz), floatArrayOf(hx, hy, -hz), floatArrayOf(-hx, hy, -hz)))
        face(0f, -1f, 0f, arrayOf(floatArrayOf(-hx, -hy, -hz), floatArrayOf(hx, -hy, -hz), floatArrayOf(hx, -hy, hz), floatArrayOf(-hx, -hy, hz)))
        face(0f, 0f, 1f, arrayOf(floatArrayOf(-hx, -hy, hz), floatArrayOf(hx, -hy, hz), floatArrayOf(hx, hy, hz), floatArrayOf(-hx, hy, hz)))
        face(0f, 0f, -1f, arrayOf(floatArrayOf(hx, -hy, -hz), floatArrayOf(-hx, -hy, -hz), floatArrayOf(-hx, hy, -hz), floatArrayOf(hx, hy, -hz)))
        return this
    }

    /** Cylinder whose axis is Z, centred at the origin (wheels). Side uv.x runs around the tread. */
    fun cylinderZ(radius: Float, width: Float, segments: Int = 20): MeshBuilder {
        val h = width / 2
        for (k in 0 until segments) {
            val a0 = 2 * PI.toFloat() * k / segments
            val a1 = 2 * PI.toFloat() * (k + 1) / segments
            val c0 = cos(a0); val s0 = sin(a0); val c1 = cos(a1); val s1 = sin(a1)
            val u0 = k.toFloat() / segments; val u1 = (k + 1).toFloat() / segments
            val a = vertex(radius * c0, radius * s0, -h, c0, s0, 0f, u0, 0f)
            val b = vertex(radius * c1, radius * s1, -h, c1, s1, 0f, u1, 0f)
            val c = vertex(radius * c1, radius * s1, h, c1, s1, 0f, u1, 1f)
            val d = vertex(radius * c0, radius * s0, h, c0, s0, 0f, u0, 1f)
            quad(a, b, c, d)
        }
        for (side in listOf(-1f, 1f)) {
            val center = vertex(0f, 0f, side * h, 0f, 0f, side, 0.5f, 0.5f)
            val ring = IntArray(segments) { k ->
                val a = 2 * PI.toFloat() * k / segments
                vertex(radius * cos(a), radius * sin(a), side * h, 0f, 0f, side, 0.5f + 0.5f * cos(a), 0.5f + 0.5f * sin(a))
            }
            for (k in 0 until segments) tri(center, ring[k], ring[(k + 1) % segments])
        }
        return this
    }

    /** Horizontal quad on the XZ plane at height y, normal +Y. */
    fun planeY(cx: Float, y: Float, cz: Float, sx: Float, sz: Float, u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f): MeshBuilder {
        val hx = sx / 2; val hz = sz / 2
        val a = vertex(cx - hx, y, cz + hz, 0f, 1f, 0f, u0, v1)
        val b = vertex(cx + hx, y, cz + hz, 0f, 1f, 0f, u1, v1)
        val c = vertex(cx + hx, y, cz - hz, 0f, 1f, 0f, u1, v0)
        val d = vertex(cx - hx, y, cz - hz, 0f, 1f, 0f, u0, v0)
        quad(a, b, c, d)
        return this
    }

    /** Screen-space quad in NDC (background gradient), z = depth. */
    fun ndcQuad(z: Float): MeshBuilder {
        val a = vertex(-1f, -1f, z, 0f, 0f, 1f, 0f, 1f)
        val b = vertex(1f, -1f, z, 0f, 0f, 1f, 1f, 1f)
        val c = vertex(1f, 1f, z, 0f, 0f, 1f, 1f, 0f)
        val d = vertex(-1f, 1f, z, 0f, 0f, 1f, 0f, 0f)
        quad(a, b, c, d)
        return this
    }
}

/**
 * Original procedural skateboard deck: popsicle shape with rounded ends and two kicktails (the nose,
 * at +X, is slightly longer and steeper than the tail). Units: deck length = [length].
 * Produces three meshes so each can use its own texture: top (grip), bottom (graphic) and edge (wood).
 */
class DeckGeometry(
    val length: Float = 2.0f,
    val width: Float = 0.54f,
    val thickness: Float = 0.045f,
    private val noseKickStart: Float = 0.60f,
    private val tailKickStart: Float = 0.64f,
    noseAngleDeg: Float = 21f,
    tailAngleDeg: Float = 19f,
    private val segmentsX: Int = 64,
    private val segmentsZ: Int = 8,
) {
    private val noseTan = tan(noseAngleDeg * PI.toFloat() / 180f)
    private val tailTan = tan(tailAngleDeg * PI.toFloat() / 180f)
    private val bend = 0.10f

    fun halfWidth(x: Float): Float {
        val r = width / 2
        val xs = length / 2 - r
        val ax = abs(x)
        if (ax <= xs) return r
        val t = ((ax - xs) / r).coerceIn(0f, 1f)
        return r * sqrt((1f - t * t).coerceAtLeast(0f))
    }

    /** Top-surface height at x (0 on the flat middle). */
    fun height(x: Float): Float {
        val start = if (x >= 0) noseKickStart else tailKickStart
        val tn = if (x >= 0) noseTan else tailTan
        val d = abs(x) - start
        return when {
            d <= 0f -> 0f
            d < bend -> tn * d * d / (2 * bend)
            else -> tn * (d - bend / 2)
        }
    }

    private fun slope(x: Float): Float {
        val start = if (x >= 0) noseKickStart else tailKickStart
        val tn = if (x >= 0) noseTan else tailTan
        val d = abs(x) - start
        return when {
            d <= 0f -> 0f
            d < bend -> tn * d / bend
            else -> tn
        } * sign(x)
    }

    private fun xAt(i: Int) = -length / 2 + length * i / segmentsX

    fun top(): MeshData = surface(top = true)
    fun bottom(): MeshData = surface(top = false)

    private fun surface(top: Boolean): MeshData {
        val b = MeshBuilder()
        val grid = Array(segmentsX + 1) { IntArray(segmentsZ + 1) }
        for (i in 0..segmentsX) {
            val x = xAt(i)
            val w = halfWidth(x)
            val y = height(x) - if (top) 0f else thickness
            val s = slope(x)
            val ny = if (top) 1f else -1f
            for (j in 0..segmentsZ) {
                val z = -w + 2 * w * j / segmentsZ
                val u = (x + length / 2) / length
                val vv = (z + width / 2) / width
                grid[i][j] = b.vertex(x, y, z, -s * ny, ny, 0f, if (top) u else 1f - u, vv)
            }
        }
        for (i in 0 until segmentsX) for (j in 0 until segmentsZ) {
            b.quad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
        }
        return b.build()
    }

    fun edge(): MeshData {
        val b = MeshBuilder()
        val pts = ArrayList<FloatArray>()
        for (i in 0..segmentsX) { val x = xAt(i); pts += floatArrayOf(x, halfWidth(x)) }
        for (i in segmentsX downTo 0) { val x = xAt(i); pts += floatArrayOf(x, -halfWidth(x)) }
        val r = width / 2
        val xs = length / 2 - r
        val tops = IntArray(pts.size)
        val bots = IntArray(pts.size)
        for ((k, p) in pts.withIndex()) {
            val x = p[0]; val z = p[1]
            var nx: Float; var nz: Float
            if (abs(x) <= xs) { nx = 0f; nz = if (z >= 0f) 1f else -1f } else { nx = x - sign(x) * xs; nz = z }
            if (abs(nx) + abs(nz) < 1e-5f) { nx = sign(x); nz = 0f }
            val y = height(x)
            val u = k.toFloat() / (pts.size - 1)
            tops[k] = b.vertex(x, y, z, nx, 0f, nz, u, 0f)
            bots[k] = b.vertex(x, y - thickness, z, nx, 0f, nz, u, 1f)
        }
        for (k in 0 until pts.size - 1) b.quad(tops[k], bots[k], bots[k + 1], tops[k + 1])
        return b.build()
    }
}

/** Positions (board space) used by the renderer and by the ground-contact compensation. */
object BoardLayout {
    const val TRUCK_X = 0.60f
    const val WHEEL_Z = 0.235f
    const val WHEEL_RADIUS = 0.075f
    const val WHEEL_WIDTH = 0.075f
    const val AXLE_Y = -0.125f
    /** Distance from the deck top to the ground when the board rests on its wheels. */
    const val RIDE_HEIGHT = -AXLE_Y + WHEEL_RADIUS
}
