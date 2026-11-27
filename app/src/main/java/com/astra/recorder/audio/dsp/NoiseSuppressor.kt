package com.astra.recorder.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

data class NoiseConfig(
    val strength: Float = 0.6f,
    val ambient: Boolean = true,
    val wind: Boolean = true,
    val vibration: Boolean = true,
    val impact: Boolean = true,
    val fan: Boolean = true,
    val background: Boolean = true,
    val speech: Boolean = true,
    val multiStage: Boolean = true
)

/**
 * ASTRA noise reduction: STFT (1024 / hop 512, sqrt-Hann) with adaptive noise tracking, decision-directed Wiener gain,
 * speech-presence protection, tonal (fan) emphasis, wind low-frequency control and impact ducking.
 * Classical adaptive DSP (no neural network). Latency: 1024 samples. Mono, in place.
 */
class NoiseSuppressor(private val c: NoiseConfig, sampleRate: Int = 44100) {
    companion object {
        const val N = 1024
        const val H = 512
        const val K = 513
        private const val EPS = 1e-12
    }

    private val fft = Fft(N)
    private val win = DoubleArray(N) { sqrt(0.5 - 0.5 * cos(2.0 * PI * (it + 0.5) / N)) }
    private val hp = Biquad.design(Biquad.Kind.HighPass, 80.0, 0.7071, 0.0, sampleRate.toDouble())
    private val s = c.strength.toDouble().coerceIn(0.0, 1.0)
    private val bypass = s < 0.01

    private val inBuf = DoubleArray(N)
    private var inCount = 0
    private val acc = DoubleArray(N)
    private val q = DoubleArray(1 shl 14)
    private var qHead = 0
    private var qSize = 0

    private val re = DoubleArray(N)
    private val im = DoubleArray(N)
    private val p = DoubleArray(K)
    private val smooth = DoubleArray(K)
    private val noise = DoubleArray(K)
    private val cprev = DoubleArray(K)
    private val gprev = DoubleArray(K) { 1.0 }
    private val g = DoubleArray(K)
    private val gs = DoubleArray(K)
    private var inited = false
    private var frames = 0
    private var hold = 0
    private var pavg = 1e-9
    private var duck = 0

    init {
        repeat(N) { push(0.0) }
    }

    private fun push(v: Double) {
        q[(qHead + qSize) and (q.size - 1)] = v
        qSize++
    }

    private fun pop(): Double {
        val v = q[qHead]
        qHead = (qHead + 1) and (q.size - 1)
        qSize--
        return v
    }

    fun process(buf: DoubleArray, n: Int) {
        if (bypass) return
        for (i in 0 until n) {
            val y = if (c.multiStage && c.vibration) hp.process(buf[i]) else buf[i]
            inBuf[inCount++] = y
            if (inCount == N) {
                frame()
                System.arraycopy(inBuf, H, inBuf, 0, H)
                inCount = H
            }
            buf[i] = pop()
        }
    }

    private fun frame() {
        for (i in 0 until N) { re[i] = win[i] * inBuf[i]; im[i] = 0.0 }
        fft.transform(re, im, false)
        for (k in 0 until K) p[k] = re[k] * re[k] + im[k] * im[k] + EPS
        if (!inited) {
            for (k in 0 until K) { smooth[k] = p[k]; noise[k] = p[k] }
            inited = true
        }
        for (k in 0 until K) smooth[k] = 0.7 * smooth[k] + 0.3 * p[k]

        var sumS = 0.0
        var sumN = 0.0
        for (k in 7 until 79) { sumS += smooth[k]; sumN += noise[k] }
        val learning = frames < 20
        val speechNow = (sumS / (1.2 * sumN + EPS) > 4.0) && !learning
        if (speechNow) hold = 12 else if (hold > 0) hold--
        val inSpeech = hold > 0

        for (k in 0 until K) {
            val d = smooth[k] - noise[k]
            noise[k] = if (learning) noise[k] + 0.4 * d
            else if (d < 0) noise[k] + 0.2 * d
            else if (inSpeech) noise[k] * 1.0004
            else noise[k] + 0.03 * d
        }
        frames++

        val beta = (0.6 + 1.8 * s) * (if (c.ambient) 1.0 else 0.5)
        var gmin = 10.0.pow(-(8.0 + 27.0 * s) / 20.0)
        if (c.speech && inSpeech) gmin = max(gmin, min(0.35, sqrt(gmin)))

        for (k in 0 until K) {
            val nz = 1.2 * noise[k] + EPS
            var betak = beta
            if (c.fan) {
                var sum = 0.0
                for (j in (k - 6)..(k + 6)) if (j in 0 until K) sum += noise[j]
                if (noise[k] > 2.5 * (sum / 13.0)) betak *= 1.6
            }
            val gamma = p[k] / nz
            val xi = 0.92 * cprev[k] / nz + 0.08 * max(gamma - 1.0, 0.0)
            g[k] = max(xi / (xi + betak), gmin)
        }
        for (k in 0 until K) gs[k] = 0.25 * g[max(k - 1, 0)] + 0.5 * g[k] + 0.25 * g[min(k + 1, K - 1)]
        if (c.background && !inSpeech) for (k in 0 until K) gs[k] *= 0.5

        if (c.multiStage && c.wind) {
            var lf = 0.0
            var mid = EPS
            for (k in 1..6) lf += p[k]
            for (k in 7..70) mid += p[k]
            if (lf > 8.0 * mid) {
                val wg = sqrt((6.0 * mid / lf).coerceIn(0.03, 1.0))
                for (k in 0..9) {
                    val t = if (k >= 9) 1.0 else k / 9.0
                    gs[k] *= wg + (1.0 - wg) * t
                }
            }
        }
        if (c.multiStage && c.impact) {
            var logSum = 0.0
            var sum = 0.0
            for (k in 5..149) { logSum += ln(p[k]); sum += p[k] }
            val flat = exp(logSum / 145.0) / (sum / 145.0)
            var pb = 0.0
            for (k in 2..99) pb += p[k]
            if (pb > 10.0 * pavg && flat > 0.25 && frames > 20) duck = 3
            if (duck == 0) pavg = 0.98 * pavg + 0.02 * pb
            if (duck > 0) { for (k in 0 until K) gs[k] *= 0.2; duck-- }
        }
        for (k in 0 until K) {
            if (gs[k] < gprev[k]) gs[k] = 0.6 * gprev[k] + 0.4 * gs[k]
            gprev[k] = gs[k]
            cprev[k] = gs[k] * gs[k] * p[k]
        }
        for (k in 0 until K) {
            re[k] *= gs[k]; im[k] *= gs[k]
            if (k in 1 until N / 2) { re[N - k] *= gs[k]; im[N - k] *= gs[k] }
        }
        fft.transform(re, im, true)
        for (i in 0 until N) acc[i] += re[i] * win[i]
        for (i in 0 until H) push(acc[i])
        System.arraycopy(acc, H, acc, 0, H)
        for (i in H until N) acc[i] = 0.0
    }
}
