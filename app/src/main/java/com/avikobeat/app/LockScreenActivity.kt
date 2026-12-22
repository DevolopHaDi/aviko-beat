package com.avikobeat.app

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.avikobeat.app.library.LikeStore
import androidx.activity.addCallback
import com.avikobeat.app.playback.LockPlayerGate
import com.avikobeat.app.playback.LockScreenLauncher
import com.avikobeat.app.playback.LockScreenRules
import com.avikobeat.app.playback.PlayerConnection
import com.avikobeat.app.ui.LockPlayerScreen
import com.avikobeat.app.ui.NavaTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// The big player over the lock screen (see LockScreen.kt). Shown only over
// the keyguard while a song plays or is paused within the session.
// setShowWhenLocked only: it neither turns the screen on nor dismisses the
// keyguard. The queue button is the one way into the app: it asks the system
// to unlock first (PIN, pattern, fingerprint) and opens the player's queue
// only once that succeeded.
//
// 1.5.8, instant on screen-on: it no longer closes when the screen goes off.
// An activity shown over the keyguard stays the top window of the lock, so
// the next screen-on shows it with the lock itself, in the same frame, with
// no notification and no start-up (1.5.6/1.5.7 finished it on every screen
// off, so each wake waited for SystemUI to launch it again from a
// full-screen notification posted at that moment, if it did at all). On
// unlock it is not finished either but moved behind (moveTaskToBack, its own
// task, out of recents), so the launch after the next lock only brings an
// existing window forward (onNewIntent) instead of building a new one. It
// is finished when playback stops, the pause outlives the session, the
// setting goes off, or a call starts. Back and swipe up move it behind too,
// and it stays away for that song until the phone is unlocked.
class LockScreenActivity : ComponentActivity() {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    if (queueAsked) openQueue()
                    if (LockScreenRules.closeOnUnlock()) putAway()
                }
                // Stays: it is what the next screen-on shows with the lock.
                Intent.ACTION_SCREEN_OFF -> if (LockScreenRules.closeOnScreenOff()) screenWentOff()
            }
        }
    }
    private var registered = false
    // The person asked for the queue and the system unlock is on screen.
    private var queueAsked = false
    private var queueOpened = false
    // Its own connection to the player, released when it closes (the app's
    // shared one is left alone), so nothing keeps the service bound after.
    private var player: PlayerConnection? = null

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Lang.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // No open or close animation: it is part of the lock screen.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        super.onCreate(savedInstanceState)
        LockScreenLauncher.cancel(this)
        if (!Settings.value.lockScreenPlayer || !locked() || LockScreenLauncher.inCall(this)) {
            finish()
            return
        }
        // The first frame after each screen-on is the Settings timing reading.
        window.decorView.viewTreeObserver.addOnDrawListener(drawListener)
        lifecycleScope.launch {
            var first = true
            com.avikobeat.app.playback.LockPresence.closeRequests.collect { if (!first) finish(); first = false }
        }
        lifecycleScope.launch {
            Settings.flow.collect { if (!it.lockScreenPlayer) finish() }
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        runCatching { ContextCompat.registerReceiver(this, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED) }.onSuccess { registered = true }
        val player = PlayerConnection(applicationContext, lifecycleScope).also { this.player = it }
        player.connect()
        // Closed by the person: not again for this song until the phone is unlocked.
        val closeByUser = {
            LockPlayerGate.shared.closedByUser(player.flow.value.current?.mediaId)
            putAway()
        }
        onBackPressedDispatcher.addCallback(this) { closeByUser() }
        val dao = Nava.db.dao()
        val likes = LikeStore.keys(dao).stateIn(lifecycleScope, SharingStarted.Eagerly, emptySet())
        setContent {
            val settings by Settings.flow.collectAsState()
            val liked by likes.collectAsState()
            NavaTheme(settings.copy(theme = ThemeMode.DARK)) {
                LockPlayerScreen(
                    player, liked,
                    onLike = {
                        val item = player.flow.value.current
                        val key = LikeStore.keyOf(item)
                        lifecycleScope.launch { runCatching { LikeStore.toggle(dao, item, key != null && key in likes.value) } }
                    },
                    onDismiss = { closeByUser() },
                    onStopped = { finish() },
                    onQueue = if (Build.VERSION.SDK_INT >= 26) ({ askUnlockForQueue() }) else null,
                )
            }
        }
    }

    private val drawListener = android.view.ViewTreeObserver.OnDrawListener {
        if (com.avikobeat.app.playback.LockTiming.pending && locked()) {
            com.avikobeat.app.playback.LockTiming.frame(applicationContext, android.os.SystemClock.elapsedRealtime())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Brought forward again by the launch after a new lock.
        LockScreenLauncher.cancel(this)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onStart() {
        super.onStart()
        if (locked()) com.avikobeat.app.playback.LockPresence.overKeyguard = true
    }

    override fun onResume() {
        super.onResume()
        // Unlocked meanwhile: the player is only for the lock screen.
        if (!locked()) {
            if (queueAsked) openQueue()
            putAway()
        } else {
            com.avikobeat.app.playback.LockPresence.overKeyguard = true
            if (LockScreenLauncher.inCall(this)) finish()
        }
    }

    override fun onStop() {
        super.onStop()
        // Stopped because the screen went off: still the lock's top window.
        // Stopped with the screen on (camera, a call, the shade's settings):
        // something else is on top now.
        val interactive = getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
        if (interactive) com.avikobeat.app.playback.LockPresence.overKeyguard = false
    }

    private fun screenWentOff() {
        // Nothing to do: kept as the lock's top window (onStop keeps the flag).
        queueAsked = false
    }

    // Out of the way but kept: behind everything, ready for the next lock.
    private fun putAway() {
        com.avikobeat.app.playback.LockPresence.overKeyguard = false
        if (!moveTaskToBack(true)) finish()
    }

    override fun finish() {
        com.avikobeat.app.playback.LockPresence.overKeyguard = false
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    // The queue needs the app, so the system unlock comes first. Cancelled
    // or failed: the player stays as it was, still over the lock.
    private fun askUnlockForQueue() {
        if (Build.VERSION.SDK_INT < 26) return
        val km = getSystemService(KeyguardManager::class.java) ?: return
        queueAsked = true
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                openQueue()
                putAway()
            }

            override fun onDismissCancelled() {
                queueAsked = false
            }

            override fun onDismissError() {
                queueAsked = false
            }
        })
    }

    private fun openQueue() {
        if (queueOpened) return
        queueOpened = true
        queueAsked = false
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                    .putExtra(MainActivity.EXTRA_OPEN_QUEUE, true),
            )
        }
    }

    private fun locked(): Boolean = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    override fun onDestroy() {
        com.avikobeat.app.playback.LockPresence.overKeyguard = false
        runCatching { window.decorView.viewTreeObserver.removeOnDrawListener(drawListener) }
        player?.disconnect()
        player = null
        if (registered) runCatching { unregisterReceiver(receiver) }
        registered = false
        super.onDestroy()
    }
}
