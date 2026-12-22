package com.avikobeat.app.playback

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.avikobeat.app.LockScreenActivity
import com.avikobeat.app.R

// The big player over the lock screen (Settings: «پخش‌کننده روی صفحه قفل»).
//
// When the screen turns on while the phone is locked and a song plays (or
// was paused by the person a little earlier), the service posts a silent
// full-screen notification; the system opens LockScreenActivity over the
// keyguard (an app in the background may not start an activity itself).
// The activity removes the notification at once. It is only ever shown
// over the keyguard: unlocking, the screen going off, back, a swipe up or
// the end of playback close it and leave the system lock screen, where the
// person enters the PIN. The only thing that leads into the app is the
// queue button, and it first asks the system to unlock
// (requestDismissKeyguard), so it never gets past the lock.
//
// The screen on/off listener is registered only while a song plays or is
// paused within the session (LockScreenRules.active) and removed when
// playback stops.
//
// No new runtime permission: the notification permission the app already
// asks for, and USE_FULL_SCREEN_INTENT, granted at install up to Android 13;
// on Android 14 and later the phone's setting decides and the player is
// simply not shown when it is off. The media notification (lock screen
// controls, artwork and seek bar) works either way.
object LockScreenRules {
    // playing is active(): the player's isPlaying (sound coming out now) or
    // a pause the person made within the session. During a call
    // (or while another app holds the audio) the player keeps playWhenReady
    // but is not playing, and the proximity sensor turns the screen on and
    // off again and again; 1.5.3 builds before this opened the player (the
    // big cover) on each of those wakes.
    fun shouldShow(
        enabled: Boolean, playing: Boolean, hasMedia: Boolean, locked: Boolean, canFullScreen: Boolean, notificationsOn: Boolean,
        inCall: Boolean = false,
    ): Boolean = enabled && playing && hasMedia && locked && canFullScreen && notificationsOn && !inCall

    // A call is ringing, going on, or a voice/video chat app has the audio.
    fun inCall(audioMode: Int): Boolean = when (audioMode) {
        android.media.AudioManager.MODE_NORMAL, android.media.AudioManager.MODE_INVALID, android.media.AudioManager.MODE_CURRENT -> false
        else -> true
    }

    // The open player closes when the screen goes off (it comes back on the
    // next wake only if a song still plays) and when the phone is unlocked.
    fun closeOnScreenOff(): Boolean = true
    fun closeOnUnlock(): Boolean = true

    // A finger moved this far up (in dp, up is negative) closes it; down
    // does nothing, so the notification shade still opens from the top.
    const val DISMISS_DP = 96f
    fun dismisses(dragDp: Float): Boolean = dragDp <= -DISMISS_DP

    // 1.5.3-1.5.7: two wakes closer than 15 s opened the player once, so a
    // screen turned on again within 15 s after the player closed on screen
    // off showed nothing (one of the 1.5.7 "never appears" cases). Since
    // 1.5.8 the player stays open over the lock across screen off and on, so
    // repeated wakes need no new launch; calls are excluded by inCall.
    const val MIN_GAP_MS = 0L

    // Loading the next song while the person wants it to play (a moment
    // between songs): still active, so the screen listener is not dropped
    // and a wake in that moment still shows the player (1.5.7 unregistered
    // the receiver for it). A call holds the player in READY, not BUFFERING.
    fun betweenSongs(playWhenReady: Boolean, state: Int, hasMedia: Boolean): Boolean =
        hasMedia && playWhenReady && state == androidx.media3.common.Player.STATE_BUFFERING

    // Paused by the person (play/pause, a headset, the notification): the
    // player still shows on a wake for this long after the pause.
    const val PAUSED_KEEP_MS = 30 * 60_000L

    // Playing, or paused within the session. A player that wants to play but
    // is held (a call, another app, buffering) counts as neither: that is
    // the 1.5.3 case of the cover opening on every proximity wake. Ended or
    // stopped (idle) playback ends the session.
    fun active(isPlaying: Boolean, playWhenReady: Boolean, state: Int, hasMedia: Boolean, pausedAtMs: Long?, nowMs: Long): Boolean {
        if (!hasMedia) return false
        if (isPlaying) return true
        if (playWhenReady || pausedAtMs == null) return false
        if (state == androidx.media3.common.Player.STATE_IDLE || state == androidx.media3.common.Player.STATE_ENDED) return false
        return nowMs - pausedAtMs in 0 until PAUSED_KEEP_MS
    }
}

// When the person paused, for LockScreenRules.active. A pause is noted only
// when sound was coming out and the person (not a call or the end of the
// queue) stopped it; playing again or stopping clears it.
class PauseClock {
    var pausedAt: Long? = null
        private set
    private var wasPlaying = false

    fun onState(isPlaying: Boolean, playWhenReady: Boolean, state: Int, hasMedia: Boolean, nowMs: Long) {
        val stopped = !hasMedia || state == androidx.media3.common.Player.STATE_IDLE || state == androidx.media3.common.Player.STATE_ENDED
        when {
            stopped -> pausedAt = null
            isPlaying -> pausedAt = null
            wasPlaying && !playWhenReady -> pausedAt = nowMs
        }
        wasPlaying = isPlaying && !stopped
    }
}

// Never over and over: once the person closed the player (swipe or back) it
// stays closed for that song until the phone is unlocked; and screen wakes
// close together (a pocket, a cover case) open it at most once.
class LockPlayerGate(private val minGapMs: Long = LockScreenRules.MIN_GAP_MS) {
    private var lastOpenedAt: Long? = null
    private var closedFor: String? = null

    @Synchronized
    fun mayOpen(nowMs: Long, itemId: String?): Boolean {
        if (itemId != null && itemId == closedFor) return false
        val last = lastOpenedAt
        if (last != null && nowMs - last in 0 until minGapMs) return false
        lastOpenedAt = nowMs
        return true
    }

    @Synchronized
    fun isClosed(itemId: String?): Boolean = itemId != null && itemId == closedFor

    @Synchronized
    fun closedByUser(itemId: String?) {
        closedFor = itemId
    }

    @Synchronized
    fun unlocked() {
        closedFor = null
        lastOpenedAt = null
    }

    companion object {
        // One for the app: the service opens, the activity reports a close.
        val shared = LockPlayerGate()
    }
}

// Why the lock player may not show on this phone, for the row under the
// setting. Each one has the system screen that fixes it (settingsIntent).
enum class LockPlayerIssue { NOTIFICATIONS_OFF, FULL_SCREEN_OFF, CHANNEL_OFF, LOCK_SCREEN_NOTIFICATIONS_HIDDEN }

// 1.5.6, after a Galaxy A04 report (the screen turned on over the lock while a
// song played, and only a «Now playing» notification sat in the shade; the
// player never opened). Causes found:
//  (1) The notification was built with NotificationCompat.setSilent(true).
//      androidx puts a silent notification in the group "silent" with
//      GROUP_ALERT_SUMMARY, and since Android 13 (b/231322873, also in
//      security patches of 12) SystemUI never fires a full-screen intent of a
//      notification whose group alert behaviour suppresses it; it was only
//      added to the shade. Now: no setSilent and no group; the channel itself
//      has no sound and no vibration, so it is still silent.
//  (2) setOnlyAlertOnce plus the same id: a notification still there (the
//      timeout not honoured, or posted moments earlier) was updated, and an
//      update never launches a full-screen intent. Now: cancelled first and
//      posted new, without onlyAlertOnce.
//  (3) The channel id stays as first created; one lowered by the person or
//      the phone can not be raised by the app. Now a new id (CHANNEL), always
//      IMPORTANCE_HIGH, the old one deleted, and Settings says when it is off.
//  (4) The leftover notification: setTimeoutAfter alone (8 s) is not always
//      honoured. Now also removed by the app after TIMEOUT_MS, on unlock, on a
//      screen-on with the phone not locked, on screen off, when the activity
//      opens and when playback stops; it is only ever posted while the
//      keyguard is locked, so never a heads-up on an unlocked phone. Its
//      content intent is the player too, so a tap opens it if a phone shows
//      it as a banner after all.
//
// Screen off arms it: the rules are checked, the channel made and the
// notification built, so the wake only posts it. It is deliberately not
// posted while the screen is off: SystemUI wakes the screen for a
// full-screen intent that arrives while the phone sleeps
// (CentralSurfaces.wakeUpForFullScreenIntent), which is turnScreenOn by
// another name and would light the screen right after the person turned it
// off. On the keyguard with the screen on, SystemUI launches a full-screen
// intent ("Keyguard is showing"), which is the case here.
class LockScreenLauncher(
    private val context: Context,
    private val playing: () -> Boolean,
    private val hasMedia: () -> Boolean,
    private val enabled: () -> Boolean,
    private val itemId: () -> String? = { null },
    private val gate: LockPlayerGate = LockPlayerGate.shared,
    private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val fullScreenAllowed: () -> Boolean = { canFullScreen(context) },
    private val keyguardLocked: () -> Boolean = { context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true },
) {
    private var registered = false
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { cancel() }

    // Ready for the next wake: set on screen off, used and cleared on screen on.
    @Volatile var armed: Boolean = false
        private set
    private var prepared: android.app.Notification? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            onAction(intent.action)
        }
    }

    internal fun onAction(action: String?) {
        when (action) {
            Intent.ACTION_SCREEN_OFF -> onScreenOff()
            Intent.ACTION_SCREEN_ON -> onScreenOn()
            Intent.ACTION_USER_PRESENT -> { gate.unlocked(); disarm(); cancel() }
        }
    }

    fun start() {
        if (registered) return
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching { ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED) }
            .onSuccess { registered = true }
        runCatching { ensureChannel(context) }
    }

    fun stop() {
        val was = registered
        if (registered) runCatching { context.unregisterReceiver(receiver) }
        registered = false
        main.removeCallbacks(missCheck)
        // Nothing to show any more: a kept lock player closes too.
        if (was) LockPresence.requestClose()
        disarm()
        cancel()
    }

    // Listens only while there is something to show: a song playing or paused
    // within the session. Called by the service on every player change.
    fun sync(active: Boolean) {
        if (active) start() else stop()
    }

    val listening: Boolean get() = registered

    private fun notificationsOn() = NotificationManagerCompat.from(context).areNotificationsEnabled()

    // Everything but the lock itself (a phone may lock a few seconds after
    // the screen goes off); the wake checks it all again.
    private fun ready(): Boolean = LockScreenRules.shouldShow(
        enabled = enabled(), playing = playing(), hasMedia = hasMedia(), locked = true,
        canFullScreen = fullScreenAllowed(), notificationsOn = notificationsOn(), inCall = inCall(context),
    )

    private fun onScreenOff() {
        cancel()
        if (!ready()) { disarm(); return }
        runCatching { ensureChannel(context) }
        prepared = runCatching { build() }.getOrNull()
        armed = prepared != null
    }

    private fun onScreenOn() {
        val locked = keyguardLocked()
        val wanted = locked && LockScreenRules.shouldShow(
            enabled = enabled(), playing = playing(), hasMedia = hasMedia(), locked = true,
            canFullScreen = true, notificationsOn = true, inCall = inCall(context),
        )
        // Timing for Settings: from this screen-on to the player's first frame.
        LockTiming.screenOn(clock(), expect = wanted && !gate.isClosed(itemId()))
        if (wanted && LockPresence.overKeyguard) {
            // Already open over the lock (it stayed through screen off): it
            // is on screen with the lock, nothing to launch. If it does not
            // draw soon (killed meanwhile), the notification is the fallback.
            disarm()
            main.removeCallbacks(fallback)
            main.postDelayed(fallback, RESIDENT_FALLBACK_MS)
            scheduleMissCheck()
            return
        }
        if (!locked) {
            // Woken straight into the phone (no lock, or still in the grace
            // time): nothing to show, and nothing may stay behind.
            disarm()
            cancel()
            return
        }
        val ok = LockScreenRules.shouldShow(
            enabled = enabled(), playing = playing(), hasMedia = hasMedia(),
            locked = true,
            canFullScreen = fullScreenAllowed(),
            notificationsOn = notificationsOn(),
            inCall = inCall(context),
        )
        val n = prepared
        disarm()
        if (ok && gate.mayOpen(clock(), itemId())) {
            post(n)
            scheduleMissCheck()
        }
    }

    // The resident player did not draw after a screen-on: launch it.
    private val fallback = Runnable {
        if (!LockTiming.pending) return@Runnable
        if (!keyguardLocked()) return@Runnable
        val ok = LockScreenRules.shouldShow(
            enabled = enabled(), playing = playing(), hasMedia = hasMedia(), locked = true,
            canFullScreen = fullScreenAllowed(), notificationsOn = notificationsOn(), inCall = inCall(context),
        )
        if (ok && gate.mayOpen(clock(), itemId())) post(null)
    }

    private val missCheck = Runnable { LockTiming.missed(context, clock()) }

    private fun scheduleMissCheck() {
        main.removeCallbacks(missCheck)
        main.postDelayed(missCheck, LockTiming.MISS_AFTER_MS)
    }

    private fun disarm() {
        armed = false
        prepared = null
    }

    private fun build(): android.app.Notification {
        val open = PendingIntent.getActivity(
            context, 7,
            Intent(context, LockScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // No setSilent and no group (see the note above): silent through the
        // channel, which has no sound and no vibration.
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.lock_player_title))
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(0)
            .setSound(null)
            .setVibrate(null)
            .setLocalOnly(true)
            .setShowWhen(false)
            .setAutoCancel(true)
            .setTimeoutAfter(TIMEOUT_MS)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .build()
    }

    private fun post(ready: android.app.Notification?) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { ensureChannel(context) }
        val n = ready ?: runCatching { build() }.getOrNull() ?: return
        // A new notification, never an update of one still there: an update
        // does not launch a full-screen intent.
        runCatching { nm.cancel(NOTIFICATION_ID) }
        runCatching { nm.notify(NOTIFICATION_ID, n) }
        main.removeCallbacks(expire)
        main.postDelayed(expire, TIMEOUT_MS)
    }

    fun cancel() {
        main.removeCallbacks(expire)
        main.removeCallbacks(fallback)
        cancel(context)
    }

    companion object {
        // A new id in 1.5.6: the importance of a channel can only be lowered
        // after it is made, never raised by the app.
        const val CHANNEL = "lock_player_launch"
        val OLD_CHANNELS = listOf("lock_player")
        const val NOTIFICATION_ID = 7301
        const val TIMEOUT_MS = 8_000L
        // The resident player gets this long to draw before the notification is posted after all.
        const val RESIDENT_FALLBACK_MS = 700L

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            OLD_CHANNELS.forEach { id -> if (nm.getNotificationChannel(id) != null) runCatching { nm.deleteNotificationChannel(id) } }
            if (nm.getNotificationChannel(CHANNEL) != null) return
            val ch = NotificationChannel(CHANNEL, context.getString(R.string.lock_player_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                vibrationPattern = null
                enableLights(false)
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }

        fun canFullScreen(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= 34) runCatching { context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent() }.getOrDefault(false)
            else true

        fun inCall(context: Context): Boolean =
            LockScreenRules.inCall(context.getSystemService(android.media.AudioManager::class.java)?.mode ?: android.media.AudioManager.MODE_NORMAL)

        fun cancel(context: Context) {
            runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
        }

        // What on this phone keeps the player away, most important first.
        // Empty when nothing the app can see is in the way.
        fun issues(context: Context, fullScreen: Boolean = canFullScreen(context)): List<LockPlayerIssue> {
            val out = mutableListOf<LockPlayerIssue>()
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) out += LockPlayerIssue.NOTIFICATIONS_OFF
            if (!fullScreen) out += LockPlayerIssue.FULL_SCREEN_OFF
            if (Build.VERSION.SDK_INT >= 26 && LockPlayerIssue.NOTIFICATIONS_OFF !in out) {
                runCatching { ensureChannel(context) }
                val ch = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)
                if (ch != null && ch.importance < NotificationManager.IMPORTANCE_HIGH) out += LockPlayerIssue.CHANNEL_OFF
            }
            val shown = runCatching {
                android.provider.Settings.Secure.getInt(context.contentResolver, LOCK_SCREEN_SHOW_NOTIFICATIONS, 1)
            }.getOrDefault(1)
            if (shown == 0) out += LockPlayerIssue.LOCK_SCREEN_NOTIFICATIONS_HIDDEN
            return out
        }

        // Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS (not in the SDK).
        const val LOCK_SCREEN_SHOW_NOTIFICATIONS = "lock_screen_show_notifications"

        // The system screen that fixes an issue; the first that the phone has.
        fun settingsIntents(context: Context, issue: LockPlayerIssue): List<Intent> {
            val pkg = context.packageName
            val appNotifications = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg)
            val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg"))
            val list = when (issue) {
                LockPlayerIssue.NOTIFICATIONS_OFF -> listOf(appNotifications, details)
                LockPlayerIssue.FULL_SCREEN_OFF -> listOfNotNull(
                    if (Build.VERSION.SDK_INT >= 34) Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:$pkg")) else null,
                    appNotifications, details,
                )
                LockPlayerIssue.CHANNEL_OFF -> listOf(
                    Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg)
                        .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL),
                    appNotifications, details,
                )
                LockPlayerIssue.LOCK_SCREEN_NOTIFICATIONS_HIDDEN -> listOf(
                    Intent("android.settings.LOCK_SCREEN_SETTINGS"),
                    Intent("android.settings.NOTIFICATION_SETTINGS"),
                    Intent(android.provider.Settings.ACTION_SETTINGS),
                )
            }
            return list.map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }

        fun openSettings(context: Context, issue: LockPlayerIssue) {
            for (i in settingsIntents(context, issue)) {
                if (runCatching { context.startActivity(i) }.isSuccess) return
            }
        }
    }
}

// Whether LockScreenActivity is the window over the keyguard right now, or
// was when the screen went off (it then comes back with the lock on the next
// screen-on without any launch). Set by the activity only.
object LockPresence {
    @Volatile var overKeyguard: Boolean = false

    // The service asks an open (or kept) lock player to close: playback
    // stopped, the pause outlived PAUSED_KEEP_MS, or the setting went off.
    private val closes = kotlinx.coroutines.flow.MutableStateFlow(0)
    val closeRequests: kotlinx.coroutines.flow.StateFlow<Int> = closes
    fun requestClose() { closes.value = closes.value + 1 }
}

// How fast the lock player shows, for Settings > lock player (the owner can
// read and report it). Kept on the phone only (SharedPreferences
// "lock_timing"): the last screen-on to first-frame time in ms and whether
// the player was already open (RESIDENT), had to be launched (LAUNCHED) or
// did not show within MISS_AFTER_MS (MISSED). No logs, nothing sent anywhere.
object LockTiming {
    enum class Path { RESIDENT, LAUNCHED, MISSED }
    data class Reading(val ms: Long, val path: Path, val atMs: Long)

    const val MISS_AFTER_MS = 4_000L
    private const val PREFS = "lock_timing"

    @Volatile private var screenOnAt = 0L
    @Volatile var pending: Boolean = false
        private set
    @Volatile private var residentAtScreenOn = false

    // A screen-on that should show the player (expect) starts a measurement.
    fun screenOn(nowElapsed: Long, expect: Boolean) {
        screenOnAt = nowElapsed
        pending = expect
        residentAtScreenOn = LockPresence.overKeyguard
    }

    // The player drew a frame; the first one after a screen-on is the reading.
    fun frame(context: Context, nowElapsed: Long): Reading? {
        if (!pending) return null
        pending = false
        val r = Reading(
            (nowElapsed - screenOnAt).coerceAtLeast(0),
            if (residentAtScreenOn) Path.RESIDENT else Path.LAUNCHED,
            System.currentTimeMillis(),
        )
        save(context, r)
        return r
    }

    fun missed(context: Context, nowElapsed: Long): Reading? {
        if (!pending) return null
        pending = false
        val r = Reading(-1, Path.MISSED, System.currentTimeMillis())
        save(context, r)
        return r
    }

    private fun save(context: Context, r: Reading) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong("ms", r.ms).putString("path", r.path.name).putLong("at", r.atMs).apply()
        }
    }

    fun last(context: Context): Reading? = runCatching {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val path = p.getString("path", null) ?: return@runCatching null
        Reading(p.getLong("ms", -1), Path.valueOf(path), p.getLong("at", 0))
    }.getOrNull()

    @androidx.annotation.VisibleForTesting
    fun resetForTest() {
        pending = false
        screenOnAt = 0
        residentAtScreenOn = false
    }
}
