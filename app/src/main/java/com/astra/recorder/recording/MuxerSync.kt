package com.astra.recorder.recording

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.nio.ByteBuffer

/**
 * Thread-safe MediaMuxer wrapper: starts the muxer when all expected tracks are added, queues samples that
 * arrive earlier, and rebases all timestamps to a common origin (keeping each track strictly increasing).
 */
class MuxerSync(private val muxer: MediaMuxer, private val expectedTracks: Int) {
    @Volatile
    var started = false
        private set

    private var added = 0
    private var origin = Long.MAX_VALUE
    private val lastPts = HashMap<Int, Long>()

    private class Pending(val track: Int, val data: ByteArray, val flags: Int, val pts: Long)

    private val pending = ArrayList<Pending>()

    @Synchronized
    fun addTrack(format: MediaFormat): Int {
        val t = muxer.addTrack(format)
        added++
        if (added == expectedTracks) {
            muxer.start()
            started = true
            flush()
        }
        return t
    }

    @Synchronized
    fun write(track: Int, buf: ByteBuffer, info: MediaCodec.BufferInfo) {
        val data = ByteArray(info.size)
        buf.get(data)
        if (!started) {
            if (info.presentationTimeUs < origin) origin = info.presentationTimeUs
            pending.add(Pending(track, data, info.flags, info.presentationTimeUs))
        } else {
            writeNow(track, data, info.flags, info.presentationTimeUs)
        }
    }

    private fun flush() {
        for (p in pending) if (p.pts < origin) origin = p.pts
        for (p in pending) writeNow(p.track, p.data, p.flags, p.pts)
        pending.clear()
    }

    private fun writeNow(track: Int, data: ByteArray, flags: Int, pts: Long) {
        if (origin == Long.MAX_VALUE) origin = pts
        var rel = pts - origin
        if (rel < 0) rel = 0
        val last = lastPts[track]
        if (last != null && rel <= last) rel = last + 1
        lastPts[track] = rel
        val bi = MediaCodec.BufferInfo()
        bi.set(0, data.size, rel, flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
        try {
            muxer.writeSampleData(track, ByteBuffer.wrap(data), bi)
        } catch (e: Exception) {
            // drop a bad sample rather than killing the whole recording
        }
    }
}
