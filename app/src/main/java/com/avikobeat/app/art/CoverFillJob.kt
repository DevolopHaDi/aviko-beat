package com.avikobeat.app.art

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.avikobeat.app.Nava
import com.avikobeat.app.Settings
import com.avikobeat.app.library.MediaStoreScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Finds covers for songs on the phone that have none, in the background,
// only while the phone charges on an unmetered network (Wi-Fi), so a long
// library gets its covers without using mobile data or battery. Only the
// artist and title are sent, as for covers looked up on screen; it does
// nothing when online covers are off in Settings. Runs through the system's
// JobScheduler (no extra library).
class CoverFillJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = Nava.scope.launch(Dispatchers.IO) {
            try {
                fill(applicationContext)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        // Try again at the next chance.
        return true
    }

    private suspend fun fill(context: Context) {
        if (com.avikobeat.app.Flavor.localOnly || !Settings.value.onlineCovers || !Nava.config.flag("onlineCovers") || !MediaStoreScanner.hasPermission(context)) return
        val songs = runCatching { MediaStoreScanner.scan(context, Settings.value.minDurationSec * 1000L) }.getOrDefault(emptyList())
        var asked = 0
        for (song in songs) {
            if (!kotlinx.coroutines.currentCoroutineContext().isActive || asked >= PER_RUN || !Settings.value.onlineCovers) break
            val usedNetwork = runCatching { Artwork.fillMissing(song) }.getOrDefault(false)
            if (usedNetwork) {
                asked++
                // Gentle on the sources: one song at a time, with a pause.
                delay(1_500)
            }
        }
    }

    companion object {
        private const val JOB_ID = 4107
        private const val PER_RUN = 150

        // The Myket build (Flavor.localOnly) looks nothing up online.
        fun cancel(context: Context) {
            runCatching { context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID) }
        }

        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            // 1.5.0 scheduled this job for any network plus a one-off pass
            // (id 4108, which the mood job used too); both go, and this job
            // is back to the 1.4.0 condition, Wi-Fi only.
            if (js.getPendingJob(4108)?.service?.className == CoverFillJob::class.java.name) runCatching { js.cancel(4108) }
            val old = js.getPendingJob(JOB_ID)
            if (old != null && old.networkType == JobInfo.NETWORK_TYPE_UNMETERED) return
            val info = JobInfo.Builder(JOB_ID, ComponentName(context, CoverFillJob::class.java))
                .setRequiresCharging(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPeriodic(12 * 60 * 60 * 1000L)
                .build()
            runCatching { js.schedule(info) }
        }
    }
}
