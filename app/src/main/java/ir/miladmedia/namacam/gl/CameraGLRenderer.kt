package ir.miladmedia.namacam.gl

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import ir.miladmedia.namacam.model.ColorProfile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig as KhronosEglConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max

class CameraGLRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val requestRender: () -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var colorProfile: ColorProfile = ColorProfile.GCAM_NATURAL
    @Volatile var shadowLiftExtra: Float = 0.0f
    @Volatile var portraitActive: Boolean = false
    @Volatile var portraitStrength: Float = 0.65f
    @Volatile var portraitFocusX: Float = 0.5f
    @Volatile var portraitFocusY: Float = 0.42f
    @Volatile var cinemaLetterboxRatio: Float = 0.0f // 0 = disabled, else e.g. 2.39f

    @Volatile private var streamWidth: Int = 1440
    @Volatile private var streamHeight: Int = 1080
    @Volatile private var viewWidth: Int = 1080
    @Volatile private var viewHeight: Int = 1440
    @Volatile private var sensorOrientation: Int = 90
    @Volatile private var isFrontCamera: Boolean = false

    private var oesTextureId: Int = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val stMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var programId: Int = 0
    private var aPositionLoc: Int = 0
    private var aTexCoordLoc: Int = 0
    private var uStMatrixLoc: Int = 0
    private var uMvpMatrixLoc: Int = 0
    private var uTexLoc: Int = 0

    // Shader uniforms
    private var uSaturationLoc: Int = 0
    private var uContrastLoc: Int = 0
    private var uWarmthLoc: Int = 0
    private var uTintLoc: Int = 0
    private var uShadowsLoc: Int = 0
    private var uHighlightsLoc: Int = 0
    private var uTealOrangeLoc: Int = 0
    private var uVignetteLoc: Int = 0
    private var uGrainLoc: Int = 0
    private var uMonoModeLoc: Int = 0
    private var uTimeLoc: Int = 0
    private var uPortraitLoc: Int = 0
    private var uFocusLoc: Int = 0
    private var uTexelSizeLoc: Int = 0
    private var uLetterboxLoc: Int = 0

    // Optional EGL surface for baking Cinema LUTs directly into recorded MP4
    private val encoderLock = Any()
    private var encoderSurface: EGLSurface? = null
    private var encoderWidth: Int = 0
    private var encoderHeight: Int = 0
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null

    private val quadVertices: FloatBuffer = ByteBuffer.allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(
                floatArrayOf(
                    -1f, -1f, 0f, 0f,
                     1f, -1f, 1f, 0f,
                    -1f,  1f, 0f, 1f,
                     1f,  1f, 1f, 1f
                )
            )
            position(0)
        }

    fun updateStreamGeometry(width: Int, height: Int, sensorOrient: Int, isFront: Boolean) {
        streamWidth = max(1, width)
        streamHeight = max(1, height)
        sensorOrientation = sensorOrient
        isFrontCamera = isFront
    }

    fun attachEncoderSurface(surface: Surface, width: Int, height: Int): Boolean {
        synchronized(encoderLock) {
            return try {
                if (eglDisplay == EGL14.EGL_NO_DISPLAY || eglConfig == null) return false
                detachEncoderSurfaceLocked()
                val attribs = intArrayOf(EGL14.EGL_NONE)
                encoderSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, attribs, 0)
                encoderWidth = width
                encoderHeight = height
                encoderSurface != null && encoderSurface != EGL14.EGL_NO_SURFACE
            } catch (_: Exception) {
                encoderSurface = null
                false
            }
        }
    }

    fun detachEncoderSurface() {
        synchronized(encoderLock) {
            detachEncoderSurfaceLocked()
        }
    }

    private fun detachEncoderSurfaceLocked() {
        encoderSurface?.let {
            if (it != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglDestroySurface(eglDisplay, it)
            }
        }
        encoderSurface = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: KhronosEglConfig?) {
        eglDisplay = EGL14.eglGetCurrentDisplay()
        eglContext = EGL14.eglGetCurrentContext()
        eglConfig = chooseEglConfig(eglDisplay)

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        oesTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        programId = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uStMatrixLoc = GLES20.glGetUniformLocation(programId, "uStMatrix")
        uMvpMatrixLoc = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uTexLoc = GLES20.glGetUniformLocation(programId, "sTexture")

        uSaturationLoc = GLES20.glGetUniformLocation(programId, "uSaturation")
        uContrastLoc = GLES20.glGetUniformLocation(programId, "uContrast")
        uWarmthLoc = GLES20.glGetUniformLocation(programId, "uWarmth")
        uTintLoc = GLES20.glGetUniformLocation(programId, "uTint")
        uShadowsLoc = GLES20.glGetUniformLocation(programId, "uShadows")
        uHighlightsLoc = GLES20.glGetUniformLocation(programId, "uHighlights")
        uTealOrangeLoc = GLES20.glGetUniformLocation(programId, "uTealOrange")
        uVignetteLoc = GLES20.glGetUniformLocation(programId, "uVignette")
        uGrainLoc = GLES20.glGetUniformLocation(programId, "uGrain")
        uMonoModeLoc = GLES20.glGetUniformLocation(programId, "uMonoMode")
        uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")
        uPortraitLoc = GLES20.glGetUniformLocation(programId, "uPortraitStrength")
        uFocusLoc = GLES20.glGetUniformLocation(programId, "uFocusPoint")
        uTexelSizeLoc = GLES20.glGetUniformLocation(programId, "uTexelSize")
        uLetterboxLoc = GLES20.glGetUniformLocation(programId, "uLetterboxBar")

        val st = SurfaceTexture(oesTextureId)
        surfaceTexture = st
        st.setOnFrameAvailableListener { requestRender() }
        onSurfaceTextureReady(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = max(1, width)
        viewHeight = max(1, height)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        try {
            st.updateTexImage()
            st.getTransformMatrix(stMatrix)
        } catch (_: Exception) {
            return
        }

        // Compute aspect-correct MVP so the camera feed is NEVER stretched/warped
        computeAspectMatrix(viewWidth, viewHeight, mvpMatrix)
        drawQuad(viewWidth, viewHeight, applyLetterbox = true)

        // If Cinema Video Recording is active with EGL surface, render frame into MediaCodec/MediaRecorder
        synchronized(encoderLock) {
            val encSurf = encoderSurface
            if (encSurf != null && encSurf != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) {
                val prevDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
                val prevRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
                if (EGL14.eglMakeCurrent(eglDisplay, encSurf, encSurf, eglContext)) {
                    computeAspectMatrix(encoderWidth, encoderHeight, mvpMatrix)
                    drawQuad(encoderWidth, encoderHeight, applyLetterbox = true)
                    EGLExt.eglPresentationTimeANDROID(eglDisplay, encSurf, st.timestamp)
                    EGL14.eglSwapBuffers(eglDisplay, encSurf)
                    EGL14.eglMakeCurrent(eglDisplay, prevDraw, prevRead, eglContext)
                }
            }
        }
    }

    private fun computeAspectMatrix(targetW: Int, targetH: Int, outMatrix: FloatArray) {
        Matrix.setIdentityM(outMatrix, 0)
        // Sensor stream is usually landscape (e.g. 1440x1080), rotated 90/270 in portrait
        val isRotated = (sensorOrientation == 90 || sensorOrientation == 270)
        val effStreamW = if (isRotated) streamHeight.toFloat() else streamWidth.toFloat()
        val effStreamH = if (isRotated) streamWidth.toFloat() else streamHeight.toFloat()
        val streamAspect = effStreamW / effStreamH.coerceAtLeast(1f)
        val viewAspect = targetW.toFloat() / targetH.toFloat().coerceAtLeast(1f)

        // Fit-center / center-crop without distortion
        if (viewAspect > streamAspect) {
            val scaleX = streamAspect / viewAspect
            Matrix.scaleM(outMatrix, 0, scaleX, 1f, 1f)
        } else {
            val scaleY = viewAspect / streamAspect
            Matrix.scaleM(outMatrix, 0, 1f, scaleY, 1f)
        }
    }

    private fun drawQuad(targetW: Int, targetH: Int, applyLetterbox: Boolean) {
        GLES20.glViewport(0, 0, targetW, targetH)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        GLES20.glUseProgram(programId)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniform1i(uTexLoc, 0)

        GLES20.glUniformMatrix4fv(uStMatrixLoc, 1, false, stMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)

        val p = colorProfile
        GLES20.glUniform1f(uSaturationLoc, p.saturation)
        GLES20.glUniform1f(uContrastLoc, p.contrast)
        GLES20.glUniform1f(uWarmthLoc, p.warmth)
        GLES20.glUniform1f(uTintLoc, p.tint)
        GLES20.glUniform1f(uShadowsLoc, (p.shadowsLift + shadowLiftExtra).coerceIn(0f, 0.35f))
        GLES20.glUniform1f(uHighlightsLoc, p.highlightsRoll)
        GLES20.glUniform1f(uTealOrangeLoc, p.tealOrange)
        GLES20.glUniform1f(uVignetteLoc, p.vignette)
        GLES20.glUniform1f(uGrainLoc, p.grain)
        GLES20.glUniform1i(uMonoModeLoc, p.monoMode)
        GLES20.glUniform1f(uTimeLoc, ((System.nanoTime() / 1_000_000L) % 10000L) / 1000f)

        val bokeh = if (portraitActive) portraitStrength else 0f
        GLES20.glUniform1f(uPortraitLoc, bokeh)
        GLES20.glUniform2f(uFocusLoc, portraitFocusX, 1.0f - portraitFocusY)
        GLES20.glUniform2f(uTexelSizeLoc, 1f / targetW.toFloat(), 1f / targetH.toFloat())

        // Cinema letterbox calculation in portrait/landscape normalized Y
        val barFraction = if (applyLetterbox && cinemaLetterboxRatio > 0f) {
            val viewAspect = targetW.toFloat() / targetH.toFloat().coerceAtLeast(1f)
            val targetAspect = if (targetW < targetH) 1f / cinemaLetterboxRatio else cinemaLetterboxRatio
            if (cinemaLetterboxRatio > 1.85f && targetW < targetH) {
                // Cinematic widescreen framing inside portrait preview
                0.16f * ((cinemaLetterboxRatio - 1.77f) / 0.62f).coerceIn(0.2f, 1.0f)
            } else if (viewAspect < targetAspect) {
                ((1f - (viewAspect / targetAspect)) * 0.5f).coerceIn(0f, 0.35f)
            } else 0f
        } else 0f
        GLES20.glUniform1f(uLetterboxLoc, barFraction)

        quadVertices.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

        quadVertices.position(2)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
    }

    private fun chooseEglConfig(display: EGLDisplay): EGLConfig? {
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, numConfigs, 0)
        return configs[0]
    }

    private fun buildProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uMvpMatrix;
            uniform mat4 uStMatrix;
            varying vec2 vTexCoord;
            varying vec2 vScreenPos;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vTexCoord = (uStMatrix * aTexCoord).xy;
                vScreenPos = aTexCoord.xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES sTexture;
            varying vec2 vTexCoord;
            varying vec2 vScreenPos;

            uniform float uSaturation;
            uniform float uContrast;
            uniform float uWarmth;
            uniform float uTint;
            uniform float uShadows;
            uniform float uHighlights;
            uniform float uTealOrange;
            uniform float uVignette;
            uniform float uGrain;
            uniform int uMonoMode;
            uniform float uTime;

            uniform float uPortraitStrength;
            uniform vec2 uFocusPoint;
            uniform vec2 uTexelSize;
            uniform float uLetterboxBar;

            float rand(vec2 co) {
                return fract(sin(dot(co.xy, vec2(12.9898, 78.233))) * 43758.5453);
            }

            vec3 sampleWithBokeh(vec2 uv) {
                vec3 center = texture2D(sTexture, uv).rgb;
                if (uPortraitStrength <= 0.02) return center;

                float dist = distance(vScreenPos, uFocusPoint);
                float blurMask = smoothstep(0.16, 0.52, dist) * uPortraitStrength;
                if (blurMask <= 0.02) return center;

                float radius = blurMask * 10.0;
                vec3 acc = center;
                float total = 1.0;
                vec2 step1 = uTexelSize * radius;
                vec2 offsets[8];
                offsets[0] = vec2( 1.0,  0.0);
                offsets[1] = vec2(-1.0,  0.0);
                offsets[2] = vec2( 0.0,  1.0);
                offsets[3] = vec2( 0.0, -1.0);
                offsets[4] = vec2( 0.7,  0.7);
                offsets[5] = vec2(-0.7,  0.7);
                offsets[6] = vec2( 0.7, -0.7);
                offsets[7] = vec2(-0.7, -0.7);

                for (int i = 0; i < 8; i++) {
                    vec3 s = texture2D(sTexture, clamp(uv + offsets[i] * step1, 0.002, 0.998)).rgb;
                    acc += s;
                    total += 1.0;
                }
                return acc / total;
            }

            void main() {
                if (uLetterboxBar > 0.001 && (vScreenPos.y < uLetterboxBar || vScreenPos.y > (1.0 - uLetterboxBar))) {
                    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                    return;
                }

                vec3 col = sampleWithBokeh(vTexCoord);
                float lum = dot(col, vec3(0.299, 0.587, 0.114));

                // Shadows lift & highlight roll-off (GCam HDR+ look)
                col += uShadows * (1.0 - lum) * (1.0 - lum);
                col -= uHighlights * lum * lum * 0.25;

                // Warmth & Tint
                col.r += uWarmth * 0.12;
                col.b -= uWarmth * 0.12;
                col.g -= uTint * 0.10;

                // Hollywood Teal & Orange split-tone
                if (uTealOrange > 0.01) {
                    vec3 teal = vec3(0.0, 0.25, 0.34);
                    vec3 orange = vec3(0.36, 0.18, 0.0);
                    float shadowWeight = (1.0 - smoothstep(0.0, 0.55, lum)) * uTealOrange * 0.45;
                    float highWeight = smoothstep(0.35, 1.0, lum) * uTealOrange * 0.35;
                    col = mix(col, col + teal - vec3(0.10), shadowWeight);
                    col = mix(col, col + orange - vec3(0.08), highWeight);
                }

                // Contrast
                col = (col - 0.5) * uContrast + 0.5;

                // Saturation
                float gray = dot(col, vec3(0.299, 0.587, 0.114));
                col = mix(vec3(gray), col, uSaturation);

                // Mono / Sepia / Cyber modes
                if (uMonoMode == 1) {
                    col = vec3(gray);
                } else if (uMonoMode == 2) {
                    col = vec3(gray * 1.12, gray * 0.94, gray * 0.72);
                } else if (uMonoMode == 3) {
                    col = vec3(col.r * 0.70, col.g * 1.12, col.b * 0.85);
                }

                // Vignette
                if (uVignette > 0.01) {
                    float d = distance(vScreenPos, vec2(0.5, 0.5));
                    float vig = smoothstep(0.35, 0.85, d) * uVignette;
                    col *= (1.0 - vig);
                }

                // Subtle film grain
                if (uGrain > 0.01) {
                    float n = (rand(vScreenPos * 512.0 + uTime) - 0.5) * uGrain * 0.12;
                    col += n;
                }

                gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}
