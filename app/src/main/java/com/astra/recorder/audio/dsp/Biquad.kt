package com.astra.recorder.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** RBJ biquad filter (transposed direct form II), one channel. */
class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    enum class Kind { HighPass, LowPass, BandPass, Peak, LowShelf, HighShelf }

    private var z1 = 0.0
    private var z2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun process(buf: DoubleArray, n: Int) {
        for (i in 0 until n) buf[i] = process(buf[i])
    }

    companion object {
        fun design(kind: Kind, f0: Double, q: Double, gainDb: Double, sr: Double): Biquad {
            val w0 = 2.0 * PI * f0 / sr
            val cw = cos(w0)
            val sw = sin(w0)
            val al = sw / (2.0 * q)
            val a = 10.0.pow(gainDb / 40.0)
            val sq = 2.0 * sqrt(a) * (sw * 0.70710678)
            val b: DoubleArray
            val c: DoubleArray
            when (kind) {
                Kind.HighPass -> { b = doubleArrayOf((1 + cw) / 2, -(1 + cw), (1 + cw) / 2); c = doubleArrayOf(1 + al, -2 * cw, 1 - al) }
                Kind.LowPass -> { b = doubleArrayOf((1 - cw) / 2, 1 - cw, (1 - cw) / 2); c = doubleArrayOf(1 + al, -2 * cw, 1 - al) }
                Kind.BandPass -> { b = doubleArrayOf(al, 0.0, -al); c = doubleArrayOf(1 + al, -2 * cw, 1 - al) }
                Kind.Peak -> { b = doubleArrayOf(1 + al * a, -2 * cw, 1 - al * a); c = doubleArrayOf(1 + al / a, -2 * cw, 1 - al / a) }
                Kind.LowShelf -> {
                    b = doubleArrayOf(a * ((a + 1) - (a - 1) * cw + sq), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - sq))
                    c = doubleArrayOf((a + 1) + (a - 1) * cw + sq, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - sq)
                }
                Kind.HighShelf -> {
                    b = doubleArrayOf(a * ((a + 1) + (a - 1) * cw + sq), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - sq))
                    c = doubleArrayOf((a + 1) - (a - 1) * cw + sq, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - sq)
                }
            }
            return Biquad(b[0] / c[0], b[1] / c[0], b[2] / c[0], c[1] / c[0], c[2] / c[0])
        }
    }
}
