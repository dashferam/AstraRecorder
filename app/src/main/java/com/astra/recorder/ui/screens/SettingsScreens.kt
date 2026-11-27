package com.astra.recorder.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.astra.recorder.media.DeviceCapabilities
import com.astra.recorder.permissions.PermissionHelper
import com.astra.recorder.settings.SettingsStore
import com.astra.recorder.ui.AppState
import com.astra.recorder.ui.Screen
import com.astra.recorder.ui.components.*
import com.astra.recorder.ui.theme.*

@Composable
fun RecordSettingsScreen(s: SettingsStore, onBack: () -> Unit) {
    ScreenScaffold("تنظیمات ضبط", onBack) {
        SectionCard("شمارش معکوس قبل از ضبط") {
            listOf(0, 3, 5, 10).forEach { sec ->
                ChoiceRow(if (sec == 0) "بدون شمارش" else "$sec ثانیه", s.countdown == sec) { s.countdown = sec }
            }
        }
        SectionCard("کیفیت فشرده‌سازی (بیت‌ریت)") {
            SettingsStore.BITRATES.forEachIndexed { i, label -> ChoiceRow(label, s.bitrate == i + 1) { s.bitrate = i + 1 } }
        }
        SectionCard("جهت ضبط") {
            SettingsStore.ORIENTATIONS.forEachIndexed { i, label -> ChoiceRow(label, s.orientation == i) { s.orientation = i } }
        }
        SectionCard("محل ذخیره") {
            InfoRow("پوشه", SettingsStore.SAVE_FOLDER)
            NoteText("ویدیوها در پوشه Movies گوشی ذخیره می‌شوند و در گالری هم دیده می‌شوند.")
        }
    }
}

@Composable
fun AudioScreen(s: SettingsStore, onBack: () -> Unit, onNavigate: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val micOk = AppState.resumeTick.let { PermissionHelper.mic(ctx) }
    ScreenScaffold("تنظیمات صدا", onBack) {
        SectionCard("منبع صدا") {
            SettingsStore.AUDIO_MODES.forEachIndexed { i, label -> ChoiceRow(label, s.audioMode == i) { s.audioMode = i } }
        }
        if ((s.audioMode == 1 || s.audioMode == 2) && !micOk) {
            SectionCard { NoteText("برای این حالت مجوز میکروفن لازم است. از «مدیریت مجوزها» آن را فعال کنید.", AstraAmber) }
        }
        if (s.audioMode == 0 || s.audioMode == 1) {
            SectionCard { NoteText("ضبط صدای سیستم در اندروید 10+ انجام می‌شود، اما برنامه‌هایی که ضبط صدایشان را مجاز نکرده‌اند ضبط نمی‌شوند.") }
        }
        Button(onClick = { onNavigate(Screen.Noise) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = AstraPurple)) { Text("تنظیمات حذف نویز") }
        OutlinedButton(onClick = { onNavigate(Screen.Studio) }, modifier = Modifier.fillMaxWidth()) { Text("تنظیمات Studio Voice", color = AstraPurpleLight) }
    }
}

@Composable
fun QualityScreen(s: SettingsStore, onBack: () -> Unit) {
    val selected = DeviceCapabilities.find(s.quality)
    ScreenScaffold("کیفیت تصویر", onBack) {
        SectionCard("رزولوشن ضبط") {
            DeviceCapabilities.qualities.forEach { q ->
                val ok = DeviceCapabilities.supportsSize(q)
                ChoiceRow(
                    label = "${q.label}  (${q.width}×${q.height})",
                    selected = s.quality == q.label,
                    enabled = ok,
                    note = if (ok) null else "این دستگاه از این کیفیت پشتیبانی نمی‌کند"
                ) { s.quality = q.label }
            }
        }
        if (!DeviceCapabilities.supportsSize(selected)) {
            SectionCard { NoteText("کیفیت انتخاب‌شده روی این دستگاه پشتیبانی نمی‌شود. کیفیت دیگری انتخاب کنید.", AstraAmber) }
        }
        SectionCard { NoteText("پشتیبانی هر کیفیت از روی انکودر H.264 همین دستگاه بررسی می‌شود.") }
    }
}

@Composable
fun FpsScreen(s: SettingsStore, onBack: () -> Unit) {
    val q = DeviceCapabilities.find(s.quality)
    val max = DeviceCapabilities.maxFps(q)
    ScreenScaffold("نرخ فریم (FPS)", onBack) {
        SectionCard("نرخ فریم برای ${q.label}") {
            DeviceCapabilities.fpsOptions.forEach { f ->
                val ok = DeviceCapabilities.supportsRate(q, f)
                ChoiceRow(
                    label = "$f FPS",
                    selected = s.fps == f,
                    enabled = ok,
                    note = if (ok) null else "در ${q.label} پشتیبانی نمی‌شود (حداکثر: $max FPS)"
                ) { s.fps = f }
            }
        }
        if (!DeviceCapabilities.supportsRate(q, s.fps)) {
            SectionCard { NoteText("نرخ فریم انتخاب‌شده در کیفیت ${q.label} قابل دستیابی نیست. حداکثر این دستگاه: $max FPS.", AstraAmber) }
        }
        SectionCard { NoteText("نرخ فریم نهایی به نرخ تازه‌سازی نمایشگر هم بستگی دارد و فقط روی دستگاه واقعی قابل تأیید است.") }
    }
}

@Composable
fun BubbleScreen(s: SettingsStore, onBack: () -> Unit, onNavigate: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val overlayOk = AppState.resumeTick.let { PermissionHelper.overlay(ctx) }
    ScreenScaffold("تنظیمات حباب", onBack) {
        SectionCard {
            SwitchRow("نمایش حباب شناور", "هنگام ضبط نمایش داده می‌شود و بعد از پایان ناپدید می‌شود", s.bubbleEnabled) { s.bubbleEnabled = it }
        }
        SectionCard("ظاهر حباب") {
            SliderRow("اندازه", s.bubbleSize, 40f..96f, "${s.bubbleSize.toInt()} dp", s.bubbleEnabled) { s.bubbleSize = it }
            SliderRow("شفافیت", s.bubbleOpacity, 0.3f..1f, "${(s.bubbleOpacity * 100).toInt()}%", s.bubbleEnabled) { s.bubbleOpacity = it }
            Box(Modifier.fillMaxWidth().height(110.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(AstraSurfaceHigh), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(s.bubbleSize.dp)
                        .alpha(if (s.bubbleEnabled) s.bubbleOpacity else 0.25f)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(AstraPurpleLight, AstraPurple)))
                )
            }
        }
        if (!overlayOk) {
            SectionCard {
                NoteText("برای نمایش حباب، مجوز «نمایش روی سایر برنامه‌ها» لازم است.", AstraAmber)
                Button(onClick = { onNavigate(Screen.Permissions) }, colors = ButtonDefaults.buttonColors(containerColor = AstraPurple)) { Text("رفتن به مجوزها") }
            }
        }
        Button(onClick = { onNavigate(Screen.Pen) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = AstraPurple)) { Text("تنظیمات قلم") }
    }
}

private val PenColors = listOf(
    Color(0xFFA78BFA), Color(0xFFFFFFFF), Color(0xFFF87171),
    Color(0xFFFBBF24), Color(0xFF4ADE80), Color(0xFF38BDF8)
)

@Composable
fun PenScreen(s: SettingsStore, onBack: () -> Unit) {
    ScreenScaffold("تنظیمات قلم", onBack) {
        SectionCard {
            SwitchRow("فعال بودن ابزار قلم", "رسم روی صفحه هنگام ضبط", s.penEnabled) { s.penEnabled = it }
        }
        SectionCard("رنگ قلم") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PenColors.forEach { c ->
                    val sel = s.penColor == c.toArgb()
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(if (sel) 3.dp else 1.dp, if (sel) AstraWhite else AstraOutline, CircleShape)
                            .clickable(enabled = s.penEnabled) { s.penColor = c.toArgb() }
                    )
                }
            }
        }
        SectionCard("ضخامت قلم") {
            SliderRow("ضخامت", s.penWidth, 2f..24f, "${s.penWidth.toInt()} px", s.penEnabled) { s.penWidth = it }
            val color = Color(s.penColor)
            val width = s.penWidth
            Canvas(Modifier.fillMaxWidth().height(90.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(AstraSurfaceHigh)) {
                val p = Path().apply {
                    moveTo(size.width * 0.08f, size.height * 0.6f)
                    cubicTo(size.width * 0.3f, size.height * 0.1f, size.width * 0.5f, size.height * 0.9f, size.width * 0.92f, size.height * 0.4f)
                }
                drawPath(p, color, alpha = if (s.penEnabled) 1f else 0.3f, style = Stroke(width = width, cap = StrokeCap.Round))
            }
        }
        SectionCard { NoteText("ابزارهای حباب: قلم، پاک‌کن، پاک کردن همه و توقف ضبط. خطوط در ویدیو ثبت می‌شوند و رابط حباب در ویدیو دیده نمی‌شود (در نسخه ۲).") }
    }
}

@Composable
fun NoiseScreen(s: SettingsStore, onBack: () -> Unit) {
    val on = s.ncEnabled
    ScreenScaffold("حذف نویز هوشمند", onBack) {
        SectionCard("ASTRA AI NOISE CANCELLATION") {
            SwitchRow("فعال‌سازی حذف نویز", null, s.ncEnabled) { s.ncEnabled = it }
            SliderRow("شدت حذف نویز", s.ncStrength, 0f..1f, "${(s.ncStrength * 100).toInt()}%", on) { s.ncStrength = it }
        }
        SectionCard("نوع نویز") {
            SwitchRow("نویز محیط", null, s.ncAmbient, on) { s.ncAmbient = it }
            SwitchRow("صدای باد", null, s.ncWind, on) { s.ncWind = it }
            SwitchRow("لرزش گوشی", null, s.ncVibration, on) { s.ncVibration = it }
            SwitchRow("صدای ضربه", null, s.ncImpact, on) { s.ncImpact = it }
            SwitchRow("صدای فن", null, s.ncFan, on) { s.ncFan = it }
            SwitchRow("صدای پس‌زمینه", null, s.ncBackground, on) { s.ncBackground = it }
        }
        SectionCard("پردازش") {
            SwitchRow("تشخیص گفتار", "حفظ صدای طبیعی انسان", s.ncSpeech, on) { s.ncSpeech = it }
            SwitchRow("پردازش چندمرحله‌ای", null, s.ncMultiStage, on) { s.ncMultiStage = it }
        }
        SectionCard { NoteText("این تنظیمات ذخیره می‌شوند. موتور پردازش (Rust) در نسخه ۲ به آن‌ها متصل می‌شود.") }
    }
}

@Composable
fun StudioScreen(s: SettingsStore, onBack: () -> Unit) {
    val on = s.studioEnabled
    val presets = listOf("natural" to "Natural Voice", "clear" to "Clear Voice", "studio" to "Studio Pro", "ultra" to "Ultra Voice")
    ScreenScaffold("Studio Voice", onBack) {
        SectionCard("ASTRA STUDIO VOICE PRO") {
            SwitchRow("فعال‌سازی صدای استودیویی", null, s.studioEnabled) { s.studioEnabled = it }
        }
        SectionCard("پریست") {
            presets.forEach { (key, label) -> ChoiceRow(label, s.studioPreset == key, on) { s.studioPreset = key } }
        }
        SectionCard("ماژول‌ها") {
            SwitchRow("AI Voice Enhancement", null, s.stAi, on) { s.stAi = it }
            SwitchRow("Voice Boost", null, s.stBoost, on) { s.stBoost = it }
            SliderRow("میزان Boost", s.stBoostAmount, 0f..1f, "${(s.stBoostAmount * 100).toInt()}%", on && s.stBoost) { s.stBoostAmount = it }
            SwitchRow("Studio EQ", null, s.stEq, on) { s.stEq = it }
            SwitchRow("Compressor", null, s.stComp, on) { s.stComp = it }
            SwitchRow("Limiter", "جلوگیری از کلیپینگ", s.stLimiter, on) { s.stLimiter = it }
            SwitchRow("De-Esser", null, s.stDeEsser, on) { s.stDeEsser = it }
            SwitchRow("Noise Gate", null, s.stGate, on) { s.stGate = it }
            SwitchRow("Wind Reduction", null, s.stWind, on) { s.stWind = it }
        }
        SectionCard { NoteText("این تنظیمات ذخیره می‌شوند. پردازش واقعی صدا در نسخه ۲ (Rust) اضافه می‌شود.") }
    }
}
