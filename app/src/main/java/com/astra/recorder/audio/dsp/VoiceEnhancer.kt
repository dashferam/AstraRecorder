package com.astra.recorder.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class EnhanceConfig(
    val strength: Float = 0.7f,
    /** phone handling, grip/rolling thumps, wind rumble (low-frequency, non-speech) */
    val handling: Boolean = true,
    /** head scratching, clothing/hair rustle, taps (loud unvoiced mid-frequency noise) */
    val scratch: Boolean = true
)

/**
 * ASTRA ENHANCE VOICE: removes non-speech sounds that a classic stationary noise reducer cannot catch.
 *
 * Every 256 samples it analyses the last 1024 samples (FFT 2048): speech presence ("voicing", the normalised autocorrelation
 * of the 250-4000 Hz band), low/mid energy ratio, spectral centroid and a slow noise-floor tracker. Then, on a 512-sample delayed copy:
 *  - handling / wind / thumps (strong low band, nothing speech-like in the mids): cross-fades to a 4th-order 300 Hz high-pass;
 *  - scratching / rustle (loud, unvoiced, centroid below 4.5 kHz): ducks the signal, deeper the longer it lasts
 *    (short consonants are barely touched, sibilants above 4.5 kHz are protected);
 *  - voiced speech is never touched.
 * Classical adaptive DSP, not a neural network. Mono, in place. Latency: [LATENCY] samples.
 */
class VoiceEnhancer(private val c: EnhanceConfig, sampleRate: Int = 44100) {
    companion object {
        const val N = 1024
        const val FN = 2048
        const val H = 256
        const val LATENCY = 512
        private const val EPS = 1e-18
    }

    private val sr = sampleRate.toDouble()
    private val st = c.strength.toDouble().coerceIn(0.0, 1.0)
    private val bypass = st < 0.01
    private val fft = Fft(FN)
    private val win = DoubleArray(N) { 0.5 - 0.5 * cos(2.0 * PI * (it + 0.5) / N) }

    private fun bin(hz: Double) = (hz * FN / sr).toInt()
    private val k60 = bin(60.0)
    private val k250 = bin(250.0)
    private val k4k = bin(4000.0)
    private val k8k = bin(8000.0)
    private val lagMin = (sr / 400.0).toInt()
    private val lagMax = (sr / 70.0).toInt()

    private val ring = DoubleArray(N)
    private var rpos = 0
    private val delay = DoubleArray(LATENCY)
    private var dpos = 0
    private var hopCount = 0

    private val re = DoubleArray(FN)
    private val im = DoubleArray(FN)
    private val pw = DoubleArray(FN / 2 + 1)

    private var floor = -1.0
    private var floorLow = -1.0
    private var hops = 0
    private var voicedHold = 0
    private var handHold = 0
    private var noiseRun = 0

    private var tAll = 1.0
    private var handling = false
    private var gAll = 1.0
    private var w = 0.0

    private val hp1 = Biquad.design(Biquad.Kind.HighPass, 300.0, 0.5412, 0.0, sr)
    private val hp2 = Biquad.design(Biquad.Kind.HighPass, 300.0, 1.3066, 0.0, sr)
    private val ca = coef(4.0, sr)
    private val cr = coef(70.0, sr)
    private val minAll = 10.0.pow(-(4.0 + 12.0 * st) / 20.0)
    private val wMax = 0.5 + 0.5 * st

    fun process(buf: DoubleArray, n: Int) {
        if (bypass) return
        for (i in 0 until n) {
            val x = buf[i]
            ring[rpos] = x
            rpos = (rpos + 1) % N
            val xd = delay[dpos]
            delay[dpos] = x
            dpos = (dpos + 1) % LATENCY
            if (++hopCount == H) {
                hopCount = 0
                analyse()
            }
            val y1 = hp2.process(hp1.process(xd))
            gAll = (if (tAll < gAll) ca else cr) * gAll + (1.0 - (if (tAll < gAll) ca else cr)) * tAll
            val wt = if (handling) wMax else 0.0
            val cw = if (wt > w) ca else cr
            w = cw * w + (1.0 - cw) * wt
            buf[i] = gAll * (xd + w * (y1 - xd))
        }
    }

    private fun analyse() {
        // 1) spectrum of the Hann-windowed last N samples
        for (i in 0 until N) { re[i] = ring[(rpos + i) % N] * win[i]; im[i] = 0.0 }
        for (i in N until FN) { re[i] = 0.0; im[i] = 0.0 }
        fft.transform(re, im, false)
        var eLow = 0.0
        var eMid = 1e-12
        var eHf = 0.0
        var cn = 0.0
        var cd = 0.0
        for (k in 0..FN / 2) {
            val p = re[k] * re[k] + im[k] * im[k]
            if (k in k60 until k250) eLow += p
            if (k in k250 until k4k) eMid += p
            if (k in k4k until k8k) eHf += p
            if (k in k250 until k8k) { cn += k * p; cd += p }
        }
        val cen = cn / (cd + EPS) * sr / FN

        // 2) voicing: normalised autocorrelation of the 250..4000 Hz band (rectangular window, bias-corrected)
        for (i in 0 until N) { re[i] = ring[(rpos + i) % N]; im[i] = 0.0 }
        for (i in N until FN) { re[i] = 0.0; im[i] = 0.0 }
        fft.transform(re, im, false)
        for (k in 0..FN / 2) pw[k] = if (k in k250 until k4k) re[k] * re[k] + im[k] * im[k] else 0.0
        for (k in 0 until FN) { re[k] = 0.0; im[k] = 0.0 }
        for (k in k250 until k4k) { re[k] = pw[k]; re[FN - k] = pw[k] }
        fft.transform(re, im, true)
        val r0 = re[0] + EPS
        var voicing = -1.0
        for (lag in lagMin until lagMax) {
            val v = re[lag] / r0 * N / (N - lag)
            if (v > voicing) voicing = v
        }

        // 3) slow noise floors
        hops++
        val eAll = eMid + eHf
        if (floor < 0.0) { floor = eAll + 1e-12; floorLow = eLow + 1e-12 }
        val learning = hops < 60
        floor += (eAll - floor) * (if (learning) 0.3 else if (eAll < floor) 0.5 else 0.0005)
        floorLow += (eLow - floorLow) * (if (learning) 0.3 else if (eLow < floorLow) 0.5 else 0.0005)
        floor = max(floor, 1e-9)
        floorLow = max(floorLow, 1e-9)

        // 4) decisions
        if (voicing > 0.45 && eAll > floor * 4.0 && eLow < 15.0 * eMid) voicedHold = 4 else if (voicedHold > 0) voicedHold--
        val voiced = voicedHold > 0
        val loud = eAll > floor * 16.0

        val lowDom = eLow > 6.0 * eMid && eLow > floorLow * 20.0
        if (c.handling && !voiced && !learning && lowDom) handHold = 6 else if (handHold > 0) handHold--
        handling = handHold > 0

        val noisy = loud && !voiced && cen < 4500.0 && !learning
        if (c.scratch && noisy) noiseRun++ else noiseRun = max(0, noiseRun - 2)
        tAll = if (c.scratch && noiseRun > 0) {
            val depth = min(1.0, noiseRun / 17.0)
            10.0.pow(log10(minAll) * depth)
        } else 1.0
    }
}
