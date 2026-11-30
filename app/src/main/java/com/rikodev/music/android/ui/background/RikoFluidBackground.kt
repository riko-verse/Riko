package com.rikodev.music.android.ui.background

import android.opengl.GLSurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Root procedural silk background for RIKO Music (v13 — Pure-Code Lavender & Royal Purple).
 *  - 100% pure-code OpenGL ES 2.0 procedural silk (ZERO PNG/bitmap textures, 0 KB texture RAM).
 *  - Calm static browse background using RENDERMODE_WHEN_DIRTY (0% idle GPU & battery drain),
 *    morphing smoothly over ~600ms when switching between Dark and Light modes.
 */
@Composable
fun RikoFluidBackground(
    state: RikoFluidState,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var glSurfaceView by remember { mutableStateOf<GLSurfaceView?>(null) }

    val renderer = remember {
        RikoSilk3DRenderer(
            initialThemeMix = if (state.themeMode == FluidThemeMode.LIGHT) 1f else 0f,
            requestRenderCallback = { glSurfaceView?.requestRender() }
        )
    }

    // Sync theme target & wake on-demand renderer only when theme switches
    SideEffect {
        val isLight = state.themeMode == FluidThemeMode.LIGHT
        val nextMix = if (isLight) 1f else 0f
        if (renderer.targetThemeMix != nextMix) {
            renderer.targetThemeMix = nextMix
            glSurfaceView?.requestRender()
        }
    }

    LaunchedEffect(state.themeMode, glSurfaceView) {
        glSurfaceView?.requestRender()
    }

    // Lifecycle auto-pause / instant zero-flicker resume
    DisposableEffect(lifecycleOwner, glSurfaceView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    glSurfaceView?.onResume()
                    glSurfaceView?.requestRender()
                }
                Lifecycle.Event.ON_PAUSE -> glSurfaceView?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glSurfaceView?.onPause()
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { viewContext ->
            GLSurfaceView(viewContext).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 0, 0)
                preserveEGLContextOnPause = true
                setZOrderOnTop(false)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }.also {
                glSurfaceView = it
                it.requestRender()
            }
        }
    )
}
