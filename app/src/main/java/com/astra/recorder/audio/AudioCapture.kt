package com.astra.recorder.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import kotlin.math.max

/**
 * Captures system audio (AudioPlaybackCapture) and/or microphone and mixes them into stereo 16-bit PCM.
 * mode: 0 system only, 1 system + mic, 2 mic only, 3 none.
 */
class AudioCapture(private val projection: MediaProjection, private val mode: Int) {
    companion object {
        const val SAMPLE_RATE = 44100
        const val FRAMES = 1024
    }

    private var sys: AudioRecord? = null
    private var mic: AudioRecord? = null
    private val sysBuf = ShortArray(FRAMES * 2)
    private val micBuf = ShortArray(FRAMES)

    var notice: String? = null
        private set

    val isActive: Boolean get() = sys != null || mic != null

    @SuppressLint("MissingPermission")
    fun open(hasMicPermission: Boolean) {
        if (mode == 3) return
        if (!hasMicPermission) {
            notice = "مجوز میکروفن داده نشده؛ ویدیو بدون صدا ضبط می‌شود."
            return
        }
        val wantSys = mode == 0 || mode == 1
        val wantMic = mode == 1 || mode == 2
        if (wantSys) sys = createSystem()
        if (wantMic) mic = createMic()
        notice = when {
            wantSys && sys == null && wantMic && mic == null -> "ضبط صدا روی این دستگاه ممکن نشد؛ بدون صدا ضبط می‌شود."
            wantSys && sys == null -> "ضبط صدای سیستم ممکن نشد" + (if (mic != null) "؛ فقط میکروفن ضبط می‌شود." else "؛ بدون صدا ضبط می‌شود.")
            wantMic && mic == null -> "ضبط میکروفن ممکن نشد" + (if (sys != null) "؛ فقط صدای سیستم ضبط می‌شود." else "؛ بدون صدا ضبط می‌شود.")
            else -> null
        }
    }

    @SuppressLint("MissingPermission")
    private fun createSystem(): AudioRecord? = try {
        val cfg = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val fmt = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(cfg)
            .setAudioFormat(fmt)
            .setBufferSizeInBytes(max(min, FRAMES * 4) * 4)
            .build()
        if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null }
    } catch (e: Exception) {
        null
    }

    @SuppressLint("MissingPermission")
    private fun createMic(): AudioRecord? = try {
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(
            MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(min, FRAMES * 2) * 4
        )
        if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null }
    } catch (e: Exception) {
        null
    }

    fun start() {
        try { sys?.startRecording() } catch (e: Exception) { sys?.release(); sys = null }
        try { mic?.startRecording() } catch (e: Exception) { mic?.release(); mic = null }
    }

    /** Fills [out] with FRAMES stereo frames. Returns FRAMES, or -1 on error. */
    fun read(out: ShortArray): Int {
        val s = sys
        val m = mic
        if (s == null && m == null) return -1
        if (s != null && !fill(s, sysBuf, FRAMES * 2)) return -1
        if (m != null && !fill(m, micBuf, FRAMES)) return -1
        if (m != null) AudioHooks.micChain.process(micBuf, FRAMES, 1)
        val g = if (s != null && m != null) 0.75f else 1f
        for (i in 0 until FRAMES) {
            var l = 0
            var r = 0
            if (s != null) { l += sysBuf[2 * i]; r += sysBuf[2 * i + 1] }
            if (m != null) { val v = micBuf[i].toInt(); l += v; r += v }
            out[2 * i] = clamp((l * g).toInt())
            out[2 * i + 1] = clamp((r * g).toInt())
        }
        return FRAMES
    }

    private fun fill(r: AudioRecord, buf: ShortArray, n: Int): Boolean {
        var off = 0
        while (off < n) {
            val c = r.read(buf, off, n - off)
            if (c < 0) return false
            off += c
        }
        return true
    }

    private fun clamp(v: Int): Short = (if (v > 32767) 32767 else if (v < -32768) -32768 else v).toShort()

    fun release() {
        try { sys?.stop() } catch (e: Exception) { }
        try { mic?.stop() } catch (e: Exception) { }
        sys?.release()
        mic?.release()
        sys = null
        mic = null
    }
}
