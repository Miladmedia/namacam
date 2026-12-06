package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import ir.miladmedia.namacam.model.GridType
import ir.miladmedia.namacam.ui.theme.NamaColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun GridAndLevelerOverlay(
    gridType: GridType,
    showLeveler: Boolean,
    tiltDegrees: Float,
    isLevel: Boolean
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        if (gridType != GridType.NONE) {
            val ratios = if (gridType == GridType.RULE_OF_THIRDS) {
                listOf(1f / 3f, 2f / 3f)
            } else {
                listOf(0.382f, 0.618f)
            }
            val gridColor = Color.White.copy(alpha = 0.22f)
            ratios.forEach { r ->
                drawLine(gridColor, Offset(w * r, 0f), Offset(w * r, h), strokeWidth = 1.2f)
                drawLine(gridColor, Offset(0f, h * r), Offset(w, h * r), strokeWidth = 1.2f)
            }
        }

        if (showLeveler) {
            val cx = w / 2f
            val cy = h / 2f
            val rad = Math.toRadians((-tiltDegrees).toDouble())
            val len = 64f
            val dx = (cos(rad) * len).toFloat()
            val dy = (sin(rad) * len).toFloat()
            val levelColor = if (isLevel) NamaColors.ElectricCyan else Color.White.copy(alpha = 0.65f)
            drawLine(levelColor, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), strokeWidth = if (isLevel) 3.5f else 2f)
            drawCircle(levelColor, radius = 4f, center = Offset(cx, cy))
        }
    }
}
