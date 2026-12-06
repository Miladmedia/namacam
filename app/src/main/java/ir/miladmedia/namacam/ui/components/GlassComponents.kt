package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun GlassCapsule(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    selected: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val borderColor = if (selected) NamaColors.LeicaAmber.copy(alpha = 0.85f) else NamaColors.GlassBorder
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD91A1B22), Color(0xB80E0F14))
                )
            )
            .border(1.dp, borderColor, shape),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun GlassChip(
    text: String,
    selected: Boolean = false,
    accent: Color = NamaColors.LeicaAmber,
    onClick: () -> Unit
) {
    val bg = if (selected) accent.copy(alpha = 0.22f) else Color(0x9916171D)
    val border = if (selected) accent else NamaColors.GlassBorder
    val txtColor = if (selected) accent else NamaColors.TextPrimary
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = txtColor,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
