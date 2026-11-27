package com.astra.recorder.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DspTest {
    private var seed = 12345L
    private fun rnd(): Double { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 11).toDouble() / (1L shl 53)) * 2.0 - 1.0 }
    private fun rms(x: DoubleArray, a: Int, b: Int): Double { var s = 0.0; for (i in a until b) s += x[i] * x[i]; return sqrt(s / (b - a)) }
    private fun db(v: Double) = 20 * log10(v + 1e-12)

    @Test fun fftRoundTrip() {
        val f = Fft(64); val re = DoubleArray(64) { sin(it * 0.3) }; val im = DoubleArray(64); val orig = re.copyOf()
        f.transform(re, im, false); f.transform(re, im, true)
        for (i in 0 until 64) assertEquals(orig[i], re[i], 1e-9)
    }

    @Test fun highPassAttenuatesLowFrequencies() {
        val bq = Biquad.design(Biquad.Kind.HighPass, 80.0, 0.7071, 0.0, 44100.0)
        val low = DoubleArray(44100) { sin(2 * PI * 40 * it / 44100.0) }; bq.process(low, low.size)
        assertTrue(db(rms(low, 20000, 44100)) - db(0.7071) < -9.0)
    }

    @Test fun limiterNeverExceedsCeiling() {
        val x = DoubleArray(44100) { 3.0 * sin(2 * PI * 220 * it / 44100.0) }
        Limiter(-1.0).process(x, x.size)
        val ceil = Math.pow(10.0, -1.0 / 20)
        assertTrue(x.maxOf { abs(it) } <= ceil + 1e-9)
    }

    @Test fun gateAttenuatesQuietNoiseAndPassesLoud() {
        val x = DoubleArray(44100) { rnd() * 0.002 }
        for (i in 22050 until 44100) x[i] += 0.2 * sin(2 * PI * 300 * i / 44100.0)
        NoiseGate(-50.0).process(x, x.size)
        assertTrue(rms(x, 4000, 20000) < 0.0005)
        assertTrue(rms(x, 30000, 44000) > 0.1)
    }

    @Test fun noiseSuppressorReducesStationaryNoise() {
        val n = 44100 * 4
        val x = DoubleArray(n) { rnd() * 0.05 }
        val before = rms(x, 44100 * 2, n)
        val ns = NoiseSuppressor(NoiseConfig(strength = 0.7f))
        var i = 0
        while (i + 1024 <= n) { val b = x.copyOfRange(i, i + 1024); ns.process(b, 1024); System.arraycopy(b, 0, x, i, 1024); i += 1024 }
        assertTrue(x.all { it.isFinite() })
        assertTrue(db(before) - db(rms(x, 44100 * 2, n)) > 10.0)
    }

    @Test fun studioChainStaysBelowCeilingOnHotInput() {
        for (preset in StudioPresets.all.keys) {
            val chain = StudioChain(StudioConfig(preset = preset, boost = true, boostAmount = 1f, gate = true))
            val x = DoubleArray(44100) { 0.95 * sin(2 * PI * 200 * it / 44100.0) + 0.3 * sin(2 * PI * 3000 * it / 44100.0) }
            chain.process(x, x.size)
            assertTrue(x.all { it.isFinite() && abs(it) <= 0.9 })
        }
    }
}
