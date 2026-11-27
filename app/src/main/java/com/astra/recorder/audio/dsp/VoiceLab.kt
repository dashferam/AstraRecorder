package com.astra.recorder.audio.dsp

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.astra.recorder.settings.SettingsStore
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

data class VoiceStats(val rmsDb: Double, val peakDb: Double, val floorDb: Double)

/** On-device voice test: records 5 s from the mic, runs the real chain offline, plays either version, and measures both. */
object VoiceLab {
    const val SR = 44100
    const val SECONDS = 5
    @Volatile
    private var stopFlag = false

    @SuppressLint("MissingPermission")
    fun record(): ShortArray? {
        val total = SR * SECONDS
        val min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, 8192) * 2)
        } catch (e: Exception) { return null }
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return null }
        val out = ShortArray(total)
        try {
            r.startRecording()
            var off = 0
            var zeros = 0
            while (off < total) {
                val c = r.read(out, off, minOf(2048, total - off))
                if (c < 0) return null
                if (c == 0) { if (++zeros > 200) return null; Thread.sleep(5) } else zeros = 0
                off += c
            }
        } catch (e: Exception) {
            return null
        } finally {
            try { r.stop() } catch (e: Exception) { }
            r.release()
        }
        return out
    }

    fun processed(orig: ShortArray, s: SettingsStore): ShortArray {
        val p = VoiceChainFactory.create(s) ?: return orig.copyOf()
        val latency = p.latencySamples
        val padded = ShortArray(orig.size + latency + 2048)
        System.arraycopy(orig, 0, padded, 0, orig.size)
        val block = ShortArray(1024)
        var i = 0
        while (i + 1024 <= padded.size) {
            System.arraycopy(padded, i, block, 0, 1024)
            p.process(block, 1024, 1)
            System.arraycopy(block, 0, padded, i, 1024)
            i += 1024
        }
        return padded.copyOfRange(latency, latency + orig.size)
    }

    fun stats(x: ShortArray): VoiceStats {
        var sum = 0.0
        var peak = 0
        for (v in x) { sum += v.toDouble() * v; peak = max(peak, abs(v.toInt())) }
        val rms = sqrt(sum / max(1, x.size)) / 32768.0
        val frame = 2048
        val levels = ArrayList<Double>()
        var i = 0
        while (i + frame <= x.size) {
            var s = 0.0
            for (j in i until i + frame) s += x[j].toDouble() * x[j]
            levels.add(sqrt(s / frame) / 32768.0)
            i += frame
        }
        levels.sort()
        val floor = if (levels.isEmpty()) rms else levels[(levels.size * 0.1).toInt()]
        fun db(v: Double) = 20.0 * log10(v + 1e-9)
        return VoiceStats(db(rms), db(peak / 32768.0), db(floor))
    }

    fun stopPlayback() { stopFlag = true }

    /** Blocking playback; call from a background thread. Returns false when the device could not play it. */
    fun play(x: ShortArray): Boolean {
        stopFlag = false
        val t = try {
            val min = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(max(min, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) { return false }
        try {
            t.play()
            var off = 0
            while (off < x.size && !stopFlag) {
                val c = t.write(x, off, minOf(2048, x.size - off))
                if (c < 0) break
                off += c
            }
            if (stopFlag) {
                // Stop button: cut the audio immediately instead of letting the buffered tail finish
                try { t.pause(); t.flush() } catch (e: Exception) { }
            } else {
                // wait until everything written has actually been played (a fixed sleep clipped the end on big buffers)
                val end = System.currentTimeMillis() + 1500
                while (t.playbackHeadPosition < x.size && System.currentTimeMillis() < end && !stopFlag) Thread.sleep(10)
            }
        } finally {
            try { t.stop() } catch (e: Exception) { }
            t.release()
        }
        return true
    }
}
