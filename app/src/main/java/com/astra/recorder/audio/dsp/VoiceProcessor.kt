package com.astra.recorder.audio.dsp

import android.content.Context
import com.astra.recorder.audio.AudioHooks
import com.astra.recorder.audio.AudioProcessor
import com.astra.recorder.settings.SettingsStore

/** Mono microphone processor: noise reduction followed by Studio Voice. Plugs into AudioHooks.micChain. */
class VoiceProcessor(noise: NoiseConfig?, studio: StudioConfig?, sampleRate: Int = 44100) : AudioProcessor {
    private val ns = noise?.let { NoiseSuppressor(it, sampleRate) }
    private val st = studio?.let { StudioChain(it, sampleRate) }
    private var work = DoubleArray(4096)

    override fun process(pcm: ShortArray, frames: Int, channels: Int) {
        if (channels != 1 || (ns == null && st == null)) return
        if (work.size < frames) work = DoubleArray(frames)
        for (i in 0 until frames) work[i] = pcm[i] / 32768.0
        ns?.process(work, frames)
        st?.process(work, frames)
        for (i in 0 until frames) {
            val v = (work[i] * 32768.0).toInt().coerceIn(-32768, 32767)
            pcm[i] = v.toShort()
        }
    }
}

object VoiceChainFactory {
    fun noiseConfig(s: SettingsStore): NoiseConfig? =
        if (!s.ncEnabled) null else NoiseConfig(
            strength = s.ncStrength, ambient = s.ncAmbient, wind = s.ncWind, vibration = s.ncVibration,
            impact = s.ncImpact, fan = s.ncFan, background = s.ncBackground, speech = s.ncSpeech, multiStage = s.ncMultiStage
        )

    fun studioConfig(s: SettingsStore): StudioConfig? =
        if (!s.studioEnabled) null else StudioConfig(
            preset = s.studioPreset, ai = s.stAi, boost = s.stBoost, boostAmount = s.stBoostAmount, eq = s.stEq,
            comp = s.stComp, limiter = s.stLimiter, deEsser = s.stDeEsser, gate = s.stGate, wind = s.stWind,
            warmthDb = s.stWarmth, presenceDb = s.stPresence, airDb = s.stAir, compAmount = s.stCompAmount,
            deEssAmount = s.stDeEssAmount, ceilingDb = s.stCeiling, gateThrDb = s.stGateThr
        )

    fun create(s: SettingsStore): VoiceProcessor? {
        val n = noiseConfig(s)
        val st = studioConfig(s)
        return if (n == null && st == null) null else VoiceProcessor(n, st)
    }

    /** Called when a recording starts: builds a fresh processor from the saved settings. */
    fun apply(context: Context) {
        val p = create(SettingsStore(context.applicationContext))
        AudioHooks.micChain.set(if (p == null) emptyList() else listOf(p))
    }
}
