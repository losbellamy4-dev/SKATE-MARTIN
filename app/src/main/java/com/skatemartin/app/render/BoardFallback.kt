package com.skatemartin.app.render

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.skatemartin.app.ui.theme.ThemeSpec
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.game.BoardLoadout
import com.skatemartin.engine.physics.BoardPose
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Whether the OpenGL board can be used in this runtime (JVM test runtimes such as Robolectric have no GL). */
object RenderSupport {
    val glAvailable: Boolean = Build.FINGERPRINT != "robolectric"
}

/**
 * 2D fallback for the 3D board, used when OpenGL ES is unavailable or the GL renderer reported an error, so
 * the game never shows an empty area. It projects the same deck geometry, wheel layout and pose (orientation
 * and height) used by [BoardRenderer] with a small software perspective projection.
 *
 * @param animate redraw every frame (true on devices). JVM UI tests pass false to draw a single static frame.
 */
@Composable
fun BoardFallback2D(
    poseProvider: (Long) -> BoardPose,
    loadout: BoardLoadout,
    camera: CameraMode,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    var frameMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    if (animate) {
        LaunchedEffect(Unit) { while (true) withFrameMillis { frameMs = SystemClock.elapsedRealtime() } }
    }
    val geometry = remember { DeckGeometry() }
    val outline = remember(geometry) { deckOutline(geometry) }
    Canvas(modifier.clipToBounds()) {
        val pose = runCatching { poseProvider(frameMs) }.getOrElse { BoardRenderer.IDLE_POSE }
        drawFallbackBoard(pose, loadout, camera, outline, frameMs)
    }
}

/** Top-surface outline of the deck (closed loop), in board space. */
private fun deckOutline(g: DeckGeometry, n: Int = 40): List<Vec3> {
    val half = g.length / 2f
    val pts = ArrayList<Vec3>(2 * n + 2)
    for (i in 0..n) {
        val x = -half + g.length * i / n
        pts += Vec3(x, g.height(x), g.halfWidth(x))
    }
    for (i in n downTo 0) {
        val x = -half + g.length * i / n
        pts += Vec3(x, g.height(x), -g.halfWidth(x))
    }
    return pts
}

private class Projector(camera: CameraMode, nowMs: Long, private val w: Float, private val h: Float) {
    val eye: Vec3
    private val right: Vec3
    private val up: Vec3
    private val fwd: Vec3
    private val focal: Float

    init {
        val aspect = if (h > 0f) w / h else 1.6f
        val (ex, ey, ez, ty) = when (camera) {
            CameraMode.GAME -> arrayOf(0f, 1.75f, 2.9f, 0.32f)
            CameraMode.SHOWCASE -> arrayOf(1.55f, 1.25f, 2.55f, 0.26f)
            CameraMode.SPIN -> {
                val a = nowMs / 1000f * 0.35f
                arrayOf(2.98f * sin(a), 1.25f, 2.98f * cos(a), 0.26f)
            }
        }
        val minAspect = if (camera == CameraMode.GAME) 1.7f else 1.45f
        val k = max(1f, minAspect / aspect)
        eye = Vec3(ex * k, (ey - ty) * k + ty, ez * k)
        val target = Vec3(0f, ty, 0f)
        fwd = norm(target - eye)
        right = norm(cross(fwd, Vec3(0f, 1f, 0f)))
        up = cross(right, fwd)
        val fovDeg = if (camera == CameraMode.GAME) 42f else 36f
        focal = (h / 2f) / tan(Math.toRadians(fovDeg / 2.0).toFloat())
    }

    fun project(p: Vec3): Offset {
        val v = p - eye
        val z = max(0.05f, dot(v, fwd))
        return Offset(w / 2f + dot(v, right) / z * focal, h / 2f - dot(v, up) / z * focal)
    }

    fun scaleAt(p: Vec3): Float = focal / max(0.05f, dot(p - eye, fwd))

    companion object {
        fun dot(a: Vec3, b: Vec3) = a.x * b.x + a.y * b.y + a.z * b.z
        fun cross(a: Vec3, b: Vec3) = Vec3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
        fun norm(a: Vec3): Vec3 { val l = sqrt(dot(a, a)).coerceAtLeast(1e-6f); return Vec3(a.x / l, a.y / l, a.z / l) }
    }
}

private fun DrawScope.drawFallbackBoard(pose: BoardPose, l: BoardLoadout, camera: CameraMode, outline: List<Vec3>, nowMs: Long) {
    val theme = ThemeSpec.of(l.theme)
    val pr = Projector(camera, nowMs, size.width, size.height)
    // Sky and ground.
    val horizonY = pr.project(Vec3(0f, 0f, -60f)).y.coerceIn(0f, size.height)
    drawRect(Brush.verticalGradient(listOf(Color(theme.skyTop), Color(theme.horizon)), 0f, horizonY), size = Size(size.width, horizonY))
    drawRect(Color(theme.ground), topLeft = Offset(0f, horizonY), size = Size(size.width, size.height - horizonY))
    for (i in -6..6) {
        // Ground joints (static: the fallback does not scroll the floor).
        val a = pr.project(Vec3(i * 2f, 0f, 3f)); val b = pr.project(Vec3(i * 2f, 0f, -30f))
        drawLine(Color(theme.groundLine).copy(alpha = 0.5f), a, b, strokeWidth = 2f)
    }

    val q = pose.rotation.normalized()
    // Same contact compensation as the GL renderer: never sink below the ground.
    var minY = BoardLayout.AXLE_Y - BoardLayout.WHEEL_RADIUS
    for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
        val c = q.rotate(Vec3(sx * BoardLayout.TRUCK_X, BoardLayout.AXLE_Y, sz * BoardLayout.WHEEL_Z))
        minY = min(minY, c.y - BoardLayout.WHEEL_RADIUS)
    }
    for (p in outline) minY = min(minY, q.rotate(p).y)
    val lift = max(BoardLayout.RIDE_HEIGHT + pose.height, -minY + 0.003f)
    fun world(p: Vec3): Vec3 { val r = q.rotate(p); return Vec3(r.x, r.y + lift, r.z) }

    // Shadow.
    val air = (lift - BoardLayout.RIDE_HEIGHT).coerceAtLeast(0f)
    val sc = pr.scaleAt(Vec3(0f, 0f, 0f))
    val center = pr.project(Vec3(0f, 0f, 0f))
    val sw = 2.1f * sc * (1f + air * 0.35f); val shh = 0.5f * sc * (1f + air * 0.35f)
    drawOval(Color.Black.copy(alpha = 0.45f / (1f + air * 1.4f)), topLeft = Offset(center.x - sw / 2f, center.y - shh / 2f), size = Size(sw, shh))

    val deckColor = Color(BoardRenderer.colorOf(l.deckColor, 0xFFC6FF3D.toInt()))
    // A translucent ("clear") grip shows the deck colour through it.
    val gripColor = Color(BoardRenderer.colorOf(l.grip, 0xFF1A1B1F.toInt())).compositeOver(deckColor)
    val wheelColor = Color(BoardRenderer.colorOf(l.wheels, 0xFFEDE6D3.toInt()))
    val truckColor = Color(BoardRenderer.colorOf(l.trucks, 0xFFB8BCC4.toInt()))

    val normal = q.rotate(Vec3(0f, 1f, 0f))
    val toEye = pr.eye - world(Vec3(0f, 0f, 0f))
    val topVisible = Projector.dot(normal, toEye) > 0f

    fun drawWheels() {
        for (sx in listOf(-1f, 1f)) {
            val a = pr.project(world(Vec3(sx * BoardLayout.TRUCK_X, BoardLayout.AXLE_Y, -BoardLayout.WHEEL_Z)))
            val b = pr.project(world(Vec3(sx * BoardLayout.TRUCK_X, BoardLayout.AXLE_Y, BoardLayout.WHEEL_Z)))
            drawLine(truckColor, a, b, strokeWidth = 0.05f * sc)
            for (sz in listOf(-1f, 1f)) {
                val wc = world(Vec3(sx * BoardLayout.TRUCK_X, BoardLayout.AXLE_Y, sz * BoardLayout.WHEEL_Z))
                val r = BoardLayout.WHEEL_RADIUS * pr.scaleAt(wc)
                val p = pr.project(wc)
                drawCircle(wheelColor, r, p)
                drawCircle(Color.Black.copy(alpha = 0.35f), r, p, style = Stroke(width = max(1f, r * 0.18f)))
            }
        }
    }

    val path = Path()
    outline.forEachIndexed { i, p -> val s = pr.project(world(p)); if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y) }
    path.close()
    if (topVisible) drawWheels()
    drawPath(path, if (topVisible) gripColor else deckColor)
    drawPath(path, deckColor.copy(alpha = if (topVisible) 0.9f else 0.6f), style = Stroke(width = max(2f, 0.025f * sc)))
    if (topVisible) {
        // Nose marker on the grip, like the 3D grip texture.
        val nose = pr.project(world(Vec3(0.78f, 0.06f, 0f)))
        drawCircle(deckColor, max(2f, 0.035f * sc), nose)
    } else {
        drawWheels()
    }
}
