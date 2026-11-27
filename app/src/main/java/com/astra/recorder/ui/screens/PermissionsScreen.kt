package com.astra.recorder.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astra.recorder.permissions.PermissionHelper
import com.astra.recorder.ui.AppState
import com.astra.recorder.ui.components.NoteText
import com.astra.recorder.ui.components.ScreenScaffold
import com.astra.recorder.ui.components.SectionCard
import com.astra.recorder.ui.components.StatusChip
import com.astra.recorder.ui.theme.*

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var localTick by remember { mutableIntStateOf(0) }
    val tick = AppState.resumeTick + localTick

    val mic = remember(tick) { PermissionHelper.mic(ctx) }
    val overlay = remember(tick) { PermissionHelper.overlay(ctx) }
    val notif = remember(tick) { PermissionHelper.notifications(ctx) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { localTick++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { localTick++ }

    fun open(intent: android.content.Intent) {
        runCatching { ctx.startActivity(intent) }
    }

    ScreenScaffold("مدیریت مجوزها", onBack) {
        PermissionCard(
            title = "ضبط صفحه",
            desc = "اندروید برای هر بار ضبط، پنجره تأیید سیستمی نشان می‌دهد.",
            ok = null, statusText = "هنگام ضبط",
            guide = null, action = null
        ) {}
        PermissionCard(
            title = "ضبط میکروفن",
            desc = "برای ضبط صدای میکروفن لازم است.",
            ok = mic, statusText = if (mic) "فعال" else "غیرفعال",
            guide = "اگر پنجره درخواست نمایش داده نشد: تنظیمات برنامه ← مجوزها ← میکروفن ← مجاز.",
            action = "درخواست مجوز"
        ) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        PermissionCard(
            title = "نمایش حباب شناور",
            desc = "برای نمایش حباب روی سایر برنامه‌ها لازم است.",
            ok = overlay, statusText = if (overlay) "فعال" else "غیرفعال",
            guide = "در صفحه بازشده، گزینه «اجازه نمایش روی سایر برنامه‌ها» را روشن کنید.",
            action = "باز کردن تنظیمات"
        ) { open(PermissionHelper.overlayIntent(ctx)) }
        PermissionCard(
            title = "ابزار قلم",
            desc = "قلم از همان مجوز نمایش روی سایر برنامه‌ها استفاده می‌کند.",
            ok = overlay, statusText = if (overlay) "فعال" else "غیرفعال",
            guide = "مجوز «نمایش حباب شناور» را فعال کنید.",
            action = "باز کردن تنظیمات"
        ) { open(PermissionHelper.overlayIntent(ctx)) }
        PermissionCard(
            title = "اعلان‌ها",
            desc = "برای نمایش اعلان کنترل ضبط لازم است.",
            ok = notif, statusText = if (notif) "فعال" else "غیرفعال",
            guide = "تنظیمات برنامه ← اعلان‌ها ← مجاز.",
            action = "درخواست مجوز"
        ) {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        PermissionCard(
            title = "دسترسی ذخیره‌سازی",
            desc = "ذخیره در پوشه Movies از طریق MediaStore انجام می‌شود و در اندروید 10 به بالا مجوز جداگانه نمی‌خواهد.",
            ok = true, statusText = "نیاز نیست",
            guide = null, action = null
        ) {}
        OutlinedButton(onClick = { open(PermissionHelper.appSettingsIntent(ctx)) }, modifier = Modifier.fillMaxWidth()) {
            Text("باز کردن تنظیمات برنامه", color = AstraPurpleLight)
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    desc: String,
    ok: Boolean?,
    statusText: String,
    guide: String?,
    action: String?,
    onAction: () -> Unit
) {
    val color: Color = when (ok) {
        true -> AstraGreen
        false -> AstraRed
        null -> AstraPurpleLight
    }
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = AstraWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            StatusChip(statusText, color)
        }
        NoteText(desc)
        if (ok == false && guide != null) NoteText(guide, AstraAmber)
        if (ok == false && action != null) {
            Button(onClick = onAction, colors = ButtonDefaults.buttonColors(containerColor = AstraPurple)) { Text(action) }
        }
    }
}
