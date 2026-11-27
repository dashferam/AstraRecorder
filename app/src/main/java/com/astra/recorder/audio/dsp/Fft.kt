package com.astra.recorder.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** In-place iterative radix-2 complex FFT. Inverse is scaled by 1/n. */
class Fft(private val n: Int) {

    private val cosT = DoubleArray(n / 2) {
        cos(2.0 * PI * it / n)
    }

    private val sinT = DoubleArray(n / 2) {
        sin(2.0 * PI * it / n)
    }

    private val rev = IntArray(n)

    init {
        require(n >= 2 && (n and (n - 1)) == 0) {
            "FFT size must be a power of two"
        }

        var bits = 0
        while ((1 shl bits) < n) bits++

        for (i in 0 until n) {
            var r = 0

            for (b in 0 until bits) {
                if (((i shr b) and 1) == 1) {
                    r = r or (1 shl (bits - 1 - b))
                }
            }

            rev[i] = r
        }
    }

    fun transform(
        re: DoubleArray,
        im: DoubleArray,
        inverse: Boolean
    ) {
        require(re.size >= n && im.size >= n) {
            "Input arrays must contain at least n elements"
        }

        for (i in 0 until n) {
            val j = rev[i]

            if (j > i) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr

                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        var size = 2

        while (size <= n) {
            val half = size / 2
            val step = n / size
            var start = 0

            while (start < n) {
                var k = 0

                for (j in start until start + half) {
                    val wr = cosT[k]
                    val wi = if (inverse) sinT[k] else -sinT[k]

                    val xr = re[j + half] * wr - im[j + half] * wi
                    val xi = re[j + half] * wi + im[j + half] * wr

                    re[j + half] = re[j] - xr
                    im[j + half] = im[j] - xi

                    re[j] = re[j] + xr
                    im[j] = im[j] + xi

                    k += step
                }

                start += size
            }

            size *= 2
        }

        if (inverse) {
            for (i in 0 until n) {
                re[i] = re[i] / n
                im[i] = im[i] / n
            }
        }
    }
}
