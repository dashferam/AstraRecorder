package com.astra.recorder.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Size
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astra.recorder.settings.SettingsStore
import com.astra.recorder.storage.VideoItem
import com.astra.recorder.storage.VideoStorage
import com.astra.recorder.ui.AppState
import com.astra.recorder.ui.components.NoteText
import com.astra.recorder.ui.components.ScreenScaffold
import com.astra.recorder.ui.components.SectionCard
import com.astra.recorder.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private fun formatSize(b: Long): String =
    if (b >= 1024L * 1024L * 1024L) String.format(Locale.US, "%.2f GB", b / 1073741824.0)
    else String.format(Locale.US, "%.1f MB", b / 1048576.0)

private fun formatDuration(ms: Long): String {
    val t = ms / 1000
    return String.format(Locale.US, "%02d:%02d", t / 60, t % 60)
}

@Composable
fun VideosScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var toDelete by remember { mutableStateOf<VideoItem?>(null) }
    val videos = remember(AppState.resumeTick, version) { VideoStorage.list(ctx) }

    ScreenScaffold("مدیریت ویدیوها", onBack) {
        if (videos.isEmpty()) {
            SectionCard {
                Text("هنوز ویدیویی ضبط نشده است.", color = AstraWhite, fontSize = 15.sp)
                NoteText("ویدیوهای ضبط‌شده در ${SettingsStore.SAVE_FOLDER} ذخیره و اینجا نمایش داده می‌شوند.")
            }
        }
        videos.forEach { v -> VideoCard(v) { toDelete = v } }
    }

    val target = toDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { toDelete = null },
            containerColor = AstraSurfaceHigh,
            title = { Text("حذف ویدیو", color = AstraWhite) },
            text = { Text("«${target.name}» برای همیشه حذف شود؟", color = AstraMuted) },
            confirmButton = {
                TextButton(onClick = {
                    val ok = VideoStorage.delete(ctx, target.uri)
                    Toast.makeText(ctx, if (ok) "ویدیو حذف شد" else "حذف ویدیو ممکن نبود", Toast.LENGTH_SHORT).show()
                    toDelete = null
                    version++
                }) { Text("حذف", color = AstraRed) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("انصراف", color = AstraPurpleLight) } }
        )
    }
}

@Composable
private fun VideoCard(v: VideoItem, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val thumb by produceState<ImageBitmap?>(null, v.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(v.uri, Size(360, 200), null).asImageBitmap() }.getOrNull()
        }
    }
    fun play() {
        try {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(v.uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(i)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "برنامه‌ای برای پخش ویدیو پیدا نشد", Toast.LENGTH_SHORT).show()
        }
    }
    fun share() {
        try {
            val send = Intent(Intent.ACTION_SEND).setType("video/mp4")
                .putExtra(Intent.EXTRA_STREAM, v.uri as Uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "اشتراک‌گذاری ویدیو"))
        } catch (e: Exception) {
            Toast.makeText(ctx, "اشتراک‌گذاری ممکن نبود", Toast.LENGTH_SHORT).show()
        }
    }
    SectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(width = 96.dp, height = 60.dp).clip(RoundedCornerShape(10.dp)).background(AstraSurfaceHigh).clickable { play() },
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) Image(bmp, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Icon(Icons.Default.PlayArrow, contentDescription = "پخش", tint = AstraWhite)
            }
            Column(Modifier.weight(1f)) {
                Text(v.name, color = AstraWhite, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                Text("${formatDuration(v.durationMs)}  •  ${formatSize(v.sizeBytes)}", color = AstraMuted, fontSize = 12.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { play() }) { Text("پیش‌نمایش", color = AstraPurpleLight) }
            OutlinedButton(onClick = { share() }) { Text("اشتراک", color = AstraPurpleLight) }
            OutlinedButton(onClick = onDelete) { Text("حذف", color = AstraRed) }
        }
    }
}
