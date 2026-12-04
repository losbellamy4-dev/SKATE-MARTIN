package com.skatemartin.app

import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skatemartin.app.ui.SkateNavHost
import com.skatemartin.app.ui.theme.SkateTheme
import com.skatemartin.engine.core.ScreenRotation

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = updateRotation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()
        updateRotation()
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        setContent {
            val loadout by vm.loadout.collectAsStateWithLifecycle()
            SkateTheme(loadout.theme) {
                SkateNavHost(vm)
            }
        }
    }

    /** The engine needs the real display rotation (landscape 90° or 270°) to map device axes. */
    private fun updateRotation() {
        val d: Display? = if (Build.VERSION.SDK_INT >= 30) {
            // getDisplay() throws if the context is not associated with a display: fall back to the default one.
            (try { display } catch (e: UnsupportedOperationException) { null })
                ?: getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
        val r = d?.rotation ?: Surface.ROTATION_90
        val deg = when (r) {
            Surface.ROTATION_0 -> 0
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            else -> 270
        }
        vm.setScreenRotation(ScreenRotation.fromDegrees(deg))
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        super.onDestroy()
    }
}
