package ir.miladmedia.namacam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object NamaColors {
    val PureBlack = Color(0xFF000000)
    val ObsidianGlass = Color(0xCC14151A)
    val GlassBorder = Color(0x33FFFFFF)
    val LeicaAmber = Color(0xFFF5A623)
    val ElectricCyan = Color(0xFF00E5FF)
    val CinemaCrimson = Color(0xFFFF3B30)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xB3FFFFFF)
    val SurfaceDark = Color(0xFF0E0F13)
}

private val DarkScheme = darkColorScheme(
    primary = NamaColors.LeicaAmber,
    secondary = NamaColors.ElectricCyan,
    background = NamaColors.PureBlack,
    surface = NamaColors.SurfaceDark,
    onPrimary = Color.Black,
    onBackground = NamaColors.TextPrimary,
    onSurface = NamaColors.TextPrimary
)

@Composable
fun NamaCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
