package com.astra.recorder.audio.dsp

import kotlin.math.pow

data class StudioPreset(
    val hpf: Double, val lowShelf: Double, val mud: Double, val presence: Double, val air: Double,
    val compThr: Double, val ratio: Double, val makeup: Double, val deEss: Double, val gateThr: Double, val extraGain: Double
)

data class StudioConfig(
    val preset: String = "natural",
    val ai: Boolean = true,
    val boost: Boolean = false,
    val boostAmount: Float = 0.3f,
    val eq: Boolean = true,
    val comp: Boolean = true,
    val limiter: Boolean = true,
    val deEsser: Boolean = true,
    val gate: Boolean = false,
    val wind: Boolean = true,
    val warmthDb: Float = 0f,
    val presenceDb: Float = 0f,
    val airDb: Float = 0f,
    val compAmount: Float = 1f,
    val deEssAmount: Float = 1f,
    val ceilingDb: Float = -1f,
    val gateThrDb: Float = -55f,
    val exciter: Boolean = false,
    val exciterAmount: Float = 0.5f
)

object StudioPresets {
    val all: Map<String, StudioPreset> = mapOf(
        "natural" to StudioPreset(70.0, 1.0, -0.5, 1.0, 1.5, -20.0, 2.0, 2.0, -30.0, -55.0, 0.0),
        "clear" to StudioPreset(90.0, -0.5, -2.0, 3.0, 2.5, -22.0, 3.0, 3.0, -28.0, -52.0, 0.0),
        "studio" to StudioPreset(80.0, 2.0, -2.0, 2.5, 3.0, -24.0, 3.5, 4.0, -30.0, -52.0, 1.0),
        "ultra" to StudioPreset(85.0, 3.0, -3.0, 4.0, 4.0, -26.0, 4.5, 5.0, -32.0, -50.0, 3.0)
    )
}

/** ASTRA STUDIO VOICE PRO chain: wind HPF -> HPF -> gate -> EQ -> de-esser -> leveler -> compressor -> boost -> limiter. Mono, in place. */
class StudioChain(c: StudioConfig, sampleRate: Int = 44100) {
    private val stages = ArrayList<Stage>()
    private val gain: Double
    private val ceil: Double

    init {
        val sr = sampleRate.toDouble()
        val p = StudioPresets.all[c.preset] ?: StudioPresets.all.getValue("natural")
        if (c.wind) stages.add(BiquadStage(Biquad.design(Biquad.Kind.HighPass, 100.0, 0.7071, 0.0, sr)))
        if (c.eq) stages.add(BiquadStage(Biquad.design(Biquad.Kind.HighPass, p.hpf, 0.7071, 0.0, sr)))
        if (c.gate) stages.add(NoiseGate(c.gateThrDb.toDouble(), sr = sr))
        if (c.eq) {
            stages.add(BiquadStage(Biquad.design(Biquad.Kind.LowShelf, 120.0, 0.7, p.lowShelf + c.warmthDb, sr)))
            stages.add(BiquadStage(Biquad.design(Biquad.Kind.Peak, 300.0, 1.0, p.mud, sr)))
            stages.add(BiquadStage(Biquad.design(Biquad.Kind.Peak, 3300.0, 0.9, p.presence + c.presenceDb, sr)))
            stages.add(BiquadStage(Biquad.design(Biquad.Kind.HighShelf, 10500.0, 0.7, p.air + c.airDb, sr)))
        }
        if (c.exciter) stages.add(Exciter(c.exciterAmount.toDouble().coerceIn(0.0, 1.0), sr))
        if (c.deEsser) stages.add(DeEsser(p.deEss + (1.0 - c.deEssAmount) * 10.0, 4.0, sr = sr))
        if (c.ai) stages.add(Leveler(sr = sr))
        if (c.comp) {
            val amt = c.compAmount.toDouble()
            stages.add(Compressor(p.compThr, 1.0 + (p.ratio - 1.0) * amt, 10.0, 120.0, 6.0, p.makeup * amt, sr))
        }
        gain = 10.0.pow(((if (c.boost) c.boostAmount * 9.0 else 0.0) + p.extraGain) / 20.0)
        if (c.limiter) {
            stages.add(Limiter(c.ceilingDb.toDouble(), sr = sr))
            ceil = 10.0.pow(c.ceilingDb / 20.0)
        } else {
            ceil = 0.98
        }
    }

    fun process(buf: DoubleArray, n: Int) {
        val last = stages.size
        for ((idx, s) in stages.withIndex()) {
            // apply boost right before the limiter (or at the end when there is no limiter)
            if (idx == last - 1 && stages[idx] is Limiter) for (i in 0 until n) buf[i] *= gain
            s.process(buf, n)
        }
        if (stages.isEmpty() || stages.last() !is Limiter) {
            for (i in 0 until n) buf[i] = (buf[i] * gain).coerceIn(-ceil, ceil)
        }
    }
}
