package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun PanoramaGuideOverlay(
    isRunning: Boolean,
    progress: Float,
    framesCount: Int,
    tiltDegrees: Float,
    isPersian: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCapsule(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (!isRunning) {
                        if (isPersian) "شاتر را بزنید و گوشی را آرام بچرخانید (ثبت خودکار)"
                        else "Tap shutter and pan smoothly (Auto-Capture)"
                    } else {
                        if (isPersian) "در حال ثبت خودکار... ($framesCount فریم)"
                        else "Auto-capturing... ($framesCount frames)"
                    },
                    color = NamaColors.LeicaAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x66000000))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    // Horizon center line
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(NamaColors.ElectricCyan.copy(alpha = 0.7f))
                    )
                    // Moving tilt indicator dot
                    Box(
                        modifier = Modifier
                            .offset(y = (tiltDegrees * 0.6f).dp)
                            .size(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (kotlin.math.abs(tiltDegrees) < 5f) NamaColors.ElectricCyan else NamaColors.CinemaCrimson)
                    )
                }
                if (isRunning) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = NamaColors.LeicaAmber,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
            }
        }
    }
}
