package ir.miladmedia.namacam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import ir.miladmedia.namacam.gl.CameraGLRenderer
import ir.miladmedia.namacam.model.*
import ir.miladmedia.namacam.processing.*
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class CameraEngine(private val context: Context) : SensorEventListener {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val settings = CameraSettings(context)
    private val capabilities = HardwareCapabilities(cameraManager)

    private val _uiState = MutableStateFlow(
        CameraUiState(
            aspectRatio = settings.aspectRatio,
            cinemaAspectRatio = settings.cinemaAspectRatio,
            useFullSensorRes = settings.useFullSensorRes,
            hdrPlusEnabled = settings.hdrPlusEnabled,
            rawEnabled = settings.rawEnabled,
            colorProfile = settings.colorProfile,
            portraitIntensity = settings.portraitIntensity,
            gridType = settings.gridType,
            showLeveler = settings.showLeveler,
            showHistogram = settings.showHistogram,
            watermarkEnabled = settings.watermarkEnabled,
            isPersian = settings.isPersian
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private val sessionExecutor = Executors.newSingleThreadExecutor()

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var currentCharacteristics: CameraCharacteristics? = null
    private var sensorOrientation: Int = 90

    private var glRenderer: CameraGLRenderer? = null
    private var previewSurfaceTexture: SurfaceTexture? = null
    private var previewSurface: Surface? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var previewSize: Size = Size(1440, 1080)

    private var mediaRecorder: MediaRecorder? = null
    private var activeVideoFile: File? = null
    private var recordingTimerJob: Job? = null
    private var isCinemaEglRecording: Boolean = false

    // Pending photo capture callback
    private var onJpegCaptured: ((ByteArray) -> Unit)? = null
    private var onRawCaptured: ((android.hardware.camera2.DngCreator?, android.media.Image?) -> Unit)? = null
    private var lastCaptureResult: TotalCaptureResult? = null

    // Auto-Panorama tracking
    private val panoramaFrames = mutableListOf<Bitmap>()
    private var panoLastYawDeg: Float = 0f
    private var panoTotalYawDeg: Float = 0f
    private var panoHasAnchor: Boolean = false
    private var panoCaptureInFlight: Boolean = false
    private var lastGyroTsNs: Long = 0L

    // Timelapse
    private val timelapseFrames = mutableListOf<Bitmap>()
    private var timelapseJob: Job? = null

    init {
        val lenses = capabilities.availableLenses
        val defaultLens = lenses.firstOrNull { !it.isFront && it.shortBadge == "1x" }
            ?: lenses.firstOrNull { !it.isFront }
            ?: lenses.firstOrNull()
        _uiState.update {
            it.copy(
                lenses = lenses,
                activeLens = defaultLens,
                isoRange = defaultLens?.isoRange ?: Range(100, 3200),
                isSlowMoSupported = (defaultLens?.highSpeedFpsRanges?.isNotEmpty() == true),
                slowMoFps = defaultLens?.maxHighSpeedFps?.takeIf { fps -> fps >= 60 } ?: 120
            )
        }
    }

    fun attachRenderer(renderer: CameraGLRenderer, st: SurfaceTexture) {
        this.glRenderer = renderer
        this.previewSurfaceTexture = st
        syncRendererState()
        openActiveCamera()
    }

    fun start() {
        if (cameraThread == null) {
            cameraThread = HandlerThread("NamaCamCamera").also { it.start() }
            cameraHandler = Handler(cameraThread!!.looper)
        }
        registerSensors()
        if (previewSurfaceTexture != null && cameraDevice == null) {
            openActiveCamera()
        }
    }

    fun stop() {
        unregisterSensors()
        if (_uiState.value.isRecording) stopVideoRecording()
        if (_uiState.value.isPanoramaRunning) cancelPanorama()
        timelapseJob?.cancel()
        closeCamera()
        cameraThread?.quitSafely()
        cameraThread = null
        cameraHandler = null
    }

    private fun registerSensors() {
        val rot = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        rot?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        accel?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    private fun unregisterSensors() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val angle = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()
                val level = abs(angle) < 1.8f || abs(abs(angle) - 90f) < 1.8f
                _uiState.update { it.copy(deviceTiltDegrees = angle, isDeviceLevel = level) }
                if (_uiState.value.isPanoramaRunning) {
                    val az = event.values[2]
                    val pitchErr = Math.toDegrees(atan2(az.toDouble(), ay.toDouble())).toFloat()
                    _uiState.update { it.copy(panoramaTiltDegrees = pitchErr.coerceIn(-25f, 25f)) }
                }
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                if (_uiState.value.isPanoramaRunning) {
                    val rotMat = FloatArray(9)
                    val orient = FloatArray(3)
                    SensorManager.getRotationMatrixFromVector(rotMat, event.values)
                    SensorManager.getOrientation(rotMat, orient)
                    val yawDeg = Math.toDegrees(orient[0].toDouble()).toFloat()
                    handlePanoramaYaw(yawDeg)
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (_uiState.value.isPanoramaRunning) {
                    val now = event.timestamp
                    if (lastGyroTsNs != 0L) {
                        val dt = (now - lastGyroTsNs) / 1_000_000_000f
                        val dYaw = Math.toDegrees((event.values[1] * dt).toDouble()).toFloat()
                        handlePanoramaDelta(abs(dYaw))
                    }
                    lastGyroTsNs = now
                } else {
                    lastGyroTsNs = 0L
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun handlePanoramaYaw(yawDeg: Float) {
        if (!panoHasAnchor) {
            panoLastYawDeg = yawDeg
            panoHasAnchor = true
            return
        }
        var delta = yawDeg - panoLastYawDeg
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        if (abs(delta) >= 14f) {
            panoLastYawDeg = yawDeg
            handlePanoramaDelta(abs(delta))
        }
    }

    private fun handlePanoramaDelta(stepDeg: Float) {
        panoTotalYawDeg += stepDeg
        val progress = (panoTotalYawDeg / 140f).coerceIn(0f, 1f)
        _uiState.update { it.copy(panoramaProgress = progress) }
        if (!panoCaptureInFlight && panoramaFrames.size < 10) {
            panoCaptureInFlight = true
            scope.launch {
                val bmp = captureFastPreviewBitmap()
                if (bmp != null) {
                    panoramaFrames.add(bmp)
                    _uiState.update { it.copy(panoramaFramesCount = panoramaFrames.size) }
                }
                panoCaptureInFlight = false
                if (panoramaFrames.size >= 10 || panoTotalYawDeg >= 140f) {
                    finishPanorama()
                }
            }
        }
    }

    // =========================================================================
    // CAMERA OPEN & SESSION MANAGEMENT
    // =========================================================================

    @SuppressLint("MissingPermission")
    fun openActiveCamera() {
        val lens = _uiState.value.activeLens ?: return
        val handler = cameraHandler ?: return
        closeCamera()

        try {
            val chars = cameraManager.getCameraCharacteristics(lens.cameraId)
            currentCharacteristics = chars
            sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            val evRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-12, 12)
            _uiState.update {
                it.copy(
                    evRange = evRange,
                    isoRange = lens.isoRange,
                    focusRange = Range(0f, lens.minFocusDistance.coerceAtLeast(1f)),
                    zoomRatio = lens.virtualZoomRatio,
                    isSlowMoSupported = lens.highSpeedFpsRanges.isNotEmpty(),
                    slowMoFps = lens.maxHighSpeedFps.takeIf { fps -> fps >= 60 } ?: 120
                )
            }
            cameraManager.openCamera(lens.cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    cameraDevice = device
                    startPreviewSession()
                }
                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    if (cameraDevice == device) cameraDevice = null
                }
                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    if (cameraDevice == device) cameraDevice = null
                    showToast(if (_uiState.value.isPersian) "خطا در باز کردن دوربین ($error)" else "Camera error ($error)")
                }
            }, handler)
        } catch (e: Exception) {
            showToast(if (_uiState.value.isPersian) "عدم دسترسی به دوربین" else "Camera unavailable")
        }
    }

    private fun closeCamera() {
        try { captureSession?.close() } catch (_: Exception) {}
        captureSession = null
        try { cameraDevice?.close() } catch (_: Exception) {}
        cameraDevice = null
        try { jpegReader?.close() } catch (_: Exception) {}
        jpegReader = null
        try { rawReader?.close() } catch (_: Exception) {}
        rawReader = null
        try { previewSurface?.release() } catch (_: Exception) {}
        previewSurface = null
    }

    private fun selectOptimalPreviewSize(lens: LensInfo): Size {
        val chars = currentCharacteristics
        val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList() ?: listOf(Size(1440, 1080))
        val targetRatio = when (_uiState.value.mode) {
            CaptureMode.CINEMATIC, CaptureMode.VIDEO, CaptureMode.SLOW_MO, CaptureMode.TIMELAPSE -> 16f / 9f
            else -> _uiState.value.aspectRatio.ratioFloat.coerceAtMost(16f / 9f)
        }
        val suitable = sizes.filter { it.width in 960..1920 && it.height >= 720 }
            .ifEmpty { sizes.filter { it.width <= 1920 } }
            .ifEmpty { sizes }
        return suitable.minByOrNull { s ->
            val r = s.width.toFloat() / s.height.toFloat().coerceAtLeast(1f)
            abs(r - targetRatio) * 10f - (s.width / 1000f)
        } ?: Size(1440, 1080)
    }

    private fun startPreviewSession() {
        val device = cameraDevice ?: return
        val st = previewSurfaceTexture ?: return
        val lens = _uiState.value.activeLens ?: return
        val handler = cameraHandler ?: return

        previewSize = selectOptimalPreviewSize(lens)
        st.setDefaultBufferSize(previewSize.width, previewSize.height)
        previewSurface = Surface(st)

        glRenderer?.updateStreamGeometry(previewSize.width, previewSize.height, sensorOrientation, lens.isFront)
        _uiState.update {
            it.copy(previewStreamWidth = previewSize.width, previewStreamHeight = previewSize.height)
        }

        val photoSize = lens.getBestPhotoSize(_uiState.value.aspectRatio, _uiState.value.useFullSensorRes)
        jpegReader = ImageReader.newInstance(photoSize.width, photoSize.height, ImageFormat.JPEG, 3).apply {
            setOnImageAvailableListener({ reader ->
                val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                val buf = img.planes[0].buffer
                val bytes = ByteArray(buf.remaining())
                buf.get(bytes)
                img.close()
                onJpegCaptured?.invoke(bytes)
            }, handler)
        }

        val surfaces = mutableListOf(previewSurface!!, jpegReader!!.surface)
        if (_uiState.value.rawEnabled && lens.supportsRaw) {
            val chars = currentCharacteristics
            val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val rawSize = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
            if (rawSize != null) {
                rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        val dng = if (chars != null && lastCaptureResult != null) {
                            DngCreator(chars, lastCaptureResult!!)
                        } else null
                        onRawCaptured?.invoke(dng, img)
                    }, handler)
                }
                surfaces.add(rawReader!!.surface)
            }
        }

        val template = if (_uiState.value.mode in listOf(CaptureMode.VIDEO, CaptureMode.CINEMATIC, CaptureMode.TIMELAPSE)) {
            CameraDevice.TEMPLATE_RECORD
        } else {
            CameraDevice.TEMPLATE_PREVIEW
        }
        previewRequestBuilder = device.createCaptureRequest(template).apply {
            addTarget(previewSurface!!)
            applyCommonParameters(this, lens)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && lens.physicalId != null) {
            try {
                val configs = surfaces.map { surf ->
                    OutputConfiguration(surf).apply { setPhysicalCameraId(lens.physicalId) }
                }
                val sessionConfig = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    configs,
                    sessionExecutor,
                    createSessionCallback()
                )
                device.createCaptureSession(sessionConfig)
                return
            } catch (_: Exception) {
                // Fallback to standard session if vendor restricts physical ID
            }
        }

        @Suppress("DEPRECATION")
        device.createCaptureSession(surfaces, createSessionCallback(), handler)
    }

    private fun createSessionCallback() = object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
            if (cameraDevice == null) return
            captureSession = session
            updateRepeatingRequest()
        }
        override fun onConfigureFailed(session: CameraCaptureSession) {
            showToast(if (_uiState.value.isPersian) "خطا در پیکربندی سشن دوربین" else "Session configuration failed")
        }
    }

    private fun updateRepeatingRequest() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val lens = _uiState.value.activeLens ?: return
        applyCommonParameters(builder, lens)
        try {
            session.setRepeatingRequest(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    lastCaptureResult = result
                    if (_uiState.value.mode == CaptureMode.PORTRAIT) {
                        val faces = result.get(CaptureResult.STATISTICS_FACES)
                        if (!faces.isNullOrEmpty()) {
                            val activeArray = currentCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                            if (activeArray != null && activeArray.width() > 0 && activeArray.height() > 0) {
                                val f = faces[0].bounds
                                val nx = ((f.centerY().toFloat()) / activeArray.height().toFloat()).coerceIn(0.15f, 0.85f)
                                val ny = ((f.centerX().toFloat()) / activeArray.width().toFloat()).coerceIn(0.15f, 0.85f)
                                val fx = if (lens.isFront) nx else (1f - nx)
                                glRenderer?.portraitFocusX = fx
                                glRenderer?.portraitFocusY = ny
                            }
                        }
                    }
                }
            }, cameraHandler)
        } catch (_: Exception) {}
    }

    private fun applyCommonParameters(builder: CaptureRequest.Builder, lens: LensInfo) {
        val s = _uiState.value
        val chars = currentCharacteristics ?: return

        // Zoom
        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        if (activeArray != null) {
            val z = s.zoomRatio.coerceIn(1.0f, lens.maxZoom)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, z)
            } else {
                val cropW = (activeArray.width() / z).toInt()
                val cropH = (activeArray.height() / z).toInt()
                val x = (activeArray.width() - cropW) / 2
                val y = (activeArray.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, android.graphics.Rect(x, y, x + cropW, y + cropH))
            }
        }

        // Stabilization (OIS / EIS)
        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        if (oisModes?.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON) == true) {
            builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
        }

        // Face detection for Portrait
        if (s.mode == CaptureMode.PORTRAIT) {
            val faceModes = chars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
            if (faceModes?.contains(CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE) == true) {
                builder.set(CaptureRequest.STATISTICS_FACE_DETECT_MODE, CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE)
            }
        }

        // Flash
        when (s.flashMode) {
            FlashMode.OFF -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            FlashMode.TORCH -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            FlashMode.AUTO -> builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH)
            FlashMode.ON -> builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
        }

        // Pro Manual Controls vs Auto
        if (s.mode == CaptureMode.PRO) {
            if (s.manualShutterIndex > 0) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, s.manualIso.coerceIn(lens.isoRange.lower, lens.isoRange.upper))
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterLabelToNs(s.shutterOptions[s.manualShutterIndex], lens.exposureTimeRangeNs))
            } else {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, s.evCompensation.coerceIn(s.evRange.lower, s.evRange.upper))
            }
            if (s.manualFocusDist > 0.05f && lens.minFocusDistance > 0f) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, s.manualFocusDist.coerceIn(0f, lens.minFocusDistance))
            } else {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
            if (s.manualWbTemp != 5500) {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
                builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(s.manualWbTemp))
            } else {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
            }
        } else {
            if (s.flashMode != FlashMode.AUTO && s.flashMode != FlashMode.ON) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, s.evCompensation.coerceIn(s.evRange.lower, s.evRange.upper))
            builder.set(CaptureRequest.CONTROL_AE_LOCK, s.aeAfLocked)
            val afMode = if (s.mode in listOf(CaptureMode.VIDEO, CaptureMode.CINEMATIC)) {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            } else {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, afMode)
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
        }
    }

    // =========================================================================
    // UI ACTIONS & CONTROLS
    // =========================================================================

    fun selectMode(mode: CaptureMode) {
        if (_uiState.value.isRecording) stopVideoRecording()
        if (_uiState.value.isPanoramaRunning) cancelPanorama()
        _uiState.update { it.copy(mode = mode, aeAfLocked = false) }
        syncRendererState()
        openActiveCamera()
    }

    fun selectLens(lens: LensInfo) {
        if (_uiState.value.isRecording) stopVideoRecording()
        _uiState.update { it.copy(activeLens = lens, zoomRatio = lens.virtualZoomRatio) }
        openActiveCamera()
    }

    fun flipCamera() {
        val current = _uiState.value.activeLens
        val target = if (current?.isFront == true) {
            _uiState.value.lenses.firstOrNull { !it.isFront && it.shortBadge == "1x" }
                ?: _uiState.value.lenses.firstOrNull { !it.isFront }
        } else {
            _uiState.value.lenses.firstOrNull { it.isFront }
        }
        if (target != null) selectLens(target)
    }

    fun setZoom(zoom: Float) {
        val maxZ = _uiState.value.activeLens?.maxZoom ?: 4f
        _uiState.update { it.copy(zoomRatio = zoom.coerceIn(1.0f, maxZ)) }
        updateRepeatingRequest()
    }

    fun cycleFlash() {
        val next = when (_uiState.value.flashMode) {
            FlashMode.OFF -> FlashMode.AUTO
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.OFF
        }
        _uiState.update { it.copy(flashMode = next) }
        updateRepeatingRequest()
    }

    fun setAspectRatio(ratio: PhotoAspectRatio) {
        settings.aspectRatio = ratio
        _uiState.update { it.copy(aspectRatio = ratio) }
        openActiveCamera()
    }

    fun setCinemaAspectRatio(ratio: CinemaAspectRatio) {
        settings.cinemaAspectRatio = ratio
        _uiState.update { it.copy(cinemaAspectRatio = ratio) }
        syncRendererState()
    }

    fun toggleFullSensorResolution() {
        val next = !_uiState.value.useFullSensorRes
        settings.useFullSensorRes = next
        _uiState.update { it.copy(useFullSensorRes = next) }
        openActiveCamera()
        val msg = if (next) {
            if (_uiState.value.isPersian) "رزولوشن کامل سنسور فعال شد" else "Full Sensor Resolution ON"
        } else {
            if (_uiState.value.isPersian) "رزولوشن استاندارد GCam فعال شد" else "Standard Binned Resolution"
        }
        showToast(msg)
    }

    fun toggleHdrPlus() {
        val next = !_uiState.value.hdrPlusEnabled
        settings.hdrPlusEnabled = next
        _uiState.update { it.copy(hdrPlusEnabled = next) }
    }

    fun setColorProfile(profile: ColorProfile) {
        settings.colorProfile = profile
        _uiState.update { it.copy(colorProfile = profile) }
        syncRendererState()
    }

    fun setPortraitIntensity(value: Float) {
        val v = value.coerceIn(0f, 1f)
        settings.portraitIntensity = v
        _uiState.update { it.copy(portraitIntensity = v) }
        syncRendererState()
    }

    fun setEvCompensation(ev: Int) {
        val r = _uiState.value.evRange
        _uiState.update { it.copy(evCompensation = ev.coerceIn(r.lower, r.upper)) }
        updateRepeatingRequest()
    }

    fun setShadowLift(lift: Float) {
        _uiState.update { it.copy(shadowLift = lift.coerceIn(0f, 0.25f)) }
        syncRendererState()
    }

    fun selectProParam(param: ProParamType) {
        _uiState.update { it.copy(selectedProParam = param) }
    }

    fun setManualIso(iso: Int) {
        _uiState.update { it.copy(manualIso = iso) }
        updateRepeatingRequest()
    }

    fun setManualShutter(index: Int) {
        _uiState.update { it.copy(manualShutterIndex = index.coerceIn(0, _uiState.value.shutterOptions.lastIndex)) }
        updateRepeatingRequest()
    }

    fun setManualFocus(dist: Float) {
        _uiState.update { it.copy(manualFocusDist = dist) }
        updateRepeatingRequest()
    }

    fun setManualWb(kelvin: Int) {
        _uiState.update { it.copy(manualWbTemp = kelvin.coerceIn(2000, 9000)) }
        updateRepeatingRequest()
    }

    fun focusAt(normX: Float, normY: Float, lockAeAf: Boolean = false) {
        val chars = currentCharacteristics ?: return
        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        val builder = previewRequestBuilder ?: return
        val session = captureSession ?: return

        val x = (normY * activeArray.width()).toInt().coerceIn(0, activeArray.width() - 1)
        val y = ((1f - normX) * activeArray.height()).toInt().coerceIn(0, activeArray.height() - 1)
        val half = 120
        val rect = android.graphics.Rect(
            (x - half).coerceAtLeast(0),
            (y - half).coerceAtLeast(0),
            (x + half).coerceAtMost(activeArray.width()),
            (y + half).coerceAtMost(activeArray.height())
        )
        val metering = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX))
        builder.set(CaptureRequest.CONTROL_AF_REGIONS, metering)
        builder.set(CaptureRequest.CONTROL_AE_REGIONS, metering)
        builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
        try {
            session.capture(builder.build(), null, cameraHandler)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
        } catch (_: Exception) {}

        _uiState.update {
            it.copy(
                focusPointNormalized = normX to normY,
                aeAfLocked = lockAeAf,
                portraitFocusX = normX,
                portraitFocusY = normY
            )
        }
        glRenderer?.portraitFocusX = normX
        glRenderer?.portraitFocusY = normY
        updateRepeatingRequest()
    }

    fun updateSettings(
        gridType: GridType? = null,
        showLeveler: Boolean? = null,
        showHistogram: Boolean? = null,
        watermark: Boolean? = null,
        raw: Boolean? = null,
        isPersian: Boolean? = null
    ) {
        gridType?.let { settings.gridType = it }
        showLeveler?.let { settings.showLeveler = it }
        showHistogram?.let { settings.showHistogram = it }
        watermark?.let { settings.watermarkEnabled = it }
        raw?.let { settings.rawEnabled = it }
        isPersian?.let { settings.isPersian = it }
        _uiState.update {
            it.copy(
                gridType = settings.gridType,
                showLeveler = settings.showLeveler,
                showHistogram = settings.showHistogram,
                watermarkEnabled = settings.watermarkEnabled,
                rawEnabled = settings.rawEnabled,
                isPersian = settings.isPersian
            )
        }
        if (raw != null) openActiveCamera()
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun syncRendererState() {
        val s = _uiState.value
        glRenderer?.apply {
            colorProfile = s.colorProfile
            shadowLiftExtra = s.shadowLift
            portraitActive = (s.mode == CaptureMode.PORTRAIT)
            portraitStrength = s.portraitIntensity
            portraitFocusX = s.portraitFocusX
            portraitFocusY = s.portraitFocusY
            cinemaLetterboxRatio = if (s.mode == CaptureMode.CINEMATIC) s.cinemaAspectRatio.ratioFloat else 0f
        }
    }

    // =========================================================================
    // SHUTTER DISPATCHER
    // =========================================================================

    fun onShutterClick() {
        when (_uiState.value.mode) {
            CaptureMode.VIDEO, CaptureMode.CINEMATIC -> {
                if (_uiState.value.isRecording) stopVideoRecording() else startVideoRecording()
            }
            CaptureMode.SLOW_MO -> {
                if (_uiState.value.isRecording) stopVideoRecording() else startSlowMotionRecording()
            }
            CaptureMode.PANORAMA -> {
                if (_uiState.value.isPanoramaRunning) finishPanorama() else startAutoPanorama()
            }
            CaptureMode.TIMELAPSE -> {
                if (_uiState.value.isRecording) stopTimelapse() else startTimelapse()
            }
            CaptureMode.NIGHT -> captureNightMode()
            CaptureMode.ASTRO -> captureAstroMode()
            else -> capturePhoto()
        }
    }

    // =========================================================================
    // PHOTO, PORTRAIT, HDR+, NIGHT, ASTRO, DOCUMENT
    // =========================================================================

    private fun capturePhoto() {
        val s = _uiState.value
        if (s.isProcessing) return
        if (s.mode == CaptureMode.PHOTO && s.hdrPlusEnabled && !s.useFullSensorRes) {
            captureHdrPlus()
            return
        }
        _uiState.update { it.copy(isProcessing = true, processingLabel = if (s.isPersian) "در حال ثبت..." else "Capturing...") }
        scope.launch {
            val bmp = captureSingleBitmap(evOffset = null)
            if (bmp != null) {
                val processed = postProcessBitmap(bmp)
                saveBitmapToGallery(processed, "NAMACAM_${timestamp()}.jpg")
            }
            _uiState.update { it.copy(isProcessing = false, processingLabel = "") }
        }
    }

    private fun captureHdrPlus() {
        val s = _uiState.value
        _uiState.update { it.copy(isProcessing = true, processingLabel = "HDR+...") }
        scope.launch {
            val under = captureSingleBitmap(evOffset = -4)
            val normal = captureSingleBitmap(evOffset = 0)
            val over = captureSingleBitmap(evOffset = 4)
            if (under != null && normal != null && over != null) {
                val fused = HdrProcessor.processBracketedExposures(under, normal, over)
                under.recycle(); normal.recycle(); over.recycle()
                val graded = postProcessBitmap(fused)
                saveBitmapToGallery(graded, "HDR_${timestamp()}.jpg")
            } else {
                val fallback = normal ?: under ?: over
                if (fallback != null) {
                    saveBitmapToGallery(postProcessBitmap(fallback), "IMG_${timestamp()}.jpg")
                }
            }
            _uiState.update { it.copy(isProcessing = false, processingLabel = "") }
        }
    }

    private fun captureNightMode() {
        val s = _uiState.value
        if (s.isProcessing) return
        _uiState.update { it.copy(isProcessing = true, processingLabel = if (s.isPersian) "عکاسی شب (۶ فریم)..." else "Night Sight (6 frames)...") }
        scope.launch {
            val frames = mutableListOf<Bitmap>()
            repeat(6) {
                captureSingleBitmap(evOffset = 0)?.let { frames.add(it) }
                delay(120)
            }
            if (frames.isNotEmpty()) {
                val merged = NightModeProcessor.processNightFrames(frames)
                frames.forEach { if (it != merged) it.recycle() }
                saveBitmapToGallery(postProcessBitmap(merged), "NIGHT_${timestamp()}.jpg")
            }
            _uiState.update { it.copy(isProcessing = false, processingLabel = "") }
        }
    }

    private fun captureAstroMode() {
        val s = _uiState.value
        if (s.isProcessing) return
        _uiState.update { it.copy(isProcessing = true, astroCountdownSec = 12, processingLabel = if (s.isPersian) "حالت نجومی..." else "Astrophotography...") }
        scope.launch {
            val stacker = AstroStacker()
            for (sec in 12 downTo 1) {
                _uiState.update { it.copy(astroCountdownSec = sec) }
                if (sec % 2 == 0) {
                    captureSingleBitmap(evOffset = 2)?.let {
                        stacker.addFrame(it)
                        it.recycle()
                    }
                }
                delay(900)
            }
            val result = stacker.finish()
            if (result != null) {
                saveBitmapToGallery(postProcessBitmap(result), "ASTRO_${timestamp()}.jpg")
            }
            _uiState.update { it.copy(isProcessing = false, astroCountdownSec = 0, processingLabel = "") }
        }
    }

    private fun postProcessBitmap(src: Bitmap): Bitmap {
        val s = _uiState.value
        var current = src
        if (s.mode == CaptureMode.DOCUMENT) {
            current = DocumentScannerProcessor.enhanceDocument(current)
        }
        if (s.mode == CaptureMode.PORTRAIT) {
            current = EffectsProcessor.applyPortraitBlur(
                current, s.portraitIntensity, s.portraitFocusX, s.portraitFocusY
            )
        }
        current = EffectsProcessor.applyColorProfile(current, s.colorProfile, s.shadowLift)
        if (s.watermarkEnabled) {
            current = applyWatermark(current)
        }
        if (s.showHistogram) {
            _uiState.update { it.copy(histogramBins = HistogramAnalyzer.computeLumaBins(current)) }
        }
        return current
    }

    private suspend fun captureSingleBitmap(evOffset: Int?): Bitmap? = suspendCancellableCoroutine { cont ->
        val device = cameraDevice
        val session = captureSession
        val reader = jpegReader
        val lens = _uiState.value.activeLens
        if (device == null || session == null || reader == null || lens == null) {
            if (cont.isActive) cont.resume(null)
            return@suspendCancellableCoroutine
        }
        onJpegCaptured = { bytes ->
            onJpegCaptured = null
            val rawBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            val rotated = rotateBitmap(rawBmp, computeJpegRotation(lens))
            if (cont.isActive) cont.resume(rotated)
        }
        try {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(reader.surface)
                applyCommonParameters(this, lens)
                if (evOffset != null) {
                    val r = _uiState.value.evRange
                    set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, (_uiState.value.evCompensation + evOffset).coerceIn(r.lower, r.upper))
                }
                set(CaptureRequest.JPEG_QUALITY, 95.toByte())
            }
            session.capture(builder.build(), null, cameraHandler)
        } catch (_: Exception) {
            onJpegCaptured = null
            if (cont.isActive) cont.resume(null)
        }
    }

    private suspend fun captureFastPreviewBitmap(): Bitmap? {
        val bmp = captureSingleBitmap(evOffset = null) ?: return null
        val targetW = 720
        val targetH = (bmp.height * (targetW.toFloat() / bmp.width)).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
        if (scaled != bmp) bmp.recycle()
        return scaled
    }

    // =========================================================================
    // STANDARD & CINEMATIC VIDEO (WITH BAKED HOLLYWOOD LUTs)
    // =========================================================================

    private fun startVideoRecording() {
        val device = cameraDevice ?: return
        val lens = _uiState.value.activeLens ?: return
        val st = previewSurfaceTexture ?: return
        val handler = cameraHandler ?: return

        val isCinema = _uiState.value.mode == CaptureMode.CINEMATIC
        val vidSize = lens.videoSizes.firstOrNull { it.width == 1920 && it.height == 1080 }
            ?: lens.videoSizes.firstOrNull { it.width <= 1920 }
            ?: Size(1280, 720)

        val outFile = File(context.cacheDir, "VID_${timestamp()}.mp4")
        activeVideoFile = outFile

        try {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outFile.absolutePath)
                setVideoEncodingBitRate(if (isCinema) 18_000_000 else 12_000_000)
                setVideoFrameRate(30)
                setVideoSize(vidSize.width, vidSize.height)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                if (!isCinema) {
                    setOrientationHint(computeJpegRotation(lens))
                }
                prepare()
            }
            mediaRecorder = mr

            val recSurface = mr.surface
            if (isCinema && glRenderer?.attachEncoderSurface(recSurface, vidSize.height, vidSize.width) == true) {
                // Cinema mode: GLRenderer draws graded + letterboxed frames directly to MediaRecorder!
                isCinemaEglRecording = true
                mr.start()
                startRecordingTimer()
                return
            }

            // Standard Camera2 direct surface recording
            isCinemaEglRecording = false
            captureSession?.close()
            st.setDefaultBufferSize(previewSize.width, previewSize.height)
            previewSurface = Surface(st)
            val surfaces = listOf(previewSurface!!, recSurface)
            previewRequestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(previewSurface!!)
                addTarget(recSurface)
                applyCommonParameters(this, lens)
            }
            @Suppress("DEPRECATION")
            device.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    updateRepeatingRequest()
                    mr.start()
                    startRecordingTimer()
                }
                override fun onConfigureFailed(session: CameraCaptureSession) {
                    showToast(if (_uiState.value.isPersian) "خطا در شروع فیلم‌برداری" else "Video start failed")
                }
            }, handler)
        } catch (e: Exception) {
            showToast(if (_uiState.value.isPersian) "خطا در ضبط ویدیو" else "Recording error")
        }
    }

    // =========================================================================
    // FIXED HIGH-SPEED SLOW MOTION (120 / 240 FPS)
    // =========================================================================

    private fun startSlowMotionRecording() {
        val device = cameraDevice ?: return
        val lens = _uiState.value.activeLens ?: return
        val st = previewSurfaceTexture ?: return
        val handler = cameraHandler ?: return

        // Find valid ConstrainedHighSpeed pair (prefer 120fps @ 720p/1080p)
        val hsSize = lens.highSpeedSizes.firstOrNull { it.width == 1280 && it.height == 720 }
            ?: lens.highSpeedSizes.firstOrNull()
        val chars = currentCharacteristics
        val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val fpsRange = if (hsSize != null) {
            map?.getHighSpeedVideoFpsRangesFor(hsSize)
                ?.firstOrNull { it.lower == it.upper && it.upper >= 120 }
                ?: map?.getHighSpeedVideoFpsRangesFor(hsSize)?.maxByOrNull { it.upper }
        } else null

        if (hsSize == null || fpsRange == null) {
            // Budget devices like Redmi A3 do not expose 120fps ConstrainedHighSpeed; inform cleanly instead of hanging
            showToast(
                if (_uiState.value.isPersian) "سنسور این گوشی از اسلوموشن سخت‌افزاری پشتیبانی نمی‌کند؛ فیلم‌برداری عادی انجام می‌شود"
                else "Hardware Slow-Mo unsupported on this sensor; using standard video"
            )
            startVideoRecording()
            return
        }

        val outFile = File(context.cacheDir, "SLOWMO_${timestamp()}.mp4")
        activeVideoFile = outFile

        try {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            mr.apply {
                // ConstrainedHighSpeedSession MUST NOT have AudioSource
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outFile.absolutePath)
                setVideoEncodingBitRate(20_000_000)
                setVideoFrameRate(30)
                setCaptureRate(fpsRange.upper.toDouble())
                setVideoSize(hsSize.width, hsSize.height)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setOrientationHint(computeJpegRotation(lens))
                prepare()
            }
            mediaRecorder = mr
            isCinemaEglRecording = false

            captureSession?.close()
            st.setDefaultBufferSize(hsSize.width, hsSize.height)
            previewSurface = Surface(st)
            glRenderer?.updateStreamGeometry(hsSize.width, hsSize.height, sensorOrientation, lens.isFront)

            val recSurface = mr.surface
            val surfaces = listOf(previewSurface!!, recSurface)
            val hsBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(previewSurface!!)
                addTarget(recSurface)
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            }

            @Suppress("DEPRECATION")
            device.createConstrainedHighSpeedCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    val hsSession = session as CameraConstrainedHighSpeedCaptureSession
                    captureSession = hsSession
                    val burst = hsSession.createHighSpeedRequestList(hsBuilder.build())
                    hsSession.setRepeatingBurst(burst, null, handler)
                    mr.start()
                    _uiState.update { it.copy(slowMoFps = fpsRange.upper) }
                    startRecordingTimer()
                }
                override fun onConfigureFailed(session: CameraCaptureSession) {
                    showToast(if (_uiState.value.isPersian) "سشن اسلوموشن پشتیبانی نشد" else "Slow-Mo session failed")
                    openActiveCamera()
                }
            }, handler)
        } catch (e: Exception) {
            showToast(if (_uiState.value.isPersian) "خطا در اسلوموشن: ${e.localizedMessage}" else "Slow-Mo error")
            openActiveCamera()
        }
    }

    private fun startRecordingTimer() {
        _uiState.update { it.copy(isRecording = true, recordingSeconds = 0) }
        recordingTimerJob?.cancel()
        recordingTimerJob = scope.launch {
            while (isActive && _uiState.value.isRecording) {
                delay(1000)
                _uiState.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
            }
        }
    }

    private fun stopVideoRecording() {
        recordingTimerJob?.cancel()
        _uiState.update { it.copy(isRecording = false, recordingSeconds = 0) }
        if (isCinemaEglRecording) {
            glRenderer?.detachEncoderSurface()
            isCinemaEglRecording = false
        }
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {}
        try {
            mediaRecorder?.reset()
            mediaRecorder?.release()
        } catch (_: Exception) {}
        mediaRecorder = null

        val file = activeVideoFile
        activeVideoFile = null
        if (file != null && file.exists() && file.length() > 1024) {
            saveVideoToGallery(file)
        }
        openActiveCamera()
    }

    // =========================================================================
    // AUTO-PANORAMA (SENSOR DRIVEN)
    // =========================================================================

    private fun startAutoPanorama() {
        panoramaFrames.clear()
        panoHasAnchor = false
        panoTotalYawDeg = 0f
        panoCaptureInFlight = false
        _uiState.update {
            it.copy(isPanoramaRunning = true, panoramaProgress = 0f, panoramaFramesCount = 0)
        }
        // Capture initial anchor frame immediately
        scope.launch {
            captureFastPreviewBitmap()?.let {
                panoramaFrames.add(it)
                _uiState.update { s -> s.copy(panoramaFramesCount = panoramaFrames.size) }
            }
        }
    }

    private fun cancelPanorama() {
        panoramaFrames.forEach { it.recycle() }
        panoramaFrames.clear()
        _uiState.update { it.copy(isPanoramaRunning = false, panoramaProgress = 0f, panoramaFramesCount = 0) }
    }

    private fun finishPanorama() {
        if (!_uiState.value.isPanoramaRunning) return
        val frames = panoramaFrames.toList()
        panoramaFrames.clear()
        _uiState.update {
            it.copy(
                isPanoramaRunning = false,
                isProcessing = true,
                processingLabel = if (it.isPersian) "در حال دوخت پانوراما..." else "Stitching Panorama..."
            )
        }
        scope.launch {
            if (frames.size >= 2) {
                val stitched = PanoramaProcessor.stitchFrames(frames)
                frames.forEach { it.recycle() }
                saveBitmapToGallery(EffectsProcessor.applyColorProfile(stitched, _uiState.value.colorProfile), "PANO_${timestamp()}.jpg")
            } else {
                frames.forEach { it.recycle() }
            }
            _uiState.update { it.copy(isProcessing = false, processingLabel = "", panoramaProgress = 0f, panoramaFramesCount = 0) }
        }
    }

    // =========================================================================
    // TIMELAPSE
    // =========================================================================

    private fun startTimelapse() {
        timelapseFrames.clear()
        _uiState.update { it.copy(isRecording = true, recordingSeconds = 0) }
        timelapseJob = scope.launch {
            var sec = 0
            while (isActive && _uiState.value.isRecording) {
                captureFastPreviewBitmap()?.let { timelapseFrames.add(it) }
                delay(1000)
                sec++
                _uiState.update { it.copy(recordingSeconds = sec) }
            }
        }
    }

    private fun stopTimelapse() {
        timelapseJob?.cancel()
        val frames = timelapseFrames.toList()
        timelapseFrames.clear()
        _uiState.update {
            it.copy(
                isRecording = false,
                recordingSeconds = 0,
                isProcessing = true,
                processingLabel = if (it.isPersian) "ساخت ویدیوی تایم‌لپس..." else "Encoding Timelapse..."
            )
        }
        scope.launch {
            val out = File(context.cacheDir, "TL_${timestamp()}.mp4")
            if (TimelapseProcessor.encodeFramesToMp4(frames, out)) {
                saveVideoToGallery(out)
            }
            frames.forEach { it.recycle() }
            _uiState.update { it.copy(isProcessing = false, processingLabel = "") }
        }
    }

    // =========================================================================
    // GALLERY & HELPERS
    // =========================================================================

    private fun saveBitmapToGallery(bmp: Bitmap, filename: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/NamaCam")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        try {
            resolver.openOutputStream(uri)?.use { out ->
                val bos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, bos)
                out.write(bos.toByteArray())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            _uiState.update { it.copy(lastCapturedUri = uri) }
        } catch (_: Exception) {}
    }

    private fun saveVideoToGallery(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/NamaCam")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            file.delete()
            _uiState.update { it.copy(lastCapturedUri = uri) }
            showToast(if (_uiState.value.isPersian) "ویدیو ذخیره شد" else "Video saved")
        } catch (_: Exception) {}
    }

    private fun applyWatermark(src: Bitmap): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val textSize = (out.width * 0.022f).coerceAtLeast(24f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            setShadowLayer(4f, 0f, 2f, Color.BLACK)
        }
        val label = "NamaCam • ${Build.MODEL}"
        canvas.drawText(label, textSize, out.height - textSize, paint)
        return out
    }

    private fun computeJpegRotation(lens: LensInfo): Int {
        return if (lens.isFront) (sensorOrientation) % 360 else sensorOrientation % 360
    }

    private fun rotateBitmap(bmp: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bmp
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        val res = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (res != bmp) bmp.recycle()
        return res
    }

    private fun shutterLabelToNs(label: String, range: Range<Long>): Long {
        val ns = when {
            label.startsWith("1/") -> {
                val denom = label.removePrefix("1/").toLongOrNull() ?: 100L
                1_000_000_000L / denom
            }
            label.endsWith("s") -> {
                val sec = label.removeSuffix("s").toLongOrNull() ?: 1L
                sec * 1_000_000_000L
            }
            else -> 10_000_000L
        }
        return ns.coerceIn(range.lower, range.upper)
    }

    private fun kelvinToRggb(kelvin: Int): RggbChannelVector {
        val norm = ((kelvin - 2000f) / 7000f).coerceIn(0f, 1f)
        val r = 1.1f + norm * 1.1f
        val b = 2.2f - norm * 1.1f
        return RggbChannelVector(r, 1.0f, 1.0f, b)
    }

    private fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    private fun timestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
}
