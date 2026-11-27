package com.astra.recorder.audio.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

fun interface Stage {
    fun process(buf: DoubleArray, n: Int)
}

internal fun coef(ms: Double, sr: Double): Double = if (ms <= 0.0) 0.0 else exp(-1.0 / (ms * 0.001 * sr))

class BiquadStage(private val bq: Biquad) : Stage {
    override fun process(buf: DoubleArray, n: Int) = bq.process(buf, n)
}

/** Downward expander with hysteresis and hold. */
class NoiseGate(thrDb: Double, rangeDb: Double = -30.0, sr: Double = 44100.0) : Stage {
    private val thr = 10.0.pow(thrDb / 20.0)
    private val close = 10.0.pow((thrDb - 4.0) / 20.0)
    private val floor = 10.0.pow(rangeDb / 20.0)
    private val cEnv = coef(8.0, sr)
    private val ga = coef(2.0, sr)
    private val gr = coef(100.0, sr)
    private val holdN = (0.12 * sr).toInt()
    private var env = 0.0
    private var gain = floor
    private var open = false
    private var hold = 0

    override fun process(buf: DoubleArray, n: Int) {
        for (i in 0 until n) {
            val v = buf[i]
            env = cEnv * env + (1 - cEnv) * abs(v)
            if (env > thr) { open = true; hold = holdN }
            else if (env < close) { if (hold > 0) hold-- else open = false }
            val t = if (open) 1.0 else floor
            val c = if (t > gain) ga else gr
            gain = c * gain + (1 - c) * t
            buf[i] = v * gain
        }
    }
}

/** Feed-forward peak compressor with soft knee. */
class Compressor(
    private val thrDb: Double, private val ratio: Double, attMs: Double = 10.0, relMs: Double = 120.0,
    private val kneeDb: Double = 6.0, makeupDb: Double = 0.0, sr: Double = 44100.0
) : Stage {
    private val makeup = 10.0.pow(makeupDb / 20.0)
    private val ca = coef(attMs, sr)
    private val cr = coef(relMs, sr)
    private val cDet = coef(60.0, sr)
    private var grDb = 0.0
    private var env = 1e-6

    override fun process(buf: DoubleArray, n: Int) {
        for (i in 0 until n) {
            val v = buf[i]
            val a = abs(v) + 1e-9
            val c = if (a > env) 0.0 else cDet
            env = c * env + (1 - c) * a
            val over = 20.0 * log10(env) - thrDb
            val red = when {
                2 * over < -kneeDb -> 0.0
                2 * abs(over) <= kneeDb -> (1 - 1 / ratio) * (over + kneeDb / 2).pow(2) / (2 * kneeDb)
                else -> (1 - 1 / ratio) * over
            }
            val cc = if (red > grDb) ca else cr
            grDb = cc * grDb + (1 - cc) * red
            buf[i] = v * 10.0.pow(-grDb / 20.0) * makeup
        }
    }
}

/** Look-ahead peak limiter. The output never exceeds the ceiling. */
class Limiter(ceilDb: Double, lookMs: Double = 1.5, relMs: Double = 60.0, sr: Double = 44100.0) : Stage {
    private val ceil = 10.0.pow(ceilDb / 20.0)
    private val len = max(1, (lookMs * 0.001 * sr).toInt())
    private val delay = DoubleArray(len)
    private val peaks = DoubleArray(len)
    private var pos = 0
    private var gain = 1.0
    private val ca = coef(lookMs / 3.0, sr)
    private val cr = coef(relMs, sr)

    override fun process(buf: DoubleArray, n: Int) {
        for (i in 0 until n) {
            val x = buf[i]
            val d = delay[pos]
            // the peak window must contain the delayed sample d itself (still stored in peaks[pos]) plus every newer one
            var peak = abs(x)
            for (p in peaks) if (p > peak) peak = p
            delay[pos] = x
            peaks[pos] = abs(x)
            pos = (pos + 1) % len
            val tgt = if (peak <= ceil) 1.0 else ceil / peak
            val c = if (tgt < gain) ca else cr
            gain = c * gain + (1 - c) * tgt
            buf[i] = (d * min(gain, tgt)).coerceIn(-ceil, ceil)
        }
    }
}

/** Split-band de-esser: attenuates the 4-9 kHz sibilance band only when it exceeds the threshold. */
class DeEsser(thrDb: Double, private val ratio: Double = 4.0, f0: Double = 6500.0, sr: Double = 44100.0) : Stage {
    private val bp = Biquad.design(Biquad.Kind.BandPass, f0, 1.2, 0.0, sr)
    private val thr = 10.0.pow(thrDb / 20.0)
    private val ca = coef(1.0, sr)
    private val cr = coef(40.0, sr)
    private var env = 0.0
    private var gain = 1.0

    override fun process(buf: DoubleArray, n: Int) {
        for (i in 0 until n) {
            val v = buf[i]
            val band = bp.process(v)
            val a = abs(band)
            val c = if (a > env) ca else cr
            env = c * env + (1 - c) * a
            val t = if (env <= thr) 1.0 else (thr / env).pow(1 - 1 / ratio)
            val cg = if (t < gain) ca else cr
            gain = cg * gain + (1 - cg) * t
            buf[i] = v - band * (1 - gain)
        }
    }
}

/** Speech-gated slow auto-leveler (the leveling part of "AI Voice Enhancement"; adaptive DSP, not a neural net). */
class Leveler(private val targetDb: Double = -20.0, private val maxUp: Double = 9.0, private val maxDown: Double = -6.0, sr: Double = 44100.0) : Stage {
    private val cm = coef(200.0, sr)
    private val ca = coef(300.0, sr)
    private val cr = coef(1500.0, sr)
    private val gate = 10.0.pow(-45.0 / 20.0)
    private var ms = 0.0
    private var gdb = 0.0

    override fun process(buf: DoubleArray, n: Int) {
        for (i in 0 until n) {
            val v = buf[i]
            ms = cm * ms + (1 - cm) * v * v
            val rms = sqrt(ms)
            if (rms > gate) {
                val want = min(maxUp, max(maxDown, targetDb - 20.0 * log10(rms)))
                val c = if (want < gdb) ca else cr
                gdb = c * gdb + (1 - c) * want
            } else {
                // pause / noise floor: slowly return to unity instead of keeping the last (up to +9 dB) boost on the noise
                gdb = cr * gdb
            }
            buf[i] = v * 10.0.pow(gdb / 20.0)
        }
    }
}

/** Gentle "air" exciter: soft-saturates the band above ~3.5 kHz and adds only the harmonic residue, so quiet signals are untouched. */
class Exciter(private val amount: Double, sr: Double = 44100.0) : Stage {
    private val hp = Biquad.design(Biquad.Kind.HighPass, 3500.0, 0.7071, 0.0, sr)

    override fun process(buf: DoubleArray, n: Int) {
        for (i in 0 until n) {
            val v = buf[i]
            val band = hp.process(v)
            buf[i] = v + amount * (tanh(4.0 * band) * 0.25 - band)
        }
    }
}
