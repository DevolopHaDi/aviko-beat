package com.avikobeat.app.playback

import android.app.Notification
import androidx.media3.session.CommandButton
import androidx.test.core.app.ApplicationProvider
import com.avikobeat.app.AppSettings
import com.avikobeat.app.catalog.RemoteConfigJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The lock screen player: on by default, shown only while a song plays (or
// was paused by the person within the session) on a locked phone with the
// setting on; a swipe up closes it; the screen listener is there only while
// there is something to show. The media
// notification is public on the lock screen and has the heart.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LockScreenRulesTest {
    @Test fun onByDefault() {
        assertTrue(AppSettings().lockScreenPlayer)
    }

    @Test fun showsOnlyWhilePlayingOnALockedPhone() {
        fun show(enabled: Boolean = true, playing: Boolean = true, media: Boolean = true, locked: Boolean = true, fsi: Boolean = true, notif: Boolean = true) =
            LockScreenRules.shouldShow(enabled, playing, media, locked, fsi, notif)
        assertTrue(show())
        assertFalse(show(enabled = false))
        assertFalse(show(playing = false))
        assertFalse(show(media = false))
        assertFalse(show(locked = false))
        assertFalse(show(fsi = false))
        assertFalse(show(notif = false))
    }

    @Test fun neverDuringACall() {
        assertFalse(LockScreenRules.shouldShow(true, true, true, true, true, true, inCall = true))
        assertTrue(LockScreenRules.inCall(android.media.AudioManager.MODE_IN_CALL))
        assertTrue(LockScreenRules.inCall(android.media.AudioManager.MODE_IN_COMMUNICATION))
        assertTrue(LockScreenRules.inCall(android.media.AudioManager.MODE_RINGTONE))
        assertFalse(LockScreenRules.inCall(android.media.AudioManager.MODE_NORMAL))
    }

    // During a call the player keeps playWhenReady but is not playing; the
    // service asks isPlaying, so a paused-for-a-call song opens nothing.
    @Test fun playWhenReadyAloneIsNotPlaying() {
        val p = androidx.media3.exoplayer.ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        p.setMediaItem(androidx.media3.common.MediaItem.fromUri("https://example.com/a.mp3"))
        p.playWhenReady = true
        assertTrue(p.playWhenReady)
        assertFalse(p.isPlaying)
        p.release()
    }

    @Test fun gateOpensOnceForWakesCloseTogether() {
        val g = LockPlayerGate(minGapMs = 15_000)
        assertTrue(g.mayOpen(1_000, "cat:a"))
        // The proximity sensor or a pocket: on, off, on within seconds.
        assertFalse(g.mayOpen(2_000, "cat:a"))
        assertFalse(g.mayOpen(9_000, "cat:a"))
        assertTrue(g.mayOpen(20_000, "cat:a"))
    }

    @Test fun closedByThePersonStaysClosedUntilUnlockOrAnotherSong() {
        val g = LockPlayerGate(minGapMs = 15_000)
        assertTrue(g.mayOpen(0, "cat:a"))
        g.closedByUser("cat:a")
        assertFalse(g.mayOpen(60_000, "cat:a"))
        assertFalse(g.mayOpen(600_000, "cat:a"))
        assertTrue(g.mayOpen(700_000, "cat:b"))
        g.closedByUser("cat:b")
        g.unlocked()
        assertTrue(g.mayOpen(700_500, "cat:b"))
    }

    @Config(sdk = [33])
    @Test fun launcherPostsOnceAndNeverDuringACall() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(ctx.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(true)
        val nm = org.robolectric.Shadows.shadowOf(ctx.getSystemService(android.app.NotificationManager::class.java))
        val audio = ctx.getSystemService(android.media.AudioManager::class.java)
        var now = 100_000L
        var playing = true
        val launcher = LockScreenLauncher(ctx, { playing }, { true }, { true }, { "cat:a" }, LockPlayerGate(), { now })
        launcher.start()
        fun wake() {
            ctx.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        fun posted() = nm.allNotifications.count { it.channelId == LockScreenLauncher.CHANNEL }
        fun clear() { launcher.cancel(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }

        // A call: the screen goes on and off with the proximity sensor.
        audio.mode = android.media.AudioManager.MODE_IN_CALL
        repeat(6) { wake(); now += 2_000 }
        assertEquals(0, posted())
        audio.mode = android.media.AudioManager.MODE_NORMAL

        // Paused (or held by the call): nothing.
        playing = false
        wake()
        assertEquals(0, posted())

        // Playing: posted. While the player stays open over the lock (1.5.8,
        // it is kept across screen off), wakes seconds apart post nothing:
        // it is already the lock's top window.
        playing = true
        now += 60_000
        wake()
        assertEquals(1, posted())
        clear()
        LockPresence.overKeyguard = true
        repeat(4) { now += 2_000; wake() }
        assertEquals(0, posted())
        LockPresence.overKeyguard = false
        // Not open (put away, or the launch was dropped): the next wake posts again.
        now += 2_000
        wake()
        assertEquals(1, posted())
        launcher.stop()
    }

    @Test fun closesOnUnlockAndScreenOff() {
        assertTrue(LockScreenRules.closeOnUnlock())
        assertTrue(LockScreenRules.closeOnScreenOff())
    }

    @Test fun swipeUpCloses() {
        assertFalse(LockScreenRules.dismisses(-40f))
        assertTrue(LockScreenRules.dismisses(-120f))
        // Down leaves the player (the notification shade opens from the top).
        assertFalse(LockScreenRules.dismisses(120f))
    }

    @Test fun pausedWithinTheSessionStillShows() {
        val ready = androidx.media3.common.Player.STATE_READY
        val min = 60_000L
        fun active(playing: Boolean = false, pwr: Boolean = false, state: Int = ready, media: Boolean = true, pausedAt: Long? = 0L, now: Long = 10 * min) =
            LockScreenRules.active(playing, pwr, state, media, pausedAt, now)
        assertTrue("playing", active(playing = true, pwr = true, pausedAt = null))
        assertTrue("paused 10 min ago", active())
        assertFalse("paused too long ago", active(now = LockScreenRules.PAUSED_KEEP_MS + 1))
        assertFalse("never paused by the person", active(pausedAt = null))
        // Held by a call or another app: wants to play, no sound.
        assertFalse("held", active(pwr = true))
        assertFalse("ended", active(state = androidx.media3.common.Player.STATE_ENDED))
        assertFalse("stopped", active(state = androidx.media3.common.Player.STATE_IDLE))
        assertFalse("nothing queued", active(media = false, playing = true))
        // The rule the launcher applies on a wake, with a paused song.
        assertTrue(LockScreenRules.shouldShow(true, active(), true, true, true, true))
    }

    @Test fun pauseClockNotesOnlyThePersonsPause() {
        val ready = androidx.media3.common.Player.STATE_READY
        val c = PauseClock()
        c.onState(isPlaying = true, playWhenReady = true, state = ready, hasMedia = true, nowMs = 1_000)
        assertEquals(null, c.pausedAt)
        c.onState(isPlaying = false, playWhenReady = false, state = ready, hasMedia = true, nowMs = 2_000)
        assertEquals(2_000L, c.pausedAt)
        c.onState(isPlaying = true, playWhenReady = true, state = ready, hasMedia = true, nowMs = 3_000)
        assertEquals(null, c.pausedAt)
        // A call takes the audio: playWhenReady stays true, no pause noted.
        c.onState(isPlaying = false, playWhenReady = true, state = ready, hasMedia = true, nowMs = 4_000)
        assertEquals(null, c.pausedAt)
        // Paused, then the queue is stopped: the session is over.
        c.onState(isPlaying = true, playWhenReady = true, state = ready, hasMedia = true, nowMs = 5_000)
        c.onState(isPlaying = false, playWhenReady = false, state = ready, hasMedia = true, nowMs = 6_000)
        assertEquals(6_000L, c.pausedAt)
        c.onState(isPlaying = false, playWhenReady = false, state = androidx.media3.common.Player.STATE_IDLE, hasMedia = false, nowMs = 7_000)
        assertEquals(null, c.pausedAt)
    }

    @Config(sdk = [33])
    @Test fun launcherListensOnlyWhilePlayingOrPaused() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(ctx.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(true)
        val nm = org.robolectric.Shadows.shadowOf(ctx.getSystemService(android.app.NotificationManager::class.java))
        val launcher = LockScreenLauncher(ctx, { true }, { true }, { true }, { "cat:a" }, LockPlayerGate(), { 100_000L })
        fun wake() {
            ctx.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        fun posted() = nm.allNotifications.count { it.channelId == LockScreenLauncher.CHANNEL }
        assertFalse(launcher.listening)
        // Stopped: no listener, a wake posts nothing.
        wake()
        assertEquals(0, posted())
        launcher.sync(true)
        assertTrue(launcher.listening)
        wake()
        assertEquals(1, posted())
        launcher.sync(false)
        assertFalse(launcher.listening)
        assertEquals("the pending full-screen notification goes too", 0, posted())
        wake()
        assertEquals(0, posted())
    }

    @Test fun noFullScreenPermissionNoPlayer() {
        assertFalse(LockScreenRules.shouldShow(true, true, true, true, canFullScreen = false, notificationsOn = true))
    }

    @Test fun repeatButtonFollowsTheMode() {
        assertEquals(CommandButton.ICON_REPEAT_OFF, LockScreenMedia.repeatButton(androidx.media3.common.Player.REPEAT_MODE_OFF, "x").icon)
        assertEquals(CommandButton.ICON_REPEAT_ALL, LockScreenMedia.repeatButton(androidx.media3.common.Player.REPEAT_MODE_ALL, "x").icon)
        assertEquals(CommandButton.ICON_REPEAT_ONE, LockScreenMedia.repeatButton(androidx.media3.common.Player.REPEAT_MODE_ONE, "x").icon)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ALL, LockScreenMedia.nextRepeat(androidx.media3.common.Player.REPEAT_MODE_OFF))
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ONE, LockScreenMedia.nextRepeat(androidx.media3.common.Player.REPEAT_MODE_ALL))
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_OFF, LockScreenMedia.nextRepeat(androidx.media3.common.Player.REPEAT_MODE_ONE))
    }

    @Test fun toggleIsSavedAndRemoteDefaultAccepted() {
        val a = AppSettings()
        val b = a.copy(lockScreenPlayer = false)
        assertTrue("lockScreenPlayer" in com.avikobeat.app.Settings.changedKeys(a, b))
        assertEquals(false, RemoteConfigJson.defaultValue("lockScreenPlayer", false))
        assertEquals(null, RemoteConfigJson.defaultValue("lockScreenPlayer", "no"))
    }

    @Test fun toggleChangesTheSetting() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        com.avikobeat.app.Settings.init(ctx)
        com.avikobeat.app.Settings.update { it.copy(lockScreenPlayer = false) }
        assertFalse(com.avikobeat.app.Settings.value.lockScreenPlayer)
        com.avikobeat.app.Settings.update { it.copy(lockScreenPlayer = true) }
        assertTrue(com.avikobeat.app.Settings.value.lockScreenPlayer)
    }

    @Test fun heartButtonFollowsTheLike() {
        val on = LockScreenMedia.likeButton(true, "x")
        val off = LockScreenMedia.likeButton(false, "x")
        assertEquals(CommandButton.ICON_HEART_FILLED, on.icon)
        assertEquals(CommandButton.ICON_HEART_UNFILLED, off.icon)
        assertEquals(LockScreenMedia.LIKE, on.sessionCommand?.customAction)
    }

    @Test fun notificationIsPublic() {
        assertEquals(Notification.VISIBILITY_PUBLIC, LockScreenMedia.visibility())
    }
}
