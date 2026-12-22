package com.avikobeat.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

// 1.5.6, Galaxy A04 report: the screen turned on over the lock while a song
// played and only a «Now playing» notification sat in the shade; the player
// never opened. These fail on the 1.5.5 launcher: its notification was in the
// androidx "silent" group with GROUP_ALERT_SUMMARY (SystemUI blocks the
// full-screen intent of such a notification since Android 13), it used the
// old channel id, screen off armed nothing, and nothing removed a leftover
// notification once the timeout was ignored.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LockLauncherFsiTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nmReal = ctx.getSystemService(NotificationManager::class.java)
    private val nm = shadowOf(nmReal)
    private var locked = true
    private var now = 1_000_000L

    private fun launcher(playing: () -> Boolean = { true }) =
        LockScreenLauncher(ctx, playing, { true }, { true }, { "cat:a" }, LockPlayerGate(), { now }, { true }, { locked })

    private fun send(action: String) {
        ctx.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun mine(): List<Notification> = nm.allNotifications.filter { it.channelId == LockScreenLauncher.CHANNEL }

    @After fun clear() { nmReal.cancelAll() }

    @Test fun theWakeNotificationMayLaunchItsFullScreenIntent() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_OFF)
        send(Intent.ACTION_SCREEN_ON)
        val n = mine().single()
        assertNotNull("has the full-screen intent", n.fullScreenIntent)
        // SystemUI (NotificationInterruptStateProviderImpl, b/231322873)
        // refuses the full-screen intent of a grouped notification whose
        // group alert behaviour suppresses it.
        assertNull("no androidx silent group", n.group)
        assertEquals(Notification.GROUP_ALERT_ALL, n.groupAlertBehavior)
        assertEquals("not only-alert-once", 0, n.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertNotNull("a tap on a banner opens the player too", n.contentIntent)
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
        l.stop()
    }

    @Test fun channelIsNewHighAndSilentAndTheOldOneGoes() {
        nmReal.createNotificationChannel(NotificationChannel("lock_player", "old", NotificationManager.IMPORTANCE_LOW))
        val l = launcher()
        l.start()
        val ch = nmReal.getNotificationChannel(LockScreenLauncher.CHANNEL)
        assertNotNull(ch)
        assertTrue(LockScreenLauncher.CHANNEL != "lock_player")
        assertEquals(NotificationManager.IMPORTANCE_HIGH, ch.importance)
        assertNull("silent through the channel", ch.sound)
        assertFalse(ch.shouldVibrate())
        assertEquals(Notification.VISIBILITY_PUBLIC, ch.lockscreenVisibility)
        assertNull("the old channel is deleted", nmReal.getNotificationChannel("lock_player"))
        l.stop()
    }

    @Test fun screenOffArmsAndTheWakePosts() {
        val l = launcher()
        l.start()
        assertFalse(l.armed)
        send(Intent.ACTION_SCREEN_OFF)
        assertTrue("screen off arms the launch", l.armed)
        // Not posted while the screen is off: SystemUI would wake the screen
        // for it (wakeUpForFullScreenIntent), which turnScreenOn forbids.
        assertEquals(0, mine().size)
        send(Intent.ACTION_SCREEN_ON)
        assertFalse("used by the wake", l.armed)
        assertEquals(1, mine().size)
        l.stop()
    }

    @Test fun notArmedWhenNothingPlays() {
        var playing = false
        val l = launcher { playing }
        l.start()
        send(Intent.ACTION_SCREEN_OFF)
        assertFalse(l.armed)
        playing = true
        send(Intent.ACTION_SCREEN_OFF)
        assertTrue(l.armed)
        l.stop()
        assertFalse("stopping disarms", l.armed)
    }

    @Test fun neverPostedOnAnUnlockedPhone() {
        val l = launcher()
        l.start()
        locked = false
        send(Intent.ACTION_SCREEN_OFF)
        send(Intent.ACTION_SCREEN_ON)
        assertEquals("no banner on an unlocked phone", 0, mine().size)
        l.stop()
    }

    @Test fun cancelledOnUnlock() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, mine().size)
        send(Intent.ACTION_USER_PRESENT)
        assertEquals("gone once unlocked", 0, mine().size)
        l.stop()
    }

    @Test fun cancelledOnAScreenOnThatIsNotLocked() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, mine().size)
        locked = false
        now += 60_000
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(0, mine().size)
        l.stop()
    }

    @Test fun cancelledOnScreenOffAndWhenPlaybackStops() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, mine().size)
        send(Intent.ACTION_SCREEN_OFF)
        assertEquals(0, mine().size)
        now += 60_000
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, mine().size)
        l.sync(false)
        assertEquals("gone when playback stops", 0, mine().size)
    }

    // The activity removes it as soon as it opens.
    @Test fun cancelledWhenTheActivityLaunches() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, mine().size)
        LockScreenLauncher.cancel(ctx)
        assertEquals(0, mine().size)
        l.stop()
    }

    // setTimeoutAfter is not always honoured: the app removes it itself.
    @Test fun neverStaysWhenTheTimeoutIsIgnored() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        assertEquals(1, mine().size)
        shadowOf(Looper.getMainLooper()).idleFor(LockScreenLauncher.TIMEOUT_MS + 500, TimeUnit.MILLISECONDS)
        assertEquals(0, mine().size)
        l.stop()
    }

    // A notification still there would only be updated, and an update never
    // launches a full-screen intent: each wake posts a new one.
    @Test fun eachWakePostsANewNotification() {
        val l = launcher()
        l.start()
        send(Intent.ACTION_SCREEN_ON)
        val first = mine().single()
        now += 60_000
        send(Intent.ACTION_SCREEN_ON)
        val second = mine().single()
        assertTrue(first !== second)
        l.stop()
    }

    @Test fun issuesSayWhyAndOpenTheRightScreen() {
        assertEquals(emptyList<LockPlayerIssue>(), LockScreenLauncher.issues(ctx, fullScreen = true))
        assertEquals(listOf(LockPlayerIssue.FULL_SCREEN_OFF), LockScreenLauncher.issues(ctx, fullScreen = false))
        nm.setNotificationsEnabled(false)
        assertEquals(LockPlayerIssue.NOTIFICATIONS_OFF, LockScreenLauncher.issues(ctx, fullScreen = true).first())
        nm.setNotificationsEnabled(true)
        android.provider.Settings.Secure.putInt(ctx.contentResolver, LockScreenLauncher.LOCK_SCREEN_SHOW_NOTIFICATIONS, 0)
        assertEquals(listOf(LockPlayerIssue.LOCK_SCREEN_NOTIFICATIONS_HIDDEN), LockScreenLauncher.issues(ctx, fullScreen = true))
        android.provider.Settings.Secure.putInt(ctx.contentResolver, LockScreenLauncher.LOCK_SCREEN_SHOW_NOTIFICATIONS, 1)
        assertEquals(emptyList<LockPlayerIssue>(), LockScreenLauncher.issues(ctx, fullScreen = true))

        assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, LockScreenLauncher.settingsIntents(ctx, LockPlayerIssue.NOTIFICATIONS_OFF).first().action)
        val ch = LockScreenLauncher.settingsIntents(ctx, LockPlayerIssue.CHANNEL_OFF).first()
        assertEquals(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, ch.action)
        assertEquals(LockScreenLauncher.CHANNEL, ch.getStringExtra(android.provider.Settings.EXTRA_CHANNEL_ID))
        assertEquals("android.settings.LOCK_SCREEN_SETTINGS", LockScreenLauncher.settingsIntents(ctx, LockPlayerIssue.LOCK_SCREEN_NOTIFICATIONS_HIDDEN).first().action)
    }

    // The person (or One UI) lowered the player's channel: "Show as pop-up" off.
    @Test fun loweredChannelIsReported() {
        nmReal.createNotificationChannel(NotificationChannel(LockScreenLauncher.CHANNEL, "x", NotificationManager.IMPORTANCE_DEFAULT))
        assertEquals(listOf(LockPlayerIssue.CHANNEL_OFF), LockScreenLauncher.issues(ctx, fullScreen = true))
    }

    @Config(sdk = [34])
    @Test fun fullScreenSettingOnAndroid14() {
        assertEquals(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, LockScreenLauncher.settingsIntents(ctx, LockPlayerIssue.FULL_SCREEN_OFF).first().action)
    }
}
