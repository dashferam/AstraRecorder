package com.astra.recorder.media

import android.media.MediaCodecInfo
import android.media.MediaCodecList

/** Queries the real H.264 hardware/software encoders of this device. */
object DeviceCapabilities {
    data class Quality(val label: String, val width: Int, val height: Int)

    val qualities = listOf(
        Quality("720p", 1280, 720),
        Quality("1080p", 1920, 1080),
        Quality("1440p", 2560, 1440),
        Quality("4K", 3840, 2160)
    )
    val fpsOptions = listOf(24, 30, 45, 60, 80, 100, 120)

    private val caps: List<MediaCodecInfo.VideoCapabilities> by lazy {
        try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals("video/avc", true) } }
                .mapNotNull { runCatching { it.getCapabilitiesForType("video/avc").videoCapabilities }.getOrNull() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun find(label: String): Quality = qualities.firstOrNull { it.label == label } ?: qualities[1]

    fun supportsSize(q: Quality): Boolean = caps.any {
        runCatching { it.isSizeSupported(q.width, q.height) || it.isSizeSupported(q.height, q.width) }.getOrDefault(false)
    }

    fun supportsRate(q: Quality, fps: Int): Boolean = caps.any {
        runCatching {
            it.areSizeAndRateSupported(q.width, q.height, fps.toDouble()) ||
                it.areSizeAndRateSupported(q.height, q.width, fps.toDouble())
        }.getOrDefault(false)
    }

    fun maxFps(q: Quality): Int = fpsOptions.filter { supportsRate(q, it) }.maxOrNull() ?: 0
}
