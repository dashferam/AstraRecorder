package com.astra.recorder.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.dp
import com.astra.recorder.audio.dsp.VoiceLab
import com.astra.recorder.audio.dsp.VoiceStats
import com.astra.recorder.permissions.PermissionHelper
import com.astra.recorder.recording.RecStatus
import com.astra.recorder.recording.RecordingState
import com.astra.recorder.settings.SettingsStore
import com.astra.recorder.ui.components.*
import com.astra.recorder.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private fun f1(v: Float) = String.format(Locale.US, "%+.1f dB", v)
private fun pct(v: Float) = "${(v * 100).toInt()}%"
private fun fmt(v: Double) = String.format(Locale.US, "%.1f", v)

@Composable
fun StudioScreenV3(s: SettingsStore, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val on = s.studioEnabled
    val presets = listOf("natural" to "Natural Voice", "clear" to "Clear Voice", "studio" to "Studio Pro", "ultra" to "Ultra Voice")
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf("") }          // "", "rec", "play"
    var original by remember { mutableStateOf<ShortArray?>(null) }
    var processed by remember { mutableStateOf<ShortArray?>(null) }
    var statsA by remember { mutableStateOf<VoiceStats?>(null) }
    var statsB by remember { mutableStateOf<VoiceStats?>(null) }
    var labMsg by remember { mutableStateOf<String?>(null) }

    fun startRecord() {
        if (RecordingState.status != RecStatus.Idle) { labMsg = "هنگام ضبط صفحه، تست صدا ممکن نیست."; return }
        busy = "rec"; labMsg = "در حال ضبط ۵ ثانیه… صحبت کنید."
        scope.launch {
            try {
                val rec = withContext(Dispatchers.IO) { VoiceLab.record() }
                if (rec == null) {
                    labMsg = "ضبط میکروفن ممکن نشد."
                } else {
                    val proc = withContext(Dispatchers.Default) { VoiceLab.processed(rec, s) }
                    original = rec; processed = proc
                    statsA = VoiceLab.stats(rec); statsB = VoiceLab.stats(proc)
                    labMsg = "آماده: نسخه اصلی و پردازش‌شده را مقایسه کنید."
                }
            } catch (e: Exception) {
                labMsg = "تست صدا ناموفق بود."
            } finally {
                busy = ""
            }
        }
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRecord() else labMsg = "مجوز میکروفن داده نشد."
    }
    fun play(x: ShortArray?) {
        if (x == null) return
        busy = "play"
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) { VoiceLab.play(x) }
                if (!ok) labMsg = "پخش صدا روی این دستگاه ممکن نشد."
            } catch (e: Exception) {
                labMsg = "پخش صدا ناموفق بود."
            } finally {
                busy = ""
            }
        }
    }

    DisposableEffect(Unit) { onDispose { VoiceLab.stopPlayback() } }

    ScreenScaffold("Studio Voice", onBack) {
        SectionCard("ASTRA ENHANCE VOICE") {
            SwitchRow("Enhance Voice", "حذف صدای مزاحم و صدای شفاف‌تر و استودیویی‌تر برای میکروفن", s.enhEnabled) { s.enhEnabled = it }
            SliderRow("شدت Enhance", s.enhStrength, 0f..1f, pct(s.enhStrength), s.enhEnabled) { s.enhStrength = it }
            SwitchRow("حذف صدای دست‌زدن به گوشی و باد", "ضربه، غلتیدن گوشی، لرزش، باد", s.enhHandling, s.enhEnabled) { s.enhHandling = it }
            SwitchRow("حذف خاراندن و خش‌خش", "خاراندن سر، لباس، مو، ضربه‌های کوچک", s.enhScratch, s.enhEnabled) { s.enhScratch = it }
            SwitchRow("صدای استودیویی (طنین و هوا)", "اکولایزر و اکسایتر ملایم؛ جایگزین میکروفن گران نیست", s.enhTone, s.enhEnabled) { s.enhTone = it }
            NoteText("با فعال بودن این گزینه، حذف نویز هم خودکار روشن می‌شود و صدا حدود ۳۵ میلی‌ثانیه تأخیر پیدا می‌کند. با «تست صدا» پایین نتیجه را روی گوشی خودتان بسنجید.")
        }
        SectionCard("ASTRA STUDIO VOICE PRO") {
            SwitchRow("فعال‌سازی صدای استودیویی", "روی صدای میکروفن اعمال می‌شود", s.studioEnabled) { s.studioEnabled = it }
        }
        SectionCard("پریست") {
            presets.forEach { (key, label) -> ChoiceRow(label, s.studioPreset == key, on) { s.studioPreset = key } }
        }
        SectionCard("ماژول‌ها") {
            SwitchRow("AI Voice Enhancement", "تراز خودکار بلندی صدا (DSP تطبیقی)", s.stAi, on) { s.stAi = it }
            SwitchRow("Voice Boost", null, s.stBoost, on) { s.stBoost = it }
            SliderRow("میزان Boost", s.stBoostAmount, 0f..1f, pct(s.stBoostAmount), on && s.stBoost) { s.stBoostAmount = it }
            SwitchRow("Studio EQ", null, s.stEq, on) { s.stEq = it }
            SwitchRow("Compressor", null, s.stComp, on) { s.stComp = it }
            SwitchRow("Limiter", "جلوگیری از کلیپینگ", s.stLimiter, on) { s.stLimiter = it }
            SwitchRow("De-Esser", null, s.stDeEsser, on) { s.stDeEsser = it }
            SwitchRow("Noise Gate", null, s.stGate, on) { s.stGate = it }
            SwitchRow("Wind Reduction", null, s.stWind, on) { s.stWind = it }
        }
        SectionCard("تنظیم دقیق") {
            SliderRow("گرما (باس)", s.stWarmth, -3f..3f, f1(s.stWarmth), on && s.stEq) { s.stWarmth = it }
            SliderRow("وضوح (Presence)", s.stPresence, -3f..3f, f1(s.stPresence), on && s.stEq) { s.stPresence = it }
            SliderRow("هوا (Air)", s.stAir, -3f..3f, f1(s.stAir), on && s.stEq) { s.stAir = it }
            SliderRow("شدت Compressor", s.stCompAmount, 0f..1.5f, pct(s.stCompAmount), on && s.stComp) { s.stCompAmount = it }
            SliderRow("شدت De-Esser", s.stDeEssAmount, 0f..1.5f, pct(s.stDeEssAmount), on && s.stDeEsser) { s.stDeEssAmount = it }
            SliderRow("سقف Limiter", s.stCeiling, -6f..-0.3f, f1(s.stCeiling), on && s.stLimiter) { s.stCeiling = it }
            SliderRow("آستانه Noise Gate", s.stGateThr, -70f..-35f, f1(s.stGateThr), on && s.stGate) { s.stGateThr = it }
        }
        SectionCard("تست صدا روی همین گوشی") {
            NoteText("۵ ثانیه از میکروفن ضبط می‌شود و با تنظیمات فعلی (حذف نویز + Studio Voice) پردازش می‌شود. بشنوید و مقایسه کنید.")
            Button(
                onClick = {
                    if (PermissionHelper.mic(ctx)) startRecord() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                enabled = busy.isEmpty(), modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AstraPurple)
            ) { Text(if (busy == "rec") "در حال ضبط…" else "ضبط ۵ ثانیه تست") }
            if (original != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { play(original) }, enabled = busy.isEmpty()) { Text("پخش اصلی", color = AstraPurpleLight) }
                    OutlinedButton(onClick = { play(processed) }, enabled = busy.isEmpty()) { Text("پخش پردازش‌شده", color = AstraPurpleLight) }
                    if (busy == "play") OutlinedButton(onClick = { VoiceLab.stopPlayback() }) { Text("توقف", color = AstraRed) }
                }
            }
            val a = statsA
            val b = statsB
            if (a != null && b != null) {
                InfoRow("کف نویز (اصلی ← پردازش)", "${fmt(a.floorDb)} ← ${fmt(b.floorDb)} dBFS")
                InfoRow("سطح RMS", "${fmt(a.rmsDb)} ← ${fmt(b.rmsDb)} dBFS")
                InfoRow("قله", "${fmt(a.peakDb)} ← ${fmt(b.peakDb)} dBFS")
            }
            labMsg?.let { NoteText(it, AstraAmber) }
        }
        SectionCard {
            NoteText("این پردازش DSP تطبیقی است، نه مدل عصبی؛ نتیجه به میکروفن و محیط شما بستگی دارد و با تست بالا باید روی گوشی خودتان سنجیده شود.")
        }
    }
}
