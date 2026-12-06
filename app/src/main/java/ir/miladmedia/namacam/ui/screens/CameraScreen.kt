package ir.miladmedia.namacam.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ir.miladmedia.namacam.camera.CameraEngine
import ir.miladmedia.namacam.gl.CameraGLSurfaceView
import ir.miladmedia.namacam.model.*
import ir.miladmedia.namacam.ui.components.*
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun CameraScreen(
    engine: CameraEngine,
    onOpenSettings: () -> Unit
) {
    val state by engine.uiState.collectAsState()
    val context = LocalContext.current
    var showColorStrip by remember { mutableStateOf(false) }
    var showDualExposure by remember { mutableStateOf(false) }
    var viewfinderSize by remember { mutableStateOf(IntSize(1080, 1440)) }

    // Auto-clear toast
    LaunchedEffect(state.toastMessage) {
        if (state.toastMessage != null) {
            kotlinx.coroutines.delay(2600)
            engine.clearToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NamaColors.PureBlack)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. TOP FLOATING GLASS BAR
            TopControlBar(
                state = state,
                showColorStrip = showColorStrip,
                showDualExposure = showDualExposure,
                onCycleFlash = { engine.cycleFlash() },
                onToggleHdr = { engine.toggleHdrPlus() },
                onToggleFullRes = { engine.toggleFullSensorResolution() },
                onCycleRatio = {
                    val ratios = PhotoAspectRatio.entries
                    val next = ratios[(state.aspectRatio.ordinal + 1) % ratios.size]
                    engine.setAspectRatio(next)
                },
                onToggleColors = { showColorStrip = !showColorStrip },
                onToggleExp = { showDualExposure = !showDualExposure },
                onOpenSettings = onOpenSettings
            )

            // 2. ASPECT-FITTED OPENGL VIEWFINDER (ZERO STRETCH / WARP)
            val targetViewRatio = when (state.mode) {
                CaptureMode.VIDEO, CaptureMode.CINEMATIC, CaptureMode.SLOW_MO, CaptureMode.TIMELAPSE -> 9f / 16f
                else -> when (state.aspectRatio) {
                    PhotoAspectRatio.RATIO_4_3 -> 3f / 4f
                    PhotoAspectRatio.RATIO_16_9 -> 9f / 16f
                    PhotoAspectRatio.RATIO_1_1 -> 1f
                    PhotoAspectRatio.RATIO_FULL -> 9f / 20f
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(targetViewRatio, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(18.dp))
                        .onSizeChanged { viewfinderSize = it }
                        .pointerInput(state.activeLens?.cameraId) {
                            detectTransformGestures { _, _, zoomChange, _ ->
                                if (zoomChange != 1f) {
                                    engine.setZoom(state.zoomRatio * zoomChange)
                                }
                            }
                        }
                        .pointerInput(viewfinderSize) {
                            detectTapGestures(
                                onTap = { offset ->
                                    val nx = (offset.x / viewfinderSize.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val ny = (offset.y / viewfinderSize.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    engine.focusAt(nx, ny, lockAeAf = false)
                                },
                                onLongPress = { offset ->
                                    val nx = (offset.x / viewfinderSize.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val ny = (offset.y / viewfinderSize.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    engine.focusAt(nx, ny, lockAeAf = true)
                                }
                            )
                        }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            lateinit var glView: CameraGLSurfaceView
                            glView = CameraGLSurfaceView(ctx) { st ->
                                glView.post {
                                    engine.attachRenderer(glView.renderer, st)
                                }
                            }
                            glView
                        },
                        update = { _ -> },
                        modifier = Modifier.fillMaxSize()
                    )
                    // Clean overlay: Grid, Leveler, Focus Ring
                    GridAndLevelerOverlay(
                        gridType = state.gridType,
                        showLeveler = state.showLeveler,
                        tiltDegrees = state.deviceTiltDegrees,
                        isLevel = state.isDeviceLevel
                    )
                    FocusRingOverlay(
                        focusNormalized = state.focusPointNormalized,
                        aeAfLocked = state.aeAfLocked
                    )
                }

                // Recording Timer Pill
                if (state.isRecording) {
                    val mins = state.recordingSeconds / 60
                    val secs = state.recordingSeconds % 60
                    GlassCapsule(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(NamaColors.CinemaCrimson)
                            )
                            Text(
                                text = String.format("%02d:%02d", mins, secs),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Contextual Bottom Viewfinder Controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showDualExposure) {
                        DualExposureShadowSliders(
                            ev = state.evCompensation,
                            evMin = state.evRange.lower,
                            evMax = state.evRange.upper,
                            shadowLift = state.shadowLift,
                            isPersian = state.isPersian,
                            onEvChange = { engine.setEvCompensation(it) },
                            onShadowChange = { engine.setShadowLift(it) }
                        )
                    }

                    if (showColorStrip && state.mode != CaptureMode.CINEMATIC) {
                        ColorProfileStrip(
                            selectedProfile = state.colorProfile,
                            isPersian = state.isPersian,
                            onSelect = { engine.setColorProfile(it) }
                        )
                    }

                    when (state.mode) {
                        CaptureMode.PORTRAIT -> PortraitBokehControl(
                            intensity = state.portraitIntensity,
                            isPersian = state.isPersian,
                            onChange = { engine.setPortraitIntensity(it) }
                        )
                        CaptureMode.CINEMATIC -> CinemaProfileBar(
                            selectedProfile = state.colorProfile,
                            selectedRatio = state.cinemaAspectRatio,
                            isPersian = state.isPersian,
                            onSelectProfile = { engine.setColorProfile(it) },
                            onSelectRatio = { engine.setCinemaAspectRatio(it) }
                        )
                        CaptureMode.PRO -> RotatingProDialPanel(
                            state = state,
                            onSelectParam = { engine.selectProParam(it) },
                            onIsoChange = { engine.setManualIso(it) },
                            onShutterChange = { engine.setManualShutter(it) },
                            onFocusChange = { engine.setManualFocus(it) },
                            onWbChange = { engine.setManualWb(it) },
                            onEvChange = { engine.setEvCompensation(it) }
                        )
                        CaptureMode.PANORAMA -> PanoramaGuideOverlay(
                            isRunning = state.isPanoramaRunning,
                            progress = state.panoramaProgress,
                            framesCount = state.panoramaFramesCount,
                            tiltDegrees = state.panoramaTiltDegrees,
                            isPersian = state.isPersian
                        )
                        else -> Unit
                    }

                    // Lens Selector Row (0.6x, 1x, 2x, Macro)
                    val backLenses = state.lenses.filter { !it.isFront }
                    if (backLenses.isNotEmpty() && state.activeLens?.isFront != true) {
                        LensSelectorRow(
                            lenses = backLenses,
                            activeLens = state.activeLens,
                            onSelect = { engine.selectLens(it) }
                        )
                    }
                }
            }

            // 3. BOTTOM MODE CAROUSEL & SHUTTER DECK
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NamaColors.PureBlack)
                    .padding(top = 8.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ModeCarousel(
                    selectedMode = state.mode,
                    isPersian = state.isPersian,
                    onSelectMode = { engine.selectMode(it) }
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Gallery button
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1B20))
                            .border(1.dp, NamaColors.GlassBorder, CircleShape)
                            .clickable {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    type = "image/*"
                                    state.lastCapturedUri?.let { data = it }
                                }
                                runCatching { context.startActivity(intent) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (state.isPersian) "گالری" else "Pic",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Leica / GCam Shutter Button
                    ShutterButton(
                        mode = state.mode,
                        isRecording = state.isRecording || state.isPanoramaRunning,
                        isProcessing = state.isProcessing,
                        onClick = { engine.onShutterClick() }
                    )

                    // Flip Camera
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1B20))
                            .border(1.dp, NamaColors.GlassBorder, CircleShape)
                            .clickable { engine.flipCamera() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (state.isPersian) "چرخش" else "Flip",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Processing / Astro Countdown Banner
        if (state.isProcessing) {
            GlassCapsule(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = NamaColors.LeicaAmber,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp
                    )
                    val label = if (state.astroCountdownSec > 0) {
                        "${state.processingLabel} (${state.astroCountdownSec}s)"
                    } else state.processingLabel
                    Text(text = label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Toast pill
        state.toastMessage?.let { msg ->
            GlassCapsule(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp),
                shape = CircleShape
            ) {
                Text(
                    text = msg,
                    color = NamaColors.LeicaAmber,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun TopControlBar(
    state: CameraUiState,
    showColorStrip: Boolean,
    showDualExposure: Boolean,
    onCycleFlash: () -> Unit,
    onToggleHdr: () -> Unit,
    onToggleFullRes: () -> Unit,
    onCycleRatio: () -> Unit,
    onToggleColors: () -> Unit,
    onToggleExp: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassChip(
            text = if (state.isPersian) "فلاش: ${state.flashMode.labelFa}" else "⚡ ${state.flashMode.labelEn}",
            selected = state.flashMode != FlashMode.OFF,
            onClick = onCycleFlash
        )
        GlassChip(
            text = "HDR+",
            selected = state.hdrPlusEnabled,
            accent = NamaColors.ElectricCyan,
            onClick = onToggleHdr
        )
        val highResLabel = state.activeLens?.highResSize?.let {
            val mp = ((it.width.toLong() * it.height.toLong()) / 1_000_000L).toInt()
            if (mp >= 20) "${mp}MP" else "MAX"
        } ?: "MAX"
        GlassChip(
            text = highResLabel,
            selected = state.useFullSensorRes,
            accent = NamaColors.LeicaAmber,
            onClick = onToggleFullRes
        )
        GlassChip(
            text = state.aspectRatio.label,
            selected = false,
            onClick = onCycleRatio
        )
        GlassChip(
            text = if (state.isPersian) "رنگ" else "LUT",
            selected = showColorStrip,
            onClick = onToggleColors
        )
        GlassChip(
            text = "EV±",
            selected = showDualExposure,
            onClick = onToggleExp
        )
        GlassChip(
            text = "⚙",
            selected = false,
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun LensSelectorRow(
    lenses: List<LensInfo>,
    activeLens: LensInfo?,
    onSelect: (LensInfo) -> Unit
) {
    GlassCapsule(shape = CircleShape) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            lenses.forEach { lens ->
                val selected = lens == activeLens
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) NamaColors.LeicaAmber else Color.Transparent)
                        .clickable { onSelect(lens) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = lens.shortBadge,
                        color = if (selected) Color.Black else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeCarousel(
    selectedMode: CaptureMode,
    isPersian: Boolean,
    onSelectMode: (CaptureMode) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(horizontal = 24.dp)
    ) {
        items(CaptureMode.entries) { mode ->
            val selected = mode == selectedMode
            Text(
                text = if (isPersian) mode.labelFa else mode.labelEn,
                color = if (selected) NamaColors.LeicaAmber else NamaColors.TextSecondary,
                fontSize = if (selected) 14.sp else 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ShutterButton(
    mode: CaptureMode,
    isRecording: Boolean,
    isProcessing: Boolean,
    onClick: () -> Unit
) {
    val isVideoLike = mode in listOf(CaptureMode.VIDEO, CaptureMode.CINEMATIC, CaptureMode.SLOW_MO, CaptureMode.TIMELAPSE)
    val innerColor = when {
        isRecording -> NamaColors.CinemaCrimson
        isVideoLike -> NamaColors.CinemaCrimson
        mode == CaptureMode.PRO -> NamaColors.LeicaAmber
        else -> Color.White
    }
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(CircleShape)
            .border(4.dp, Color.White, CircleShape)
            .clickable(enabled = !isProcessing) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (isRecording) 30.dp else 60.dp)
                .clip(if (isRecording) RoundedCornerShape(8.dp) else CircleShape)
                .background(innerColor)
        )
    }
}
