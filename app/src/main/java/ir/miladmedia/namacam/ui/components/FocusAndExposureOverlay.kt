package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun FocusRingOverlay(
    focusNormalized: Pair<Float, Float>?,
    aeAfLocked: Boolean
) {
    if (focusNormalized == null) return
    Canvas(modifier = Modifier.fillMaxSize()) {
        val x = focusNormalized.first * size.width
        val y = focusNormalized.second * size.height
        val color = if (aeAfLocked) NamaColors.LeicaAmber else Color.White
        drawCircle(color = color, radius = 44f, center = Offset(x, y), style = Stroke(width = 3f))
        if (aeAfLocked) {
            drawCircle(color = color, radius = 6f, center = Offset(x, y))
        }
    }
}

@Composable
fun DualExposureShadowSliders(
    ev: Int,
    evMin: Int,
    evMax: Int,
    shadowLift: Float,
    isPersian: Boolean,
    onEvChange: (Int) -> Unit,
    onShadowChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCapsule(
        modifier = modifier.padding(horizontal = 24.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isPersian) "نوردهی ($ev)" else "Exp ($ev)",
                    color = NamaColors.LeicaAmber,
                    fontSize = 11.sp,
                    modifier = Modifier.width(68.dp)
                )
                Slider(
                    value = ev.toFloat(),
                    onValueChange = { onEvChange(it.toInt()) },
                    valueRange = evMin.toFloat()..evMax.toFloat().coerceAtLeast(evMin + 1f),
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = NamaColors.LeicaAmber,
                        activeTrackColor = NamaColors.LeicaAmber
                    )
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isPersian) "سایه‌ها" else "Shadows",
                    color = NamaColors.ElectricCyan,
                    fontSize = 11.sp,
                    modifier = Modifier.width(68.dp)
                )
                Slider(
                    value = shadowLift,
                    onValueChange = onShadowChange,
                    valueRange = 0f..0.25f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = NamaColors.ElectricCyan,
                        activeTrackColor = NamaColors.ElectricCyan
                    )
                )
            }
        }
    }
}
