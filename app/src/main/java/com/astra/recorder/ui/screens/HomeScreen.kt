package com.astra.recorder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astra.recorder.recording.RecStatus
import com.astra.recorder.recording.RecordMath
import com.astra.recorder.recording.RecordingState
import com.astra.recorder.recording.rememberRecordingController
import com.astra.recorder.settings.SettingsStore
import com.astra.recorder.ui.Screen
import com.astra.recorder.ui.components.AstraLogo
import com.astra.recorder.ui.components.InfoRow
import com.astra.recorder.ui.components.NoteText
import com.astra.recorder.ui.components.ScreenScaffold
import com.astra.recorder.ui.components.SectionCard
import com.astra.recorder.ui.theme.*

@Composable
fun HomeScreen(s: SettingsStore, onNavigate: (Screen) -> Unit) {
    val controller = rememberRecordingController(s)
    val status = RecordingState.status
    val statusText = when (status) {
        RecStatus.Idle -> "آماده ضبط"
        RecStatus.Countdown -> "شروع ضبط تا ${RecordingState.countdown} ثانیه دیگر"
        RecStatus.Recording -> "در حال ضبط…"
        RecStatus.Stopping -> "در حال ذخیره ویدیو…"
    }
    ScreenScaffold("ASTRA Recorder", null) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AstraLogo(72.dp)
            RecordButton(status, RecordingState.countdown) { controller.toggle() }
            Text(statusText, color = AstraWhite, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("ذخیره در: ${SettingsStore.SAVE_FOLDER}", color = AstraMuted, fontSize = 12.sp)
        }
        val err = RecordingState.error
        if (err != null) SectionCard { NoteText(err, AstraRed) }
        val notice = RecordingState.notice
        if (notice != null) SectionCard { NoteText(notice, AstraAmber) }
        val saved = RecordingState.lastSavedName
        if (saved != null && status == RecStatus.Idle) {
            SectionCard("ویدیو ذخیره شد") {
                NoteText(saved, AstraWhite)
                Button(onClick = { onNavigate(Screen.Videos) }, colors = ButtonDefaults.buttonColors(containerColor = AstraPurple)) { Text("مشاهده در ویدیوها") }
            }
        }
        SectionCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat("زمان ضبط", RecordMath.formatElapsed(RecordingState.elapsedMs))
                Stat("حجم فایل", RecordMath.formatSize(RecordingState.sizeBytes))
            }
        }
        SectionCard("تنظیمات فعلی") {
            InfoRow("کیفیت", s.quality)
            InfoRow("نرخ فریم", "${s.fps} FPS")
            InfoRow("صدا", SettingsStore.AUDIO_MODES[s.audioMode.coerceIn(0, 3)])
            InfoRow("حباب شناور", if (s.bubbleEnabled) "فعال" else "غیرفعال")
        }
        val items = listOf(
            Triple(Screen.Record, "تنظیمات ضبط", "شمارش معکوس، بیت‌ریت"),
            Triple(Screen.Audio, "صدا", "سیستم / میکروفن"),
            Triple(Screen.Quality, "کیفیت تصویر", "720p تا 4K"),
            Triple(Screen.Fps, "FPS", "24 تا 120"),
            Triple(Screen.Bubble, "حباب شناور", "اندازه و شفافیت"),
            Triple(Screen.Pen, "قلم", "رنگ و ضخامت"),
            Triple(Screen.Noise, "حذف نویز", "کاهش نویز هوشمند"),
            Triple(Screen.Studio, "Studio Voice", "صدای استودیویی"),
            Triple(Screen.Videos, "ویدیوها", "پیش‌نمایش و اشتراک"),
            Triple(Screen.Permissions, "مجوزها", "وضعیت دسترسی‌ها")
        )
        items.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (screen, t, sub) -> QuickCard(Modifier.weight(1f), t, sub) { onNavigate(screen) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        QuickCard(Modifier.fillMaxWidth(), "درباره برنامه", "نسخه 2.0.0 — موتور ضبط") { onNavigate(Screen.About) }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = AstraWhite, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text(label, color = AstraMuted, fontSize = 12.sp)
    }
}

@Composable
private fun QuickCard(modifier: Modifier, title: String, subtitle: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(AstraSurface)
            .border(1.dp, AstraOutline, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = AstraWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(subtitle, color = AstraMuted, fontSize = 12.sp)
    }
}

@Composable
private fun RecordButton(status: RecStatus, countdown: Int, onClick: () -> Unit) {
    val active = status == RecStatus.Recording || status == RecStatus.Countdown
    val glow = if (active) AstraRed else AstraPurple
    val fill = if (active) listOf(Color(0xFFFCA5A5), AstraRed) else listOf(AstraPurpleLight, AstraPurple)
    Box(
        Modifier
            .size(168.dp)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent)),
                    radius = size.minDimension / 2f
                )
            }
            .padding(18.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(fill))
            .clickable(enabled = status != RecStatus.Stopping, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        when (status) {
            RecStatus.Idle -> Box(Modifier.size(44.dp).clip(CircleShape).background(AstraWhite))
            RecStatus.Countdown -> Text("$countdown", color = AstraWhite, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            RecStatus.Recording -> Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(AstraWhite))
            RecStatus.Stopping -> Text("…", color = AstraWhite, fontSize = 36.sp)
        }
    }
}
