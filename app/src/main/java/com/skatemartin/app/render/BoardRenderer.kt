package com.skatemartin.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import com.skatemartin.app.ui.theme.ThemeSpec
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.core.Vec3
import com.skatemartin.engine.game.BoardLoadout
import com.skatemartin.engine.game.CustomizationCatalog
import com.skatemartin.engine.physics.AnimPhase
import com.skatemartin.engine.physics.BoardPose
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class CameraMode { GAME, SHOWCASE, SPIN }

/**
 * Minimal OpenGL ES 2.0 renderer for the 3D board: procedural deck, trucks, spinning wheels, contact
 * shadow, scrolling concrete ground with fog and a sky gradient. The pose comes from the engine's
 * BoardAnimator (live phone tilt + trick animation) through [poseProvider], read once per frame.
 */
class BoardRenderer(private val camera: CameraMode) : GLSurfaceView.Renderer {
    @Volatile var poseProvider: (Long) -> BoardPose = { IDLE_POSE }
    @Volatile var loadout: BoardLoadout = BoardLoadout()
    @Volatile var stance: Stance = Stance.REGULAR
    /** Called (on the GL thread) once if the renderer cannot work on this device; the view then shows a 2D fallback. */
    @Volatile var onFailure: ((String) -> Unit)? = null
    @Volatile private var failed = false

    private fun fail(reason: String, e: Throwable? = null) {
        if (failed) return
        failed = true
        Log.e(TAG, "GL renderer disabled: $reason", e)
        onFailure?.invoke(reason)
    }

    private class GpuMesh(val vbo: Int, val ibo: Int, val count: Int)

    private var program = 0
    private var aPos = 0; private var aNormal = 0; private var aUv = 0
    private var uMvp = 0; private var uModel = 0; private var uUvXform = 0; private var uTex = 0
    private var uColor = 0; private var uLight = 0; private var uCam = 0; private var uFogColor = 0
    private var uFog = 0; private var uUnlit = 0

    private lateinit var deckTop: GpuMesh
    private lateinit var deckBottom: GpuMesh
    private lateinit var deckEdge: GpuMesh
    private lateinit var baseplate: GpuMesh
    private lateinit var riser: GpuMesh
    private lateinit var hanger: GpuMesh
    private lateinit var axle: GpuMesh
    private lateinit var wheel: GpuMesh
    private lateinit var ground: GpuMesh
    private lateinit var unitPlane: GpuMesh
    private lateinit var sky: GpuMesh

    private var texWhite = 0; private var texShadow = 0
    private var texGrip = 0; private var texDeck = 0; private var texGround = 0; private var texSky = 0; private var texWheel = 0
    private var applied: BoardLoadout? = null
    private var theme = ThemeSpec.ASPHALT

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val mvp = FloatArray(16)
    private val rot = FloatArray(16)
    private val board = FloatArray(16)
    private val tmp = FloatArray(16)
    private val part = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private var aspect = 1.6f
    private val eye = FloatArray(3)

    private val geometry = DeckGeometry()
    private val contactPoints: List<Vec3> by lazy {
        val l = geometry.length / 2 - 0.02f
        val t = geometry.thickness
        val hw = geometry.width / 2
        val out = ArrayList<Vec3>()
        for (sx in listOf(-1f, 1f)) {
            val x = sx * l
            out += Vec3(x, geometry.height(x), 0f); out += Vec3(x, geometry.height(x) - t, 0f)
            for (sz in listOf(-1f, 1f)) {
                out += Vec3(sx * BoardLayout.TRUCK_X, 0f, sz * hw); out += Vec3(sx * BoardLayout.TRUCK_X, -t, sz * hw)
            }
        }
        out
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        if (failed) return
        try {
            setupGl()
        } catch (e: Throwable) {
            fail("setup", e)
        }
    }

    private fun setupGl() {
        program = buildProgram(VS, FS)
        if (program == 0) { fail("shader"); return }
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        aUv = GLES20.glGetAttribLocation(program, "aUv")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uUvXform = GLES20.glGetUniformLocation(program, "uUvXform")
        uTex = GLES20.glGetUniformLocation(program, "uTex")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uLight = GLES20.glGetUniformLocation(program, "uLightDir")
        uCam = GLES20.glGetUniformLocation(program, "uCamPos")
        uFogColor = GLES20.glGetUniformLocation(program, "uFogColor")
        uFog = GLES20.glGetUniformLocation(program, "uFog")
        uUnlit = GLES20.glGetUniformLocation(program, "uUnlit")

        val t = geometry.thickness
        deckTop = upload(geometry.top())
        deckBottom = upload(geometry.bottom())
        deckEdge = upload(geometry.edge())
        baseplate = upload(MeshBuilder().box(0f, -t - 0.0125f, 0f, 0.20f, 0.025f, 0.16f).build())
        riser = upload(MeshBuilder().box(0f, -t - 0.006f, 0f, 0.215f, 0.012f, 0.175f).build())
        hanger = upload(MeshBuilder().box(0f, -t - 0.055f, 0f, 0.07f, 0.06f, 0.34f).box(0f, -t - 0.035f, 0f, 0.05f, 0.03f, 0.08f).build())
        axle = upload(MeshBuilder().box(0f, BoardLayout.AXLE_Y, 0f, 0.022f, 0.022f, 2 * BoardLayout.WHEEL_Z + BoardLayout.WHEEL_WIDTH).build())
        wheel = upload(MeshBuilder().cylinderZ(BoardLayout.WHEEL_RADIUS, BoardLayout.WHEEL_WIDTH, 24).build())
        ground = upload(MeshBuilder().planeY(0f, 0f, 0f, 60f, 60f).build())
        unitPlane = upload(MeshBuilder().planeY(0f, 0f, 0f, 1f, 1f).build())
        sky = upload(MeshBuilder().ndcQuad(0.999f).build())

        texWhite = texture(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }, repeat = false)
        texShadow = texture(TextureFactory.shadow(), repeat = false)
        applied = null
        texGrip = 0; texDeck = 0; texGround = 0; texSky = 0; texWheel = 0

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        if (failed) return
        GLES20.glViewport(0, 0, width, height)
        aspect = if (height > 0) width.toFloat() / height else 1.6f
        val fov = if (camera == CameraMode.GAME) 42f else 36f
        Matrix.perspectiveM(proj, 0, fov, aspect, 0.1f, 90f)
    }

    private fun applyLoadout(l: BoardLoadout) {
        val old = intArrayOf(texGrip, texDeck, texGround, texSky, texWheel).filter { it != 0 }
        if (old.isNotEmpty()) GLES20.glDeleteTextures(old.size, old.toIntArray(), 0)
        theme = ThemeSpec.of(l.theme)
        texGrip = texture(TextureFactory.gripTop(l), repeat = false)
        texDeck = texture(TextureFactory.deckBottom(l), repeat = false)
        texGround = texture(TextureFactory.ground(theme), repeat = true)
        texSky = texture(TextureFactory.sky(theme), repeat = false)
        texWheel = texture(wheelTexture(l), repeat = false)
        applied = l
    }

    override fun onDrawFrame(gl: GL10?) {
        if (failed) {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }
        try {
            drawFrame()
        } catch (e: Throwable) {
            fail("frame", e)
        }
    }

    private fun drawFrame() {
        val now = SystemClock.elapsedRealtime()
        val l = loadout
        if (l != applied) applyLoadout(l)
        val pose = try { poseProvider(now) } catch (e: Exception) { IDLE_POSE }

        val hz = theme.horizon
        GLES20.glClearColor(Color.red(hz) / 255f, Color.green(hz) / 255f, Color.blue(hz) / 255f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        setupCamera(now)
        GLES20.glUseProgram(program)
        GLES20.glUniform3f(uLight, 0.35f, 0.9f, 0.55f)
        GLES20.glUniform3f(uCam, eye[0], eye[1], eye[2])
        GLES20.glUniform3f(uFogColor, Color.red(hz) / 255f, Color.green(hz) / 255f, Color.blue(hz) / 255f)

        // Sky (screen-space, no depth write).
        GLES20.glDepthMask(false)
        GLES20.glUniform2f(uFog, 900f, 1000f)
        drawRaw(sky, identity, identity, texSky, Color.WHITE, unlit = 1f)
        GLES20.glDepthMask(true)

        // Ground scrolls opposite to the riding direction (regular rides towards -X, goofy towards +X).
        GLES20.glUniform2f(uFog, 7f, 28f)
        val moveDir = if (stance == Stance.REGULAR) -1f else 1f
        val tile = 2f
        val scroll = (moveDir * pose.distance / tile) % 1f
        draw(ground, identity, texGround, Color.WHITE, uvScaleU = 30f, uvScaleV = 30f, uvOffU = scroll)

        // Board transform: lift so the lowest contact point never sinks below the ground.
        pose.rotation.normalized().toMatrix(rot, 0)
        var minY = BoardLayout.AXLE_Y - BoardLayout.WHEEL_RADIUS
        val q = pose.rotation
        for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val c = q.rotate(Vec3(sx * BoardLayout.TRUCK_X, BoardLayout.AXLE_Y, sz * BoardLayout.WHEEL_Z))
            minY = min(minY, c.y - BoardLayout.WHEEL_RADIUS)
        }
        for (p in contactPoints) minY = min(minY, q.rotate(p).y)
        val lift = max(BoardLayout.RIDE_HEIGHT + pose.height, -minY + 0.003f)
        Matrix.setIdentityM(tmp, 0)
        Matrix.translateM(tmp, 0, 0f, lift, 0f)
        Matrix.multiplyMM(board, 0, tmp, 0, rot, 0)

        // Contact shadow (+ optional LED glow), blended on the ground, rotated with the board yaw.
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glDepthMask(false)
        val yawDeg = Math.toDegrees(q.twistAngle(Vec3.Y).toDouble()).toFloat()
        val air = (lift - BoardLayout.RIDE_HEIGHT).coerceAtLeast(0f)
        val spread = 1f + air * 0.35f
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        planeModel(yawDeg, 2.15f * spread, 0.78f * spread, 0.004f)
        draw(unitPlane, part, texShadow, Color.BLACK, alpha = 0.62f * (1f / (1f + air * 1.4f)), unlit = 1f)
        if (l.accessory == "acc_glow") {
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            planeModel(yawDeg, 2.8f * spread, 1.3f * spread, 0.006f)
            val glow = CustomizationCatalog.item("acc_glow")?.colors?.firstOrNull()?.toInt() ?: 0xFF3DD6FF.toInt()
            draw(unitPlane, part, texShadow, glow, alpha = 0.55f / (1f + air * 1.2f), unlit = 1f)
        }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        // Deck.
        val deckColor = colorOf(l.deckColor, 0xFFC6FF3D.toInt())
        draw(deckTop, board, texGrip, Color.WHITE)
        draw(deckBottom, board, texDeck, Color.WHITE)
        draw(deckEdge, board, texWhite, blend(deckColor, 0xFFC9A877.toInt(), 0.55f))

        // Trucks + wheels.
        val truck = colorOf(l.trucks, 0xFFB8BCC4.toInt())
        val riserColor = if (l.accessory == "acc_risers") colorOf("acc_risers", 0xFFFF4D5A.toInt()) else 0
        val spin = -pose.distance / BoardLayout.WHEEL_RADIUS * 57.29578f
        for (sx in listOf(-1f, 1f)) {
            translated(board, sx * BoardLayout.TRUCK_X, 0f, 0f, part)
            if (riserColor != 0) draw(riser, part, texWhite, riserColor)
            draw(baseplate, part, texWhite, darken(truck, 0.75f))
            draw(hanger, part, texWhite, truck)
            draw(axle, part, texWhite, darken(truck, 0.6f))
            for (sz in listOf(-1f, 1f)) {
                translated(board, sx * BoardLayout.TRUCK_X, BoardLayout.AXLE_Y, sz * BoardLayout.WHEEL_Z, tmp)
                Matrix.rotateM(tmp, 0, spin, 0f, 0f, 1f)
                draw(wheel, tmp, texWheel, Color.WHITE)
            }
        }
    }

    private fun setupCamera(now: Long) {
        val (ex, ey, ez, ty) = when (camera) {
            CameraMode.GAME -> arrayOf(0f, 1.75f, 2.9f, 0.32f)
            CameraMode.SHOWCASE -> arrayOf(1.55f, 1.25f, 2.55f, 0.26f)
            CameraMode.SPIN -> {
                val a = now / 1000f * 0.35f
                val r = 2.98f
                arrayOf(r * sin(a), 1.25f, r * cos(a), 0.26f)
            }
        }
        val minAspect = if (camera == CameraMode.GAME) 1.7f else 1.45f
        val k = max(1f, minAspect / aspect)
        eye[0] = ex * k; eye[1] = (ey - ty) * k + ty; eye[2] = ez * k
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], 0f, ty, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
    }

    private fun planeModel(yawDeg: Float, sx: Float, sz: Float, y: Float) {
        Matrix.setIdentityM(part, 0)
        Matrix.translateM(part, 0, 0f, y, 0f)
        Matrix.rotateM(part, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(part, 0, sx, 1f, sz)
    }

    private fun translated(base: FloatArray, x: Float, y: Float, z: Float, out: FloatArray) {
        System.arraycopy(base, 0, out, 0, 16)
        Matrix.translateM(out, 0, x, y, z)
    }

    private fun draw(
        m: GpuMesh, model: FloatArray, tex: Int, color: Int, alpha: Float = 1f, unlit: Float = 0f,
        uvScaleU: Float = 1f, uvScaleV: Float = 1f, uvOffU: Float = 0f,
    ) {
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        drawRaw(m, mvp, model, tex, color, alpha, unlit, uvScaleU, uvScaleV, uvOffU)
    }

    private fun drawRaw(
        m: GpuMesh, mvpM: FloatArray, model: FloatArray, tex: Int, color: Int, alpha: Float = 1f, unlit: Float = 0f,
        uvScaleU: Float = 1f, uvScaleV: Float = 1f, uvOffU: Float = 0f,
    ) {
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpM, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniform4f(uUvXform, uvScaleU, uvScaleV, uvOffU, 0f)
        GLES20.glUniform4f(uColor, Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f, alpha * Color.alpha(color) / 255f)
        GLES20.glUniform1f(uUnlit, unlit)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glUniform1i(uTex, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, m.vbo)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 32, 12)
        GLES20.glEnableVertexAttribArray(aUv)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 32, 24)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.ibo)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, m.count, GLES20.GL_UNSIGNED_SHORT, 0)
    }

    private fun upload(d: MeshData): GpuMesh {
        val ids = IntArray(2)
        GLES20.glGenBuffers(2, ids, 0)
        val vb = ByteBuffer.allocateDirect(d.vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(d.vertices).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, d.vertices.size * 4, vb, GLES20.GL_STATIC_DRAW)
        val ib = ByteBuffer.allocateDirect(d.indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(d.indices).position(0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ids[1])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, d.indices.size * 2, ib, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        return GpuMesh(ids[0], ids[1], d.indices.size)
    }

    private fun texture(bmp: Bitmap, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
        return ids[0]
    }

    private fun wheelTexture(l: BoardLoadout): Bitmap {
        val s = 64
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val wheelColor = colorOf(l.wheels, 0xFFF4F1EA.toInt())
        c.drawColor(wheelColor)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = darken(wheelColor, 0.82f); c.drawCircle(s / 2f, s / 2f, s * 0.40f, p)
        p.color = 0xFF3A3D44.toInt(); c.drawCircle(s / 2f, s / 2f, s * 0.22f, p)
        p.color = 0xFFC6FF3D.toInt(); c.drawRect(s / 2f - 3f, s * 0.06f, s / 2f + 3f, s * 0.26f, p)
        return bmp
    }

    private fun buildProgram(vs: String, fs: String): Int {
        fun shader(type: Int, src: String): Int {
            val sh = GLES20.glCreateShader(type)
            GLES20.glShaderSource(sh, src)
            GLES20.glCompileShader(sh)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) Log.e(TAG, "shader: " + GLES20.glGetShaderInfoLog(sh))
            return sh
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.e(TAG, "link: " + GLES20.glGetProgramInfoLog(p))
            GLES20.glDeleteProgram(p)
            return 0
        }
        return p
    }

    companion object {
        private const val TAG = "BoardRenderer"
        val IDLE_POSE = BoardPose(Quat.IDENTITY, 0f, AnimPhase.RIDING, null, 0f, 0f, 1f)

        fun colorOf(id: String, fallback: Int): Int = CustomizationCatalog.item(id)?.colors?.firstOrNull()?.toInt() ?: fallback

        fun darken(c: Int, f: Float): Int = Color.argb(Color.alpha(c), (Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

        fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
            (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
            (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
            (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt(),
        )

        private const val VS = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            uniform vec4 uUvXform;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            varying vec3 vNormal;
            varying vec2 vUv;
            varying vec3 vWorld;
            void main() {
                vec4 w = uModel * vec4(aPos, 1.0);
                vWorld = w.xyz;
                vNormal = (uModel * vec4(aNormal, 0.0)).xyz;
                vUv = aUv * uUvXform.xy + vec2(uUvXform.z, 0.0);
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val FS = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec4 uColor;
            uniform vec3 uLightDir;
            uniform vec3 uCamPos;
            uniform vec3 uFogColor;
            uniform vec2 uFog;
            uniform float uUnlit;
            varying vec3 vNormal;
            varying vec2 vUv;
            varying vec3 vWorld;
            void main() {
                vec4 base = uColor * texture2D(uTex, vUv);
                vec3 n = normalize(vNormal);
                vec3 l = normalize(uLightDir);
                float diff = max(dot(n, l), 0.0);
                vec3 v = normalize(uCamPos - vWorld);
                float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0);
                vec3 h = normalize(l + v);
                float spec = pow(max(dot(n, h), 0.0), 24.0) * 0.18;
                vec3 lit = base.rgb * (0.36 + 0.74 * diff) + vec3(rim * 0.16 + spec);
                vec3 col = mix(lit, base.rgb, uUnlit);
                float d = length(uCamPos - vWorld);
                float f = smoothstep(uFog.x, uFog.y, d);
                gl_FragColor = vec4(mix(col, uFogColor, f * (1.0 - uUnlit)), base.a);
            }
        """
    }
}

/** RGBA8888 + depth, 4x MSAA when available, with graceful fallbacks. */
class SafeConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val es2 = 4 // EGL_OPENGL_ES2_BIT
        val attempts = listOf(
            intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, es2, EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 4, EGL10.EGL_NONE),
            intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, es2, EGL10.EGL_NONE),
            intArrayOf(EGL10.EGL_RED_SIZE, 5, EGL10.EGL_GREEN_SIZE, 6, EGL10.EGL_BLUE_SIZE, 5, EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, es2, EGL10.EGL_NONE),
            // Last resort: any ES 2.0 config (no depth requirement).
            intArrayOf(EGL10.EGL_RENDERABLE_TYPE, es2, EGL10.EGL_NONE),
        )
        for (a in attempts) {
            val num = IntArray(1)
            if (egl.eglChooseConfig(display, a, null, 0, num) && num[0] > 0) {
                val configs = arrayOfNulls<EGLConfig>(num[0])
                if (egl.eglChooseConfig(display, a, configs, num[0], num)) configs.firstOrNull { it != null }?.let { return it }
            }
        }
        throw IllegalArgumentException("No suitable EGL config")
    }
}
