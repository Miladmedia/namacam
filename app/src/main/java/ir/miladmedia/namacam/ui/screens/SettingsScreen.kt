package ir.miladmedia.namacam.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.miladmedia.namacam.camera.CameraEngine
import ir.miladmedia.namacam.model.GridType
import ir.miladmedia.namacam.ui.components.GlassCapsule
import ir.miladmedia.namacam.ui.components.GlassChip
import ir.miladmedia.namacam.ui.theme.NamaColors

@Composable
fun SettingsScreen(
    engine: CameraEngine,
    onBack: () -> Unit
) {
    val state by engine.uiState.collectAsState()
    val context = LocalContext.current
    val fa = state.isPersian

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NamaColors.PureBlack)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (fa) "تنظیمات نماکم" else "NamaCam Settings",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            GlassChip(
                text = if (fa) "بازگشت" else "Back",
                selected = true,
                onClick = onBack
            )
        }

        // Photo & Sensor Section
        SettingsCard(title = if (fa) "سنسور و کیفیت تصویر" else "Sensor & Photo") {
            SettingToggleRow(
                title = if (fa) "رزولوشن کامل سنسور (High-Res)" else "Full Sensor Resolution",
                subtitle = if (fa) "استفاده از حداکثر مگاپیکسل سخت‌افزاری (مثل ۱۰۸MP)" else "Use maximum hardware megapixels",
                checked = state.useFullSensorRes,
                onToggle = { engine.toggleFullSensorResolution() }
            )
            SettingToggleRow(
                title = if (fa) "پردازش GCam HDR+" else "GCam HDR+ Multi-Frame",
                subtitle = if (fa) "ترکیب چند فریم برای داینامیک رنج بالا" else "Multi-frame dynamic range fusion",
                checked = state.hdrPlusEnabled,
                onToggle = { engine.toggleHdrPlus() }
            )
            SettingToggleRow(
                title = if (fa) "ذخیره RAW (DNG)" else "Save RAW (DNG)",
                subtitle = if (fa) "در گوشی‌های دارای قابلیت RAW" else "When supported by sensor",
                checked = state.rawEnabled,
                onToggle = { engine.updateSettings(raw = it) }
            )
            SettingToggleRow(
                title = if (fa) "واترمارک مدل گوشی" else "Device Watermark",
                subtitle = if (fa) "درج نام نماکم و مدل گوشی پایین عکس" else "Stamp NamaCam & device model",
                checked = state.watermarkEnabled,
                onToggle = { engine.updateSettings(watermark = it) }
            )
        }

        // Interface Section
        SettingsCard(title = if (fa) "رابط کاربری و ابزارها" else "Interface & Guides") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (fa) "خطوط راهنما (Grid)" else "Composition Grid",
                    color = Color.White,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GridType.entries.forEach { g ->
                        GlassChip(
                            text = if (fa) g.labelFa else g.labelEn,
                            selected = state.gridType == g,
                            onClick = { engine.updateSettings(gridType = g) }
                        )
                    }
                }
            }
            SettingToggleRow(
                title = if (fa) "تراز دیجیتال افق" else "Digital Spirit Level",
                subtitle = if (fa) "نمایش زاویه دقیق گوشی روی ویزور" else "Horizon alignment indicator",
                checked = state.showLeveler,
                onToggle = { engine.updateSettings(showLeveler = it) }
            )
            SettingToggleRow(
                title = if (fa) "تحلیل هیستوگرام" else "Histogram Analysis",
                subtitle = if (fa) "محاسبه نمودار روشنایی بعد از ثبت" else "Compute luma distribution",
                checked = state.showHistogram,
                onToggle = { engine.updateSettings(showHistogram = it) }
            )
            SettingToggleRow(
                title = if (fa) "زبان فارسی" else "Persian Language (فارسی)",
                subtitle = if (fa) "تغییر زبان منوها بین فارسی و انگلیسی" else "Switch UI between Farsi & English",
                checked = state.isPersian,
                onToggle = { engine.updateSettings(isPersian = it) }
            )
        }

        // About Section with clickable "میلاد مدیا" -> https://milad-media.ir
        SettingsCard(title = if (fa) "درباره من" else "About") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (fa) "نماکم نسخه ۳.۰ — معماری GCam & Leica" else "NamaCam v3.0 — GCam & Leica Architecture",
                    color = NamaColors.TextSecondary,
                    fontSize = 13.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (fa) "توسعه‌دهنده: " else "Developer: ",
                        color = NamaColors.TextSecondary,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "میلاد مدیا",
                        color = NamaColors.LeicaAmber,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://milad-media.ir"))
                                runCatching { context.startActivity(intent) }
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassCapsule(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                color = NamaColors.LeicaAmber,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = NamaColors.TextSecondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = NamaColors.LeicaAmber
            )
        )
    }
}
