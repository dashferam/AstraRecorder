package com.astra.recorder.recording

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.astra.recorder.R
import com.astra.recorder.overlay.BubbleOverlay
import com.astra.recorder.permissions.PermissionHelper
import com.astra.recorder.settings.SettingsStore

class RecordingService : Service() {
    companion object {
        const val ACTION_START = "com.astra.recorder.action.START"
        const val ACTION_STOP = "com.astra.recorder.action.STOP"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_FPS = "fps"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_BITRATE = "bitrate"
        const val EXTRA_ORIENTATION = "orientation"
        const val EXTRA_COUNTDOWN = "countdown"
        private const val CHANNEL = "astra_recording"
        private const val NOTIF_ID = 4107

        fun stopIntent(c: Context): Intent = Intent(c, RecordingService::class.java).setAction(ACTION_STOP)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var engine: ScreenRecorderEngine? = null
    private var request: RecordRequest? = null
    private var startedAt = 0L
    private var countdownLeft = 0
    private var destroyed = false
    private var bubble: BubbleOverlay? = null

    private val ticker = object : Runnable {
        override fun run() {
            val e = engine ?: return
            RecordingState.elapsedMs = SystemClock.elapsedRealtime() - startedAt
            RecordingState.sizeBytes = e.currentSize()
            handler.postDelayed(this, 500)
        }
    }

    private val countdownTick = object : Runnable {
        override fun run() {
            if (countdownLeft <= 0) {
                beginRecording()
            } else {
                RecordingState.countdown = countdownLeft
                countdownLeft--
                handler.postDelayed(this, 1000)
            }
        }
    }

    private val listener = object : ScreenRecorderEngine.Listener {
        override fun onFatalError(message: String) {
            handler.post {
                RecordingState.error = message
                engine?.stop()
            }
        }

        override fun onFinished(uri: Uri?, fileName: String?) {
            handler.post { finishUp(uri, fileName) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> handleStop()
            else -> if (RecordingState.status == RecStatus.Idle) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent) {
        val r = RecordRequest(
            quality = intent.getStringExtra(EXTRA_QUALITY) ?: "1080p",
            fps = intent.getIntExtra(EXTRA_FPS, 30),
            audioMode = intent.getIntExtra(EXTRA_AUDIO, 3),
            bitrateLevel = intent.getIntExtra(EXTRA_BITRATE, 2),
            orientation = intent.getIntExtra(EXTRA_ORIENTATION, 0),
            countdown = intent.getIntExtra(EXTRA_COUNTDOWN, 0)
        )
        // A foreground service must call startForeground quickly after being started.
        try {
            createChannel()
            val notif = buildNotification()
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (Build.VERSION.SDK_INT >= 30 && r.audioMode != 3 && PermissionHelper.mic(this)) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIF_ID, notif, type)
        } catch (e: Exception) {
            fail("اجرای سرویس ضبط ممکن نشد: ${e.message ?: e.javaClass.simpleName}")
            return
        }
        if (RecordingState.status != RecStatus.Idle) return

        val code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED)
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }
        if (code != Activity.RESULT_OK || data == null) {
            fail("مجوز ضبط صفحه داده نشد.")
            return
        }
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = mpm.getMediaProjection(code, data)
        } catch (e: Exception) {
            fail("دریافت دسترسی ضبط صفحه ممکن نشد: ${e.message ?: e.javaClass.simpleName}")
            return
        }
        if (projection == null) {
            fail("دریافت دسترسی ضبط صفحه ممکن نشد.")
            return
        }
        request = r
        RecordingState.resetCounters()
        RecordingState.error = null
        RecordingState.notice = null
        if (r.countdown > 0) {
            RecordingState.status = RecStatus.Countdown
            countdownLeft = r.countdown
            handler.post(countdownTick)
        } else {
            beginRecording()
        }
    }

    private fun beginRecording() {
        val p = projection ?: return
        val r = request ?: return
        val e = ScreenRecorderEngine(applicationContext, p, r, listener)
        try {
            val notice = e.start()
            engine = e
            RecordingState.notice = notice
            RecordingState.countdown = 0
            RecordingState.status = RecStatus.Recording
            startedAt = SystemClock.elapsedRealtime()
            handler.post(ticker)
            showBubble()
        } catch (ex: Exception) {
            fail(ex.message ?: "شروع ضبط ناموفق بود.")
        }
    }

    private fun handleStop() {
        when (RecordingState.status) {
            RecStatus.Countdown -> {
                handler.removeCallbacks(countdownTick)
                try { projection?.stop() } catch (e: Exception) { }
                projection = null
                RecordingState.status = RecStatus.Idle
                RecordingState.resetCounters()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            RecStatus.Recording -> {
                RecordingState.status = RecStatus.Stopping
                hideBubble()
                engine?.stop()
            }
            RecStatus.Idle -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            RecStatus.Stopping -> Unit
        }
    }

    private fun finishUp(uri: Uri?, fileName: String?) {
        if (destroyed) return
        handler.removeCallbacks(ticker)
        hideBubble()
        engine = null
        projection = null
        if (uri != null) {
            RecordingState.lastSavedName = fileName
        } else if (RecordingState.error == null) {
            RecordingState.error = "ویدیویی ذخیره نشد (هیچ فریمی ضبط نشد)."
        }
        RecordingState.status = RecStatus.Idle
        RecordingState.resetCounters()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun showBubble() {
        if (!SettingsStore(this).bubbleEnabled) return
        val shown = PermissionHelper.overlay(this) && run {
            // Posted so the tapped view finishes its click before the windows are removed on stop.
            val overlay = BubbleOverlay(this) { handler.post { handleStop() } }
            bubble = overlay
            overlay.show()
        }
        if (!shown) {
            val msg = "حباب شناور نمایش داده نشد؛ مجوز «نمایش روی سایر برنامه‌ها» را بررسی کنید."
            RecordingState.notice = listOfNotNull(RecordingState.notice, msg).joinToString(" ")
        }
    }

    private fun hideBubble() {
        bubble?.dismiss()
        bubble = null
    }

    private fun fail(message: String) {
        hideBubble()
        RecordingState.error = message
        try { projection?.stop() } catch (e: Exception) { }
        projection = null
        RecordingState.status = RecStatus.Idle
        RecordingState.resetCounters()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { }
        stopSelf()
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "ضبط صفحه", NotificationManager.IMPORTANCE_LOW))
    }

    private fun buildNotification(): Notification {
        val stopPi = PendingIntent.getService(this, 1, stopIntent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val openPi = launch?.let { PendingIntent.getActivity(this, 2, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle("ASTRA Recorder")
            .setContentText("ضبط صفحه فعال است")
            .setOngoing(true)
            .setUsesChronometer(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_stat_record, "توقف ضبط", stopPi)
            .build()
    }

    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        hideBubble()
        // Best effort: finalize the MP4 if the system destroys the service mid-recording.
        engine?.stop(blocking = true)
        engine = null
        RecordingState.status = RecStatus.Idle
        super.onDestroy()
    }
}
