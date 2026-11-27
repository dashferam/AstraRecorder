package com.astra.recorder.recording

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.astra.recorder.permissions.PermissionHelper
import com.astra.recorder.settings.SettingsStore

class RecordingController(private val onToggle: () -> Unit) {
    fun toggle() = onToggle()
}

/**
 * Handles the permission chain (notifications -> microphone -> screen capture) and starts/stops RecordingService.
 */
@Composable
fun rememberRecordingController(store: SettingsStore): RecordingController {
    val ctx = LocalContext.current
    var askedNotif by remember { mutableStateOf(false) }

    fun captureIntent(): Intent {
        val mpm = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return mpm.createScreenCaptureIntent()
    }

    val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            val i = Intent(ctx, RecordingService::class.java)
                .setAction(RecordingService.ACTION_START)
                .putExtra(RecordingService.EXTRA_CODE, res.resultCode)
                .putExtra(RecordingService.EXTRA_DATA, data)
                .putExtra(RecordingService.EXTRA_QUALITY, store.quality)
                .putExtra(RecordingService.EXTRA_FPS, store.fps)
                .putExtra(RecordingService.EXTRA_AUDIO, store.audioMode)
                .putExtra(RecordingService.EXTRA_BITRATE, store.bitrate)
                .putExtra(RecordingService.EXTRA_ORIENTATION, store.orientation)
                .putExtra(RecordingService.EXTRA_COUNTDOWN, store.countdown)
            try {
                ContextCompat.startForegroundService(ctx, i)
            } catch (e: Exception) {
                RecordingState.error = "اجرای سرویس ضبط ممکن نشد: ${e.message ?: e.javaClass.simpleName}"
            }
        } else {
            RecordingState.error = "مجوز ضبط صفحه داده نشد."
        }
    }

    // Mic permission result: continue either way; the engine records without audio and tells the user.
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) RecordingState.notice = "مجوز میکروفن داده نشد؛ ویدیو بدون صدا ضبط می‌شود."
        projLauncher.launch(captureIntent())
    }

    fun afterNotif() {
        if (store.audioMode != 3 && !PermissionHelper.mic(ctx)) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            projLauncher.launch(captureIntent())
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> afterNotif() }

    fun toggle() {
        if (RecordingState.status != RecStatus.Idle) {
            if (RecordingState.status != RecStatus.Stopping) ctx.startService(RecordingService.stopIntent(ctx))
            return
        }
        RecordingState.error = null
        RecordingState.notice = null
        RecordingState.lastSavedName = null
        if (Build.VERSION.SDK_INT >= 33 && !PermissionHelper.notifications(ctx) && !askedNotif) {
            askedNotif = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            afterNotif()
        }
    }

    return RecordingController(::toggle)
}
