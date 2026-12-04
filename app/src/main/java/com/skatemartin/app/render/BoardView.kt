package com.skatemartin.app.render

import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.skatemartin.engine.core.Stance
import com.skatemartin.engine.detection.TrickId
import com.skatemartin.engine.game.BoardLoadout
import com.skatemartin.engine.physics.BoardAnimator
import com.skatemartin.engine.physics.BoardPose

/**
 * Compose wrapper around a GLSurfaceView running [BoardRenderer]. Falls back to [BoardFallback2D] when OpenGL is
 * not available in this runtime or the GL renderer reports an error, so the board area is never left empty.
 */
@Composable
fun BoardView(
    poseProvider: (Long) -> BoardPose,
    loadout: BoardLoadout,
    stance: Stance,
    modifier: Modifier = Modifier,
    camera: CameraMode = CameraMode.GAME,
) {
    var glFailed by remember { mutableStateOf(!RenderSupport.glAvailable) }
    if (glFailed) {
        // Static frame in JVM test runtimes (no GL there); animated on a device whose GL renderer failed.
        BoardFallback2D(poseProvider, loadout, camera, modifier, animate = RenderSupport.glAvailable)
        return
    }
    val renderer = remember(camera) { BoardRenderer(camera) }
    renderer.poseProvider = poseProvider
    renderer.loadout = loadout
    renderer.stance = stance
    renderer.onFailure = { Handler(Looper.getMainLooper()).post { glFailed = true } }
    val holder = remember { arrayOfNulls<GLSurfaceView>(1) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> holder[0]?.onPause()
                Lifecycle.Event.ON_RESUME -> holder[0]?.onResume()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    AndroidView(
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(SafeConfigChooser())
                preserveEGLContextOnPause = true
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                holder[0] = this
            }
        },
        modifier = modifier,
        onRelease = { it.onPause(); holder[0] = null },
    )
}

/**
 * Self-running board for menus, the trick index and customization: plays [tricks] in a loop
 * (or idles when empty). Thread-safe: called from the GL thread, commands from the UI thread.
 */
class DemoBoard(stance: Stance = Stance.REGULAR, private var tricks: List<TrickId> = emptyList(), private val periodMs: Long = 2600L) {
    private val animator = BoardAnimator(stance)
    private var nextMs = 0L
    private var index = 0

    @Synchronized
    fun setTricks(list: List<TrickId>, nowMs: Long, immediate: Boolean = true) {
        tricks = list
        index = 0
        nextMs = if (immediate) nowMs else nowMs + periodMs
    }

    @Synchronized
    fun setStance(s: Stance) { animator.stance = s }

    @Synchronized
    fun play(t: TrickId, nowMs: Long) {
        animator.playDemo(t, nowMs)
        nextMs = nowMs + periodMs
    }

    @Synchronized
    fun pose(nowMs: Long): BoardPose {
        if (tricks.isNotEmpty() && nowMs >= nextMs) {
            animator.playDemo(tricks[index % tricks.size], nowMs)
            index++
            nextMs = nowMs + periodMs
        }
        return animator.update(nowMs, null)
    }
}
