package com.astra.recorder.audio.dsp

import android.content.Context
import com.astra.recorder.audio.AudioHooks
import com.astra.recorder.audio.AudioProcessor
import com.astra.recorder.settings.SettingsStore
import kotlin.math.max

/** Mono microphone processor: noise reduction -> Enhance Voice -> Studio Voice. Plugs into AudioHooks.micChain. */
class VoiceProcessor(noise: NoiseConfig?, studio: StudioConfig?, enhance: EnhanceConfig? = null, sampleRate: Int = 44100) : AudioProcessor {
    private val ns = noise?.let { NoiseSuppressor(it, sampleRate) }
    private val enh = enhance?.let { VoiceEnhancer(it, sampleRate) }
    private val st = studio?.let { StudioChain(it, sampleRate) }
    private var work = DoubleArray(4096)

    /** Delay (in samples) that this chain adds to the microphone signal. */
    val latencySamples: Int =
        (if (noise != null && noise.strength >= 0.01f) NoiseSuppressor.N else 0) +
            (if (enhance != null && enhance.strength >= 0.01f) VoiceEnhancer.LATENCY else 0)

    override fun process(pcm: ShortArray, frames: Int, channels: Int) {
        if (channels != 1 || (ns == null && enh == null && st == null)) return
        if (work.size < frames) work = DoubleArray(frames)
        for (i in 0 until frames) work[i] = pcm[i] / 32768.0
        ns?.process(work, frames)
        enh?.process(work, frames)
        st?.process(work, frames)
        for (i in 0 until frames) {
            val x = work[i]
            val v = if (x.isFinite()) Math.round(x * 32768.0).toInt().coerceIn(-32768, 32767) else 0
            pcm[i] = v.toShort()
        }
    }
}

object VoiceChainFactory {
    fun enhanceConfig(s: SettingsStore): EnhanceConfig? =
        if (!s.enhEnabled) null else EnhanceConfig(strength = s.enhStrength, handling = s.enhHandling, scratch = s.enhScratch)

    fun noiseConfig(s: SettingsStore): NoiseConfig? = when {
        // Enhance Voice needs a working noise reducer underneath it, even if the user left plain noise cancellation off
        !s.ncEnabled && !s.enhEnabled -> null
        !s.ncEnabled -> NoiseConfig(strength = max(0.7f, s.enhStrength))
        else -> NoiseConfig(
            strength = if (s.enhEnabled) max(s.ncStrength, s.enhStrength) else s.ncStrength,
            ambient = s.ncAmbient, wind = s.ncWind, vibration = s.ncVibration,
            impact = s.ncImpact, fan = s.ncFan, background = s.ncBackground, speech = s.ncSpeech, multiStage = s.ncMultiStage
        )
    }

    fun studioConfig(s: SettingsStore): StudioConfig? {
        val tone = s.enhEnabled && s.enhTone
        return when {
            !s.studioEnabled && !s.enhEnabled -> null
            // Enhance Voice on while Studio Voice is off: use the "studio" preset as the tonal base
            !s.studioEnabled -> StudioConfig(preset = "studio", exciter = tone, exciterAmount = s.enhStrength)
            else -> StudioConfig(
                preset = s.studioPreset, ai = s.stAi, boost = s.stBoost, boostAmount = s.stBoostAmount, eq = s.stEq,
                comp = s.stComp, limiter = s.stLimiter, deEsser = s.stDeEsser, gate = s.stGate, wind = s.stWind,
                warmthDb = s.stWarmth, presenceDb = s.stPresence, airDb = s.stAir, compAmount = s.stCompAmount,
                deEssAmount = s.stDeEssAmount, ceilingDb = s.stCeiling, gateThrDb = s.stGateThr,
                exciter = tone, exciterAmount = s.enhStrength
            )
        }
    }

    fun create(s: SettingsStore): VoiceProcessor? {
        val n = noiseConfig(s)
        val e = enhanceConfig(s)
        val st = studioConfig(s)
        return if (n == null && e == null && st == null) null else VoiceProcessor(n, st, e)
    }

    /** Called when a recording starts: builds a fresh processor from the saved settings. */
    fun apply(context: Context) {
        val p = create(SettingsStore(context.applicationContext))
        AudioHooks.micChain.set(if (p == null) emptyList() else listOf(p))
    }
}
