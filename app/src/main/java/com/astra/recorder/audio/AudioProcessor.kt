package com.astra.recorder.audio

/**
 * Hook for audio processing (noise cancellation, studio voice...). Processors run on the capture thread,
 * on interleaved 16-bit PCM, in place, before AAC encoding. v3 will register the Rust engine here.
 */
interface AudioProcessor {
    fun process(pcm: ShortArray, frames: Int, channels: Int)
}

class AudioChain {
    @Volatile
    private var list: List<AudioProcessor> = emptyList()

    fun set(processors: List<AudioProcessor>) {
        list = processors.toList()
    }

    fun process(pcm: ShortArray, frames: Int, channels: Int) {
        for (p in list) p.process(pcm, frames, channels)
    }
}

object AudioHooks {
    /** Runs on the final stereo mix (system + mic), before AAC encoding. */
    val chain = AudioChain()

    /** Runs on the mono microphone signal only, before it is mixed with system audio (noise reduction + Studio Voice). */
    val micChain = AudioChain()
}
