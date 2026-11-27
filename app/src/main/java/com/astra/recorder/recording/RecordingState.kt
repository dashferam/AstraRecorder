package com.astra.recorder.recording

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class RecStatus { Idle, Countdown, Recording, Stopping }

/** Observable recording state shared between RecordingService and the UI. */
object RecordingState {
    var status by mutableStateOf(RecStatus.Idle)
    var countdown by mutableIntStateOf(0)
    var elapsedMs by mutableLongStateOf(0L)
    var sizeBytes by mutableLongStateOf(0L)
    var notice by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var lastSavedName by mutableStateOf<String?>(null)

    fun resetCounters() {
        countdown = 0
        elapsedMs = 0L
        sizeBytes = 0L
    }
}
