package com.astra.recorder.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordMathTest {
    @Test fun portraitDownscale() = assertEquals(Pair(720, 1600), RecordMath.outputSize(1080, 2400, 720, 0))
    @Test fun neverUpscales() = assertEquals(Pair(1080, 2400), RecordMath.outputSize(1080, 2400, 2160, 0))
    @Test fun forcedLandscape() = assertEquals(Pair(2400, 1080), RecordMath.outputSize(1080, 2400, 1080, 2))
    @Test fun landscapeScreenAuto() = assertEquals(Pair(1600, 720), RecordMath.outputSize(2400, 1080, 720, 0))
    @Test fun sizesAreEven() {
        val (w, h) = RecordMath.outputSize(1079, 2399, 721, 0)
        assertTrue(w % 2 == 0 && h % 2 == 0)
    }
    @Test fun bitrateOrdering() {
        assertTrue(RecordMath.bitrate(1080, 2400, 30, 1) < RecordMath.bitrate(1080, 2400, 30, 2))
        assertTrue(RecordMath.bitrate(1080, 2400, 30, 2) < RecordMath.bitrate(1080, 2400, 30, 3))
    }
    @Test fun bitrateLowerBound() = assertEquals(1_000_000, RecordMath.bitrate(100, 100, 1, 1))
    @Test fun targetShortSide() {
        assertEquals(2160, RecordMath.targetShortSide("4K"))
        assertEquals(1080, RecordMath.targetShortSide("unknown"))
    }
    @Test fun formats() {
        assertEquals("01:02:03", RecordMath.formatElapsed(3_723_000))
        assertEquals("1.5 MB", RecordMath.formatSize(1_572_864))
    }
}
