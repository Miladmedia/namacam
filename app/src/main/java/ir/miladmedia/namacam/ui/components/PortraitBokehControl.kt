package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun PortraitBokehControl(
    intensity: Float,
    isPersian: Boolean,
    onChange: (Float) -> Unit
) {
    // Map 0..1 intensity to realistic f/16 .. f/1.4 aperture label
    val fStop = 16.0f - (intensity * 14.6f)
    val fLabel = String.format("f/%.1f", fStop)

    GlassCapsule(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isPersian) "شدت بوکه $fLabel" else "Bokeh $fLabel",
                color = NamaColors.LeicaAmber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(96.dp)
            )
            Slider(
                value = intensity,
                onValueChange = onChange,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = NamaColors.LeicaAmber,
                    activeTrackColor = NamaColors.LeicaAmber,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                )
            )
        }
    }
}
