package ir.miladmedia.namacam.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLSurfaceView

class CameraGLSurfaceView(
    context: Context,
    onSurfaceTextureReady: (SurfaceTexture) -> Unit
) : GLSurfaceView(context) {

    val renderer: CameraGLRenderer

    init {
        setEGLContextClientVersion(2)
        renderer = CameraGLRenderer(
            onSurfaceTextureReady = onSurfaceTextureReady,
            requestRender = { requestRender() }
        )
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }
}
