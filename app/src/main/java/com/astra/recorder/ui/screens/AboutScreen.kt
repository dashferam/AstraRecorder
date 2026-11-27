package com.astra.recorder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astra.recorder.ui.components.AstraLogo
import com.astra.recorder.ui.components.InfoRow
import com.astra.recorder.ui.components.NoteText
import com.astra.recorder.ui.components.ScreenScaffold
import com.astra.recorder.ui.components.SectionCard
import com.astra.recorder.ui.theme.AstraWhite

@Composable
fun AboutScreen(onBack: () -> Unit) {
    ScreenScaffold("درباره برنامه", onBack) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AstraLogo(120.dp)
            Text("ASTRA Recorder", color = AstraWhite, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        }
        SectionCard("اطلاعات") {
            InfoRow("نسخه", "1.0.0 (رابط کاربری)")
            InfoRow("حداقل اندروید", "10")
            InfoRow("فناوری", "Kotlin + Jetpack Compose")
            InfoRow("موتور صوتی", "Rust (در نسخه ۲)")
        }
        SectionCard("وضعیت نسخه ۱") {
            NoteText("این نسخه شامل رابط کاربری کامل، منو، تنظیمات ماندگار، بررسی توانایی انکودر دستگاه، مدیریت مجوزها و مدیریت ویدیوهای پوشه Movies/ASTRA است.")
            NoteText("ضبط واقعی صفحه و صدا، حباب شناور، قلم و پردازش صدا در نسخه‌های بعد اضافه می‌شوند.")
        }
    }
}
