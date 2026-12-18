package com.avikobeat.app.sound

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// GitHub build: the sound of the songs is never measured (no WorkManager in
// this build, no background work, nothing in Settings). Same calls as the
// Myket build's SoundJobs, all doing nothing.
object SoundJobs {
    const val available = false
    val running: StateFlow<Boolean> = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = MutableStateFlow(false)
    fun start(context: Context) = Unit
    fun pause(context: Context) = Unit
    fun resume(context: Context) = Unit
}
