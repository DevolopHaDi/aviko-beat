package com.avikobeat.app.sound

import android.content.Context
import android.media.AudioManager
import android.os.Process
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.avikobeat.app.Flavor
import com.avikobeat.app.Nava
import com.avikobeat.app.Settings
import com.avikobeat.app.library.MediaStoreScanner
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// Myket build: measures the sound of the phone's songs in the background
// (SoundStore) for the mixes. WorkManager is a dependency of this build only.
// Two periodic jobs, both only when the battery is not low and storage not
// low, never needing a network:
//  - "sound-charging": while charging and idle (overnight), long runs
//    (up to CHARGING_SONGS songs or CHARGING_MS);
//  - "sound-trickle": otherwise, a few songs (TRICKLE_SONGS in TRICKLE_MS)
//    every 30 minutes, so a phone that never idles on the charger still
//    gets there.
// On a thread of the lowest priority, one song at a time, a pause between
// songs (longer while music plays). Cancellable: the system or Pause in
// Settings stops it between songs; what was measured stays (incremental by
// the file's fingerprint).
object SoundJobs {
    const val available = true
    const val CHARGING_SONGS = 600
    const val CHARGING_MS = 9 * 60_000L
    const val TRICKLE_SONGS = 30
    const val TRICKLE_MS = 90_000L
    const val TRICKLE = "sound-trickle"
    const val CHARGING = "sound-charging"
    private const val PREFS = "sound_jobs"

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused
    @Volatile private var loaded = false

    private fun load(context: Context) {
        if (loaded) return
        _paused.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("paused", false)
        loaded = true
    }

    fun constraints(charging: Boolean): Constraints = Constraints.Builder()
        .setRequiresBatteryNotLow(true)
        .setRequiresStorageNotLow(true)
        .apply { if (charging) { setRequiresCharging(true); setRequiresDeviceIdle(true) } }
        .build()

    fun start(context: Context) {
        load(context)
        if (!Flavor.localOnly || _paused.value) return
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            CHARGING, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SoundWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints(charging = true)).setInputData(workDataOf("charging" to true)).build(),
        )
        wm.enqueueUniquePeriodicWork(
            TRICKLE, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SoundWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints(charging = false)).setInputData(workDataOf("charging" to false)).build(),
        )
    }

    fun pause(context: Context) {
        load(context)
        _paused.value = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("paused", true).apply()
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(CHARGING)
        wm.cancelUniqueWork(TRICKLE)
    }

    fun resume(context: Context) {
        load(context)
        _paused.value = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("paused", false).apply()
        start(context)
    }

    // The lowest-priority single thread the measuring runs on.
    private val lowest by lazy {
        Executors.newSingleThreadExecutor { r ->
            Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST); r.run() }, "sound-analysis").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    internal suspend fun run(context: Context, charging: Boolean, isStopped: () -> Boolean): Int {
        load(context)
        if (!Flavor.localOnly || _paused.value || !MediaStoreScanner.hasPermission(context)) return 0
        _running.value = true
        try {
            return withContext(lowest) {
                val songs = runCatching { MediaStoreScanner.scan(context, Settings.value.minDurationSec * 1000L) }.getOrDefault(emptyList())
                val dao = Nava.db.dao()
                val played = runCatching { dao.stats().first() }.getOrDefault(emptyList()).associate { it.songId to it.playCount }
                val liked = runCatching { dao.favoriteIds().first().toSet() }.getOrDefault(emptySet())
                val audio = context.getSystemService(AudioManager::class.java)
                SoundStore.runBatch(
                    dao, songs, played, liked,
                    measure = { s ->
                        // Gentle on a small phone: a pause between songs, longer while music plays.
                        Thread.sleep(if (audio?.isMusicActive == true) 400 else 60)
                        SoundStore.measure(context, s)
                    },
                    maxSongs = if (charging) CHARGING_SONGS else TRICKLE_SONGS,
                    maxMs = if (charging) CHARGING_MS else TRICKLE_MS,
                    stop = { isStopped() || _paused.value },
                )
            }
        } finally {
            _running.value = false
        }
    }
}

class SoundWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { SoundJobs.run(applicationContext, inputData.getBoolean("charging", false)) { isStopped } }
        return Result.success()
    }
}
