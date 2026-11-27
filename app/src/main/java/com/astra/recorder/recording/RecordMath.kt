package com.astra.recorder.recording

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure helpers (no Android dependencies) so they can be unit-tested on the JVM. */
object RecordMath {
    fun targetShortSide(quality: String): Int = when (quality) {
        "720p" -> 720
        "1440p" -> 1440
        "4K" -> 2160
        else -> 1080
    }

    private fun even(v: Int): Int = max(2, (v / 2) * 2)

    /** Output size keeping the screen aspect ratio. Never upscales. orientation: 0 auto, 1 portrait, 2 landscape. */
    fun outputSize(screenW: Int, screenH: Int, targetShort: Int, orientation: Int): Pair<Int, Int> {
        val s = min(screenW, screenH)
        val l = max(screenW, screenH)
        val ts = min(targetShort, s)
        val newShort = even(ts)
        val newLong = even((l.toDouble() * ts / s).roundToInt())
        val portrait = when (orientation) {
            1 -> true
            2 -> false
            else -> screenW <= screenH
        }
        return if (portrait) Pair(newShort, newLong) else Pair(newLong, newShort)
    }

    /** level: 1 low, 2 medium, 3 high. Result is clamped to a sane range; the engine clamps again to the encoder's range. */
    fun bitrate(w: Int, h: Int, fps: Int, level: Int): Int {
        val bpp = when (level) {
            1 -> 0.05
            3 -> 0.12
            else -> 0.08
        }
        val v = w.toDouble() * h * fps * bpp
        return v.coerceIn(1_000_000.0, 200_000_000.0).toInt()
    }

    fun formatElapsed(ms: Long): String {
        val t = ms / 1000
        return String.format(Locale.US, "%02d:%02d:%02d", t / 3600, (t % 3600) / 60, t % 60)
    }

    fun formatSize(bytes: Long): String =
        if (bytes >= 1024L * 1024L * 1024L) String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        else String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
}
