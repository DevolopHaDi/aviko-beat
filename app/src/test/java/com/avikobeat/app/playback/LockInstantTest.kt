package com.avikobeat.app.playback

import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

// 1.5.8, lock player at once on screen-on: the player kept over the lock
// needs no launch; a wake within seconds of the last one is no longer
// skipped; the receiver stays while the next song loads; the timing of the
// last screen-on is kept for Settings; a kept player that does not draw
// gets the notification as a fallback; stopping playback closes it.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LockInstantTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm = shadowOf(ctx.getSystemService(android.app.NotificationManager::class.java))
    private var now = 1_000_000L
    private var locked = true

    private fun launcher(playing: () -> Boolean = { true }) =
        LockScreenLauncher(ctx, playing, { true }, { true }, { "cat:a" }, LockPlayerGate(), { now }, { true }, { locked })

    private fun send(action: String) {
        ctx.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun posted() = nm.allNotifications.count { it.channelId == LockScreenLauncher.CHANNEL }

    @Before fun reset() {
        LockPresence.overKeyguard = false
        LockTiming.resetForTest()
        ctx.getSharedPreferences("lock_timing", 0).edit().clear().commit()
    }

    @After fun clear() {
        LockPresence.overKeyguard = false
        ctx.getSystemService(android.app.NotificationManager::class.java).cancelAll()
    }

    @Test fun keptPlayerNeedsNoLaunchAndIsTimed() {
        val l = launcher()
        l.start()
        LockPresence.overKeyguard = true
        send(Intent.ACTION_SCREEN_OFF)
        send(Intent.ACTION_SCREEN_ON)
        assertEquals("already the lock's window: no notification", 0, posted())
        assertTrue(LockTiming.pending)
        val r = LockTiming.frame(ctx, now + 16)
        assertEquals(16L, r?.ms)
        assertEquals(LockTiming.Path.RESIDENT, r?.path)
        assertEquals(r, LockTiming.last(ctx))
        // Only the first frame after the screen-on counts.
        assertNull(LockTiming.frame(ctx, now + 500))
        l.stop()
    }

    @Test fun keptPlayerThatDoesNotDrawGetsTheNotification() {
        val l = launcher()
        l.start()
        LockPresence.overKeyguard = true
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(0, posted())
        shadowOf(Looper.getMainLooper()).idleFor(LockScreenLauncher.RESIDENT_FALLBACK_MS + 10, TimeUnit.MILLISECONDS)
        assertEquals("fallback launch", 1, posted())
        l.stop()
    }

    @Test fun launchedPlayerIsTimedAndAMissIsRecorded() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, posted())
        assertEquals(LockTiming.Path.LAUNCHED, LockTiming.frame(ctx, now + 240)?.path)
        // Next wake: nothing draws within MISS_AFTER_MS.
        ctx.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        now += 20_000
        send(Intent.ACTION_SCREEN_ON)
        shadowOf(Looper.getMainLooper()).idleFor(LockTiming.MISS_AFTER_MS + 10, TimeUnit.MILLISECONDS)
        assertEquals(LockTiming.Path.MISSED, LockTiming.last(ctx)?.path)
        l.stop()
    }

    // 1.5.7: wakes closer than 15 s opened it once; the player closed on
    // screen off, so the second wake showed nothing.
    @Test fun wakeSecondsAfterTheLastStillShows() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, posted())
        ctx.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        send(Intent.ACTION_SCREEN_OFF)
        now += 3_000
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, posted())
        l.stop()
    }

    @Test fun nothingExpectedNothingTimed() {
        var playing = false
        val l = launcher { playing }
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertFalse(LockTiming.pending)
        locked = false
        playing = true
        send(Intent.ACTION_SCREEN_ON)
        assertFalse(LockTiming.pending)
        l.stop()
    }

    @Test fun stoppingClosesAKeptPlayer() {
        val l = launcher()
        l.start()
        val before = LockPresence.closeRequests.value
        l.sync(false)
        assertTrue(LockPresence.closeRequests.value > before)
    }

    @Test fun loadingTheNextSongKeepsTheListener() {
        val buffering = androidx.media3.common.Player.STATE_BUFFERING
        assertTrue(LockScreenRules.betweenSongs(true, buffering, true))
        assertFalse(LockScreenRules.betweenSongs(false, buffering, true))
        assertFalse("a call holds the player in READY", LockScreenRules.betweenSongs(true, androidx.media3.common.Player.STATE_READY, true))
        assertFalse(LockScreenRules.betweenSongs(true, buffering, false))
    }

    @Test fun manifestKeepsTheActivityAndNeverTurnsTheScreenOn() {
        val pm = ctx.packageManager
        val info = pm.getActivityInfo(android.content.ComponentName(ctx, com.avikobeat.app.LockScreenActivity::class.java), 0)
        assertEquals("not noHistory", 0, info.flags and android.content.pm.ActivityInfo.FLAG_NO_HISTORY)
        assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
        // No SYSTEM_ALERT_WINDOW, no turnScreenOn in code.
        val perms = pm.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse("android.permission.SYSTEM_ALERT_WINDOW" in perms)
        val src = java.io.File("src/main/java/com/avikobeat/app/LockScreenActivity.kt").readText() +
            java.io.File("src/main/java/com/avikobeat/app/playback/LockScreen.kt").readText()
        assertFalse(src.contains("setTurnScreenOn(true)"))
        assertFalse(src.contains("FLAG_TURN_SCREEN_ON"))
        assertFalse(src.contains("FLAG_DISMISS_KEYGUARD"))
        assertFalse(src.contains("ACQUIRE_CAUSES_WAKEUP"))
    }
}
