package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ir.miladmedia.namacam.model.CinemaAspectRatio
import ir.miladmedia.namacam.model.ColorProfile
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun CinemaProfileBar(
    selectedProfile: ColorProfile,
    selectedRatio: CinemaAspectRatio,
    isPersian: Boolean,
    onSelectProfile: (ColorProfile) -> Unit,
    onSelectRatio: (CinemaAspectRatio) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Cinema Aspect Ratios (2.39:1 Anamorphic, 21:9, 2.00:1, 16:9)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CinemaAspectRatio.entries.forEach { ratio ->
                GlassChip(
                    text = ratio.label,
                    selected = ratio == selectedRatio,
                    accent = NamaColors.ElectricCyan,
                    onClick = { onSelectRatio(ratio) }
                )
            }
        }

        // Hollywood Film Color Profiles
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            items(ColorProfile.cinematicProfiles()) { profile ->
                GlassChip(
                    text = if (isPersian) profile.labelFa else profile.labelEn,
                    selected = profile == selectedProfile,
                    accent = NamaColors.LeicaAmber,
                    onClick = { onSelectProfile(profile) }
                )
            }
        }
    }
}
