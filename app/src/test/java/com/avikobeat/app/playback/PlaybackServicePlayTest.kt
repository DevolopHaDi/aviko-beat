@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.avikobeat.app.playback

import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import com.avikobeat.app.BuildConfig
import com.avikobeat.app.catalog.CatalogItem
import com.avikobeat.app.data.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

// The 1.5.3 bug: tapping any song did nothing. The real PlaybackService is
// started, a MediaController connects to its session the way the app's
// PlayerConnection does, and a catalog song and a phone song are played
// with the same calls the screens make (setMediaItems, prepare, play).
// On 1.5.3 the controller connected without any player command, so the
// calls never reached the player: this test failed there (no item, not
// playing). The remote config is applied as a release build applies it
// (RemoteStop honoured, not ignored as in debug), with the owner's switches
// as published on main when 1.5.4 was made: kill switch and maintenance off.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackServicePlayTest {
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var session: MediaSession
    private lateinit var controller: MediaController

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        val published = com.avikobeat.app.catalog.RemoteConfigJson.parse(
            """{"schema": 1, "serial": 20, "maintenance": {"enabled": false, "message": ""},
               "killSwitch": {"enabled": false, "message": ""}}""",
        )!!
        com.avikobeat.app.Nava.remote.showForTest(com.avikobeat.app.catalog.RemoteStop.effective(published, ignore = false))
        assertTrue(!com.avikobeat.app.Nava.config.killSwitch.enabled && !com.avikobeat.app.Nava.config.maintenance.enabled)
        service = Robolectric.buildService(PlaybackService::class.java).create()
        // The session the service hands to the app's controller.
        val asker = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, android.os.Process.myPid(), android.os.Process.myUid(),
            MediaLibraryInfo.VERSION_INT, 0, /* trusted = */ true, Bundle.EMPTY, /* isPackageNameVerified = */ true,
        )
        session = assertNotNullAnd(service.get().onGetSession(asker))
        val future = MediaController.Builder(app, session.token).buildAsync()
        for (i in 0 until 50) {
            if (future.isDone) break
            idle()
            Thread.sleep(20)
        }
        controller = future.get(5, TimeUnit.SECONDS)
        idle()
    }

    private fun <T> assertNotNullAnd(v: T?): T {
        assertNotNull(v)
        return v!!
    }

    @After fun tearDown() {
        runCatching { controller.release() }
        idle()
        runCatching { service.destroy() }
        idle()
    }

    private val catalogSong = CatalogItem(
        id = "test-song", title = "Kish", artist = "Aviko", audioUrl = "https://example.invalid/test-song.mp3",
    )
    private val phoneSong = Song(
        id = 42, title = "Baz Mano Kashti", artist = "Artist", album = "Album", albumId = 7, durationMs = 290_000,
    )

    @Test fun theAppsControllerMayPlay() {
        for (c in listOf(Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_PREPARE, Player.COMMAND_PLAY_PAUSE, Player.COMMAND_SEEK_TO_NEXT)) {
            assertTrue("command $c (build type ${BuildConfig.BUILD_TYPE})", controller.isCommandAvailable(c))
        }
        // The heart on the lock screen and in the notification still works.
        assertTrue(controller.isSessionCommandAvailable(LockScreenMedia.likeCommand))
    }

    @Test fun tappingACatalogSongPlaysIt() {
        // An offline copy so nothing goes to the network in the test.
        val offline = File(RuntimeEnvironment.getApplication().cacheDir, "test-song.m4a")
        controller.setMediaItems(listOf(MediaItems.of(catalogSong, offline)), 0, 0)
        controller.prepare()
        controller.play()
        idle()
        val p = session.player
        assertEquals("catalog song reached the player (${BuildConfig.BUILD_TYPE})", 1, p.mediaItemCount)
        assertEquals("cat:test-song", p.currentMediaItem?.mediaId)
        assertTrue("player was told to play", p.playWhenReady)
    }

    @Test fun tappingAPhoneSongPlaysIt() {
        controller.setMediaItems(listOf(MediaItems.of(phoneSong)), 0, 0)
        controller.prepare()
        controller.play()
        idle()
        val p = session.player
        assertEquals("phone song reached the player (${BuildConfig.BUILD_TYPE})", 1, p.mediaItemCount)
        assertEquals("song:42", p.currentMediaItem?.mediaId)
        // Its MediaStore uri survived the trip through the session.
        assertEquals(com.avikobeat.app.library.MediaStoreScanner.songUri(42), p.currentMediaItem?.localConfiguration?.uri)
        assertTrue("player was told to play", p.playWhenReady)
    }
}
