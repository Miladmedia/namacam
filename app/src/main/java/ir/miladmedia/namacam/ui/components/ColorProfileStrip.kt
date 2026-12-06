package ir.miladmedia.namacam.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import ir.miladmedia.namacam.model.ColorProfile
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun ColorProfileStrip(
    selectedProfile: ColorProfile,
    isPersian: Boolean,
    onSelect: (ColorProfile) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        items(ColorProfile.entries) { profile ->
            GlassChip(
                text = if (isPersian) profile.labelFa else profile.labelEn,
                selected = profile == selectedProfile,
                accent = NamaColors.LeicaAmber,
                onClick = { onSelect(profile) }
            )
        }
    }
}
