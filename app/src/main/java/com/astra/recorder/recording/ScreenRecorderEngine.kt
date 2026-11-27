package com.astra.recorder.recording

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import com.astra.recorder.audio.AudioCapture
import com.astra.recorder.audio.AudioHooks
import com.astra.recorder.media.DeviceCapabilities
import com.astra.recorder.permissions.PermissionHelper
import com.astra.recorder.storage.VideoStorage
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

class RecordException(message: String) : Exception(message)

data class RecordRequest(
    val quality: String,
    val fps: Int,
    val audioMode: Int,
    val bitrateLevel: Int,
    val orientation: Int,
    val countdown: Int
)

/**
 * Real screen recorder: MediaProjection -> VirtualDisplay -> H.264 MediaCodec (surface input),
 * AudioPlaybackCapture / mic -> AAC MediaCodec, both muxed by MediaMuxer into Movies/ASTRA via MediaStore.
 */
class ScreenRecorderEngine(
    private val context: Context,
    private val projection: MediaProjection,
    private val req: RecordRequest,
    private val listener: Listener
) {
    interface Listener {
        fun onFatalError(message: String)
        fun onFinished(uri: Uri?, fileName: String?)
    }

    private class Pump(val codec: MediaCodec, val sync: MuxerSync) {
        private val info = MediaCodec.BufferInfo()
        private var track = -1

        /** Drains encoder output. Returns true when the end-of-stream buffer was seen. */
        fun drain(timeoutUs: Long): Boolean {
            while (true) {
                val idx = codec.dequeueOutputBuffer(info, timeoutUs)
                if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) return false
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = sync.addTrack(codec.outputFormat)
                } else if (idx >= 0) {
                    val buf = codec.getOutputBuffer(idx)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                    if (info.size > 0 && buf != null && track >= 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        sync.write(track, buf, info)
                    }
                    val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(idx, false)
                    if (eos) return true
                }
            }
        }
    }

    private val mime = MediaFormat.MIMETYPE_VIDEO_AVC
    private val stopped = AtomicBoolean(false)

    @Volatile
    private var stopRequested = false

    private var codecV: MediaCodec? = null
    private var codecA: MediaCodec? = null
    private var surface: Surface? = null
    private var display: VirtualDisplay? = null
    private var capture: AudioCapture? = null
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var sync: MuxerSync? = null
    private var vPump: Pump? = null
    private var aPump: Pump? = null
    private var vThread: Thread? = null
    private var aThread: Thread? = null
    private var uri: Uri? = null
    private var fileName: String? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stop()
        }
    }

    fun currentSize(): Long = try { pfd?.statSize ?: 0L } catch (e: Exception) { 0L }

    private fun screenMetrics(): Triple<Int, Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dpi = context.resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            Triple(b.width(), b.height(), dpi)
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            Triple(m.widthPixels, m.heightPixels, dpi)
        }
    }

    private fun videoFormat(w: Int, h: Int, fps: Int, bitrate: Int): MediaFormat =
        MediaFormat.createVideoFormat(mime, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

    /** Starts recording. Returns an optional user-facing notice (e.g. fps/quality fallback). Throws RecordException on failure. */
    fun start(): String? {
        val notes = ArrayList<String>()
        try {
            val (sw, sh, dpi) = screenMetrics()
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val wantShort = RecordMath.targetShortSide(req.quality)

            var chosenSize: Pair<Int, Int>? = null
            var chosenFps = 0
            var chosenName: String? = null
            val fpsList = DeviceCapabilities.fpsOptions.filter { it <= req.fps }.sortedDescending().ifEmpty { listOf(30) }
            sizeLoop@ for (ts in listOf(2160, 1440, 1080, 720).filter { it <= wantShort }) {
                val size = RecordMath.outputSize(sw, sh, ts, req.orientation)
                for (f in fpsList) {
                    val br = RecordMath.bitrate(size.first, size.second, f, req.bitrateLevel)
                    val name = list.findEncoderForFormat(videoFormat(size.first, size.second, f, br))
                    if (name != null) {
                        chosenSize = size
                        chosenFps = f
                        chosenName = name
                        break@sizeLoop
                    }
                }
            }
            val size = chosenSize
            val codecName = chosenName
            if (size == null || codecName == null) {
                throw RecordException("این دستگاه هیچ‌یک از ترکیب‌های کیفیت و FPS انتخاب‌شده را پشتیبانی نمی‌کند.")
            }
            val (w, h) = size
            if (chosenFps != req.fps) notes.add("نرخ فریم ${req.fps} روی این دستگاه ممکن نبود؛ با $chosenFps FPS ضبط می‌شود.")
            val wantedShort = minOf(wantShort, minOf(sw, sh))
            if (minOf(w, h) < wantedShort - 2) notes.add("کیفیت ${req.quality} ممکن نبود؛ با ${minOf(w, h)}p ضبط می‌شود.")

            var bitrate = RecordMath.bitrate(w, h, chosenFps, req.bitrateLevel)
            val info = list.codecInfos.firstOrNull { it.name == codecName }
            if (info != null) {
                bitrate = try {
                    info.getCapabilitiesForType(mime).videoCapabilities.bitrateRange.clamp(bitrate)
                } catch (e: Exception) {
                    bitrate
                }
            }

            val v = MediaCodec.createByCodecName(codecName)
            codecV = v
            v.configure(videoFormat(w, h, chosenFps, bitrate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = v.createInputSurface()
            v.start()

            com.astra.recorder.audio.dsp.VoiceChainFactory.apply(context)
            val cap = AudioCapture(projection, req.audioMode)
            cap.open(PermissionHelper.mic(context))
            cap.notice?.let { notes.add(it) }
            if (cap.isActive) {
                val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, AudioCapture.SAMPLE_RATE, 2).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                val a = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                codecA = a
                a.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                a.start()
                capture = cap
            } else {
                cap.release()
            }

            val name = VideoStorage.newFileName()
            val u = VideoStorage.create(context, name) ?: throw RecordException("ساخت فایل در پوشه Movies ممکن نشد.")
            uri = u
            fileName = name
            val p = context.contentResolver.openFileDescriptor(u, "rw") ?: throw RecordException("باز کردن فایل خروجی ممکن نشد.")
            pfd = p
            val m = MediaMuxer(p.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val s = MuxerSync(m, if (codecA != null) 2 else 1)
            sync = s
            vPump = Pump(v, s)
            aPump = codecA?.let { Pump(it, s) }

            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            display = projection.createVirtualDisplay(
                "ASTRA-Recorder", w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null
            ) ?: throw RecordException("ساخت صفحه مجازی ممکن نشد.")

            vThread = Thread({ videoLoop() }, "astra-video").also { it.start() }
            if (capture != null) aThread = Thread({ audioLoop() }, "astra-audio").also { it.start() }
            return if (notes.isEmpty()) null else notes.joinToString(" ")
        } catch (e: Exception) {
            stopped.set(true)
            releaseAll()
            uri?.let { VideoStorage.delete(context, it) }
            throw if (e is RecordException) e else RecordException("شروع ضبط ناموفق بود: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun videoLoop() {
        val v = codecV ?: return
        val pump = vPump ?: return
        try {
            while (!stopRequested) pump.drain(10_000)
            v.signalEndOfInputStream()
            val end = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < end) {
                if (pump.drain(50_000)) break
            }
        } catch (e: Exception) {
            if (!stopRequested) listener.onFatalError("خطا در انکودر تصویر: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun audioLoop() {
        val cap = capture ?: return
        val codec = codecA ?: return
        val pump = aPump ?: return
        val pcm = ShortArray(AudioCapture.FRAMES * 2)
        var samples = 0L
        var baseUs = -1L
        try {
            cap.start()
            while (!stopRequested) {
                val n = cap.read(pcm)
                if (n < 0) break
                if (baseUs < 0) baseUs = System.nanoTime() / 1000 - AudioCapture.FRAMES * 1_000_000L / AudioCapture.SAMPLE_RATE
                AudioHooks.chain.process(pcm, n, 2)
                val pts = baseUs + samples * 1_000_000L / AudioCapture.SAMPLE_RATE
                samples += n
                feed(codec, pump, pcm, n, pts)
            }
        } catch (e: Exception) {
            // audio failure must not kill the video; EOS below finalizes the audio track
        } finally {
            try {
                var idx = -1
                var tries = 0
                while (idx < 0 && tries < 20) {
                    idx = codec.dequeueInputBuffer(50_000)
                    if (idx < 0) pump.drain(0)
                    tries++
                }
                if (idx >= 0) {
                    val pts = (if (baseUs < 0) System.nanoTime() / 1000 else baseUs) + samples * 1_000_000L / AudioCapture.SAMPLE_RATE
                    codec.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    val end = System.currentTimeMillis() + 2000
                    while (System.currentTimeMillis() < end) {
                        if (pump.drain(50_000)) break
                    }
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun feed(codec: MediaCodec, pump: Pump, pcm: ShortArray, frames: Int, ptsUs: Long) {
        var idx = -1
        var tries = 0
        while (idx < 0 && tries < 50) {
            idx = codec.dequeueInputBuffer(10_000)
            if (idx < 0) pump.drain(0)
            tries++
        }
        if (idx < 0) return
        val buf = codec.getInputBuffer(idx) ?: return
        buf.clear()
        buf.order(ByteOrder.LITTLE_ENDIAN)
        buf.asShortBuffer().put(pcm, 0, frames * 2)
        codec.queueInputBuffer(idx, 0, frames * 4, ptsUs, 0)
        pump.drain(0)
    }

    /** Requests stop; finalization runs on a background thread. Idempotent. */
    fun stop(blocking: Boolean = false) {
        if (!stopped.compareAndSet(false, true)) return
        stopRequested = true
        if (blocking) finish() else Thread({ finish() }, "astra-stop").start()
    }

    private fun finish() {
        try { display?.release() } catch (e: Exception) { }
        display = null
        try { vThread?.join(6000) } catch (e: Exception) { }
        try { aThread?.join(6000) } catch (e: Exception) { }
        var saved = false
        val s = sync
        if (s != null && s.started) {
            try {
                muxer?.stop()
                saved = true
            } catch (e: Exception) {
                saved = false
            }
        }
        releaseAll()
        val u = uri
        if (u != null) {
            if (saved) VideoStorage.finalize(context, u) else VideoStorage.delete(context, u)
        }
        listener.onFinished(if (saved) u else null, fileName)
    }

    private fun releaseAll() {
        try { display?.release() } catch (e: Exception) { }
        display = null
        try { codecV?.stop() } catch (e: Exception) { }
        try { codecV?.release() } catch (e: Exception) { }
        try { codecA?.stop() } catch (e: Exception) { }
        try { codecA?.release() } catch (e: Exception) { }
        try { surface?.release() } catch (e: Exception) { }
        try { capture?.release() } catch (e: Exception) { }
        try { muxer?.release() } catch (e: Exception) { }
        try { pfd?.close() } catch (e: Exception) { }
        try { projection.unregisterCallback(projectionCallback) } catch (e: Exception) { }
        try { projection.stop() } catch (e: Exception) { }
    }
}
