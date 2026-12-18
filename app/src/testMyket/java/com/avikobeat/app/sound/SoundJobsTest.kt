package com.avikobeat.app.sound

import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.avikobeat.app.Flavor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Myket build only (src/testMyket): the background measuring is two
// periodic WorkManager jobs, never needing a network: a long one while
// charging and idle, a short one otherwise, both only with the battery and
// storage not low. Pause in Settings cancels both and is remembered; Resume
// schedules them again. A paused run measures nothing.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SoundJobsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        Flavor.overrideLocalOnly = true
    }

    @After fun tearDown() {
        SoundJobs.resume(context)
        Flavor.overrideLocalOnly = null
    }

    private fun infos(name: String) = WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()

    @Test fun startSchedulesChargingAndTrickleJobs() {
        SoundJobs.resume(context)
        val charging = infos(SoundJobs.CHARGING).single()
        val trickle = infos(SoundJobs.TRICKLE).single()
        assertEquals(WorkInfo.State.ENQUEUED, charging.state)
        assertEquals(WorkInfo.State.ENQUEUED, trickle.state)
        with(charging.constraints) {
            assertTrue(requiresCharging()); assertTrue(requiresDeviceIdle()); assertTrue(requiresBatteryNotLow()); assertTrue(requiresStorageNotLow())
            assertEquals(androidx.work.NetworkType.NOT_REQUIRED, requiredNetworkType)
        }
        with(trickle.constraints) {
            assertFalse(requiresCharging()); assertTrue(requiresBatteryNotLow())
            assertEquals(androidx.work.NetworkType.NOT_REQUIRED, requiredNetworkType)
        }
        // Starting again keeps the same jobs (no duplicates).
        SoundJobs.start(context)
        assertEquals(1, infos(SoundJobs.CHARGING).count { it.state == WorkInfo.State.ENQUEUED })
    }

    @Test fun pauseCancelsAndIsRememberedResumeSchedulesAgain() = runBlocking {
        SoundJobs.resume(context)
        SoundJobs.pause(context)
        assertTrue(SoundJobs.paused.value)
        assertTrue(infos(SoundJobs.CHARGING).all { it.state == WorkInfo.State.CANCELLED })
        assertTrue(infos(SoundJobs.TRICKLE).all { it.state == WorkInfo.State.CANCELLED })
        assertTrue(context.getSharedPreferences("sound_jobs", 0).getBoolean("paused", false))
        // Start (app launch) does nothing while paused, and a run measures nothing.
        SoundJobs.start(context)
        assertTrue(infos(SoundJobs.TRICKLE).none { it.state == WorkInfo.State.ENQUEUED })
        assertEquals(0, SoundJobs.run(context, charging = true) { false })
        SoundJobs.resume(context)
        assertFalse(SoundJobs.paused.value)
        assertEquals(1, infos(SoundJobs.TRICKLE).count { it.state == WorkInfo.State.ENQUEUED })
    }

    @Test fun nothingWithoutTheLocalOnlyBuild() {
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
        Flavor.overrideLocalOnly = false
        SoundJobs.start(context)
        assertTrue(infos(SoundJobs.TRICKLE).isEmpty())
    }
}
