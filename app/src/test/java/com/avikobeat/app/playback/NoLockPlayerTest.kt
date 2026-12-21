package com.avikobeat.app.playback

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.avikobeat.app.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

// 2.5.4 (owner): the player that turned the screen on over the lock screen is
// gone: no full-screen intent permission, no activity shown over the lock, no
// setting for it. The media notification (lock screen controls, cover, heart
// and repeat) stays; NotificationButtonsTest and PlaybackServicePlayTest cover it.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoLockPlayerTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun noFullScreenIntentAndNoActivityOverTheLock() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES)
        val perms = info.requestedPermissions.orEmpty().toList()
        assertFalse(perms.toString(), "android.permission.USE_FULL_SCREEN_INTENT" in perms)
        assertTrue("android.permission.POST_NOTIFICATIONS" in perms)
        assertTrue("android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" in perms)
        val activities = info.activities.orEmpty().map { it.name }
        assertTrue(activities.toString(), "com.avikobeat.app.MainActivity" in activities)
        assertFalse(activities.toString(), activities.any { it.contains("Lock") })
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }.readText()
        assertFalse(manifest.contains("showWhenLocked"))
        assertFalse(manifest.contains("turnScreenOn"))
    }

    @Test fun noCodeTurnsTheScreenOnOrShowsOverTheLock() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val code = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        for (w in listOf("setFullScreenIntent", "setShowWhenLocked", "setTurnScreenOn", "FLAG_TURN_SCREEN_ON", "FLAG_SHOW_WHEN_LOCKED", "ACQUIRE_CAUSES_WAKEUP", "requestDismissKeyguard"))
            assertFalse(w, code.contains(w))
    }

    @Test fun oldSettingIsForgottenOnce() {
        val prefs = ctx.getSharedPreferences("nava", android.content.Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("lockScreenPlayer", false).putStringSet("userSet", setOf("lockScreenPlayer", "theme")).commit()
        ctx.getSharedPreferences("lock_timing", android.content.Context.MODE_PRIVATE).edit().putLong("ms", 12).commit()
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("lock_player_launch", "x", android.app.NotificationManager.IMPORTANCE_HIGH))
        Settings.forgetLockPlayer(ctx, prefs)
        assertFalse(prefs.contains("lockScreenPlayer"))
        assertEquals(setOf("theme"), prefs.getStringSet("userSet", emptySet()))
        assertFalse(ctx.getSharedPreferences("lock_timing", android.content.Context.MODE_PRIVATE).contains("ms"))
        assertNull(nm.getNotificationChannel("lock_player_launch"))
        // Once: a later value under the old name is left alone.
        prefs.edit().putBoolean("lockScreenPlayer", true).commit()
        Settings.forgetLockPlayer(ctx, prefs)
        assertTrue(prefs.contains("lockScreenPlayer"))
    }
}
