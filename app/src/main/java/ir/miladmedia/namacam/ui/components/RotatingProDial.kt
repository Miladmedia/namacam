package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.miladmedia.namacam.model.CameraUiState
import ir.miladmedia.namacam.model.ProParamType
import ir.miladmedia.namacam.ui.theme.NamaColors
import kotlin.math.roundToInt

/**
 * 2026 Leica-style Pro Controls:
 * Shows ONLY a compact bottom parameter selector row + ONE active Rotating Dial
 * for the currently selected parameter, keeping the viewfinder clean.
 */
@Composable
fun RotatingProDialPanel(
    state: CameraUiState,
    onSelectParam: (ProParamType) -> Unit,
    onIsoChange: (Int) -> Unit,
    onShutterChange: (Int) -> Unit,
    onFocusChange: (Float) -> Unit,
    onWbChange: (Int) -> Unit,
    onEvChange: (Int) -> Unit
) {
    val active = state.selectedProParam
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Active parameter value badge + interactive rotating dial
        val (valueText, normalizedPos) = when (active) {
            ProParamType.ISO -> {
                val min = state.isoRange.lower.toFloat()
                val max = state.isoRange.upper.toFloat().coerceAtLeast(min + 100f)
                "ISO ${state.manualIso}" to ((state.manualIso - min) / (max - min)).coerceIn(0f, 1f)
            }
            ProParamType.SHUTTER -> {
                val idx = state.manualShutterIndex.coerceIn(0, state.shutterOptions.lastIndex)
                val maxIdx = state.shutterOptions.lastIndex.coerceAtLeast(1).toFloat()
                state.shutterOptions[idx] to (idx / maxIdx)
            }
            ProParamType.FOCUS -> {
                val maxF = state.focusRange.upper.coerceAtLeast(1f)
                val lbl = if (state.manualFocusDist <= 0.05f) "AF" else String.format("%.1f", state.manualFocusDist)
                lbl to (state.manualFocusDist / maxF).coerceIn(0f, 1f)
            }
            ProParamType.WB -> {
                val lbl = if (state.manualWbTemp == 5500) "AWB" else "${state.manualWbTemp}K"
                lbl to ((state.manualWbTemp - 2000f) / 7000f).coerceIn(0f, 1f)
            }
            ProParamType.EV -> {
                val min = state.evRange.lower.toFloat()
                val max = state.evRange.upper.toFloat().coerceAtLeast(min + 1f)
                val sign = if (state.evCompensation > 0) "+" else ""
                "EV $sign${state.evCompensation}" to ((state.evCompensation - min) / (max - min)).coerceIn(0f, 1f)
            }
        }

        GlassCapsule(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp, horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = valueText,
                    color = NamaColors.LeicaAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                DialWheel(
                    progress = normalizedPos,
                    onProgressDelta = { delta ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val newPos = (normalizedPos + delta).coerceIn(0f, 1f)
                        when (active) {
                            ProParamType.ISO -> {
                                val min = state.isoRange.lower
                                val max = state.isoRange.upper
                                val iso = (min + newPos * (max - min)).roundToInt()
                                onIsoChange((iso / 50) * 50)
                            }
                            ProParamType.SHUTTER -> {
                                val idx = (newPos * state.shutterOptions.lastIndex).roundToInt()
                                onShutterChange(idx)
                            }
                            ProParamType.FOCUS -> {
                                onFocusChange(newPos * state.focusRange.upper)
                            }
                            ProParamType.WB -> {
                                val k = (2000 + newPos * 7000).roundToInt()
                                onWbChange((k / 100) * 100)
                            }
                            ProParamType.EV -> {
                                val min = state.evRange.lower
                                val max = state.evRange.upper
                                onEvChange((min + newPos * (max - min)).roundToInt())
                            }
                        }
                    }
                )
            }
        }

        // Compact bottom selector pills (only 1 parameter active at a time)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            ProParamType.entries.forEach { param ->
                val isSelected = param == active
                val subValue = when (param) {
                    ProParamType.ISO -> "${state.manualIso}"
                    ProParamType.SHUTTER -> state.shutterOptions.getOrElse(state.manualShutterIndex) { "Auto" }
                    ProParamType.FOCUS -> if (state.manualFocusDist <= 0.05f) "AF" else String.format("%.1f", state.manualFocusDist)
                    ProParamType.WB -> if (state.manualWbTemp == 5500) "AWB" else "${state.manualWbTemp / 1000}K"
                    ProParamType.EV -> "${state.evCompensation}"
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) NamaColors.LeicaAmber.copy(alpha = 0.22f) else Color(0xAA121318))
                        .border(
                            1.dp,
                            if (isSelected) NamaColors.LeicaAmber else NamaColors.GlassBorder,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectParam(param) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = param.badge,
                        color = if (isSelected) NamaColors.LeicaAmber else NamaColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subValue,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun DialWheel(
    progress: Float,
    onProgressDelta: (Float) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    onProgressDelta(-dragAmount / 480f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerX = w / 2f
            val tickCount = 36
            val spacing = w / 18f
            val offsetTicks = progress * 18f

            for (i in -tickCount..tickCount) {
                val x = centerX + (i - offsetTicks) * spacing
                if (x < 8f || x > w - 8f) continue
                val distFromCenter = kotlin.math.abs(x - centerX) / (w / 2f)
                val alpha = (1f - distFromCenter * 0.85f).coerceIn(0.15f, 1f)
                val isMajor = (i % 5 == 0)
                val tickH = if (isMajor) h * 0.55f else h * 0.30f
                drawLine(
                    color = Color.White.copy(alpha = alpha),
                    start = Offset(x, h - tickH),
                    end = Offset(x, h),
                    strokeWidth = if (isMajor) 3f else 1.8f
                )
            }
            // Center Leica Amber needle
            drawLine(
                color = NamaColors.LeicaAmber,
                start = Offset(centerX, 0f),
                end = Offset(centerX, h),
                strokeWidth = 4f
            )
        }
    }
}
