package com.rikodev.music.android.ui.background

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

/**
 * RIKO Procedural Lavender Silk OpenGL ES 2.0 Renderer (v13 — Calm Static + On-Demand Morph).
 *  - ZERO bitmap textures (0 KB texture RAM, 100% analytical GLSL math).
 *  - Runs in RENDERMODE_WHEN_DIRTY: renders once when settled (0% idle GPU & battery drain),
 *    and smoothly animates for ~650ms only during Dark <-> Light theme switches.
 */
internal class RikoSilk3DRenderer(
    initialThemeMix: Float = 0f,
    private val requestRenderCallback: () -> Unit = {}
) : GLSurfaceView.Renderer {

    @Volatile var targetThemeMix: Float = initialThemeMix
    @Volatile var targetAudioEnergy: Float = 0f
    @Volatile var targetPigmentAmount: Float = 0f
    @Volatile var targetPrimaryR: Float = 0.55f
    @Volatile var targetPrimaryG: Float = 0.36f
    @Volatile var targetPrimaryB: Float = 0.96f
    @Volatile var targetSecondaryR: Float = 0.65f
    @Volatile var targetSecondaryG: Float = 0.55f
    @Volatile var targetSecondaryB: Float = 0.98f

    private var curThemeMix = initialThemeMix
    private var lastFrameMs = 0L
    private var viewportAspect = 0.46f

    private var program = 0
    private var posLoc = -1
    private var aspectLoc = -1
    private var themeLoc = -1
    private var quadVbo = 0

    fun triggerTouchImpulse(normX: Float, normY: Float, strength: Float = 1.0f) {
        // Intentionally calm/static on browse screens for distraction-free reading.
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0.022f, 0.014f, 0.046f, 1.0f)

        program = createProgram(
            RikoFluidShaders.FLUID_VERTEX_SHADER,
            RikoFluidShaders.FLUID_FRAGMENT_SHADER
        )
        posLoc = GLES20.glGetAttribLocation(program, "aPos")
        aspectLoc = GLES20.glGetUniformLocation(program, "uAspect")
        themeLoc = GLES20.glGetUniformLocation(program, "uThemeMix")

        uploadQuadVbo()
        curThemeMix = targetThemeMix
        lastFrameMs = SystemClock.uptimeMillis()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
        viewportAspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
        lastFrameMs = now

        val target = targetThemeMix
        val delta = target - curThemeMix
        val isMorphing = abs(delta) > 0.002f
        if (isMorphing) {
            val themeK = (dt * 5.2f).coerceIn(0f, 1f) // ~600ms silky Dark <-> Light crossfade
            curThemeMix += delta * themeK
        } else {
            curThemeMix = target
        }

        GLES20.glUseProgram(program)
        GLES20.glUniform1f(aspectLoc, viewportAspect)
        GLES20.glUniform1f(themeLoc, curThemeMix)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        // Continue requesting frames ONLY while morphing between Dark and Light mode
        if (isMorphing) {
            requestRenderCallback()
        }
    }

    private fun uploadQuadVbo() {
        val buffers = IntArray(1)
        GLES20.glGenBuffers(1, buffers, 0)
        quadVbo = buffers[0]
        val quadData = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val quadBuf: FloatBuffer = ByteBuffer.allocateDirect(quadData.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().put(quadData)
        quadBuf.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, quadData.size * 4, quadBuf, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun createProgram(vSrc: String, fSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }
}
