@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.avikobeat.app.playback

import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.avikobeat.app.data.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.util.concurrent.TimeUnit

// The notification and lock screen buttons (One UI showed heart, previous,
// play, next with play off-centre): the heart sits before previous and
// repeat after next, so play/pause is in the middle. Repeat goes off -> all
// -> one and its icon follows. Only trusted controllers (this app, the
// system) get the two custom commands. The real PlaybackService is started
// and a MediaController connects to it, as in PlaybackServicePlayTest.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationButtonsTest {
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var session: MediaSession
    private lateinit var controller: MediaController

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun info(pkg: String, uid: Int, trusted: Boolean) = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
        pkg, android.os.Process.myPid(), uid, MediaLibraryInfo.VERSION_INT, 0, trusted, Bundle.EMPTY, /* isPackageNameVerified = */ true,
    )

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        val published = com.avikobeat.app.catalog.RemoteConfigJson.parse(
            """{"schema": 1, "serial": 20, "maintenance": {"enabled": false, "message": ""},
               "killSwitch": {"enabled": false, "message": ""}}""",
        )!!
        com.avikobeat.app.Nava.remote.showForTest(com.avikobeat.app.catalog.RemoteStop.effective(published, ignore = false))
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val s = service.get().onGetSession(info(app.packageName, android.os.Process.myUid(), trusted = true))
        assertNotNull(s)
        session = s!!
        val future = MediaController.Builder(app, session.token).buildAsync()
        for (i in 0 until 50) {
            if (future.isDone) break
            idle()
            Thread.sleep(20)
        }
        controller = future.get(5, TimeUnit.SECONDS)
        idle()
        // A phone song, so the heart has something to like.
        controller.setMediaItems(listOf(MediaItems.of(Song(id = 42, title = "Kish", artist = "Aviko", album = "Album", albumId = 7, durationMs = 200_000))), 0, 0)
        idle()
    }

    @After fun tearDown() {
        runCatching { controller.release() }
        idle()
        runCatching { service.destroy() }
        idle()
    }

    private fun action(b: CommandButton): String? = b.sessionCommand?.customAction

    private fun repeatButton(): CommandButton {
        idle()
        return session.mediaButtonPreferences.single { action(it) == LockScreenMedia.REPEAT }
    }

    @Test fun heartBeforePreviousRepeatAfterNext() {
        val prefs = session.mediaButtonPreferences
        assertEquals(listOf(LockScreenMedia.LIKE, LockScreenMedia.REPEAT), prefs.map { action(it) })
        assertEquals(CommandButton.SLOT_BACK_SECONDARY, prefs[0].slots.get(0))
        assertEquals(CommandButton.SLOT_FORWARD_SECONDARY, prefs[1].slots.get(0))
        // The app's own controller sees both, enabled.
        assertTrue(controller.mediaButtonPreferences.all { it.isEnabled })
        assertTrue(controller.isSessionCommandAvailable(LockScreenMedia.likeCommand))
        assertTrue(controller.isSessionCommandAvailable(LockScreenMedia.repeatCommand))

        // The row the notification draws.
        val row = OrderedNotificationProvider(RuntimeEnvironment.getApplication())
            .getMediaButtons(session, session.player.availableCommands, ImmutableList.copyOf(prefs), /* showPauseButton = */ false)
        val names = row.map { b ->
            action(b) ?: when (b.playerCommand) {
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> "previous"
                Player.COMMAND_PLAY_PAUSE -> "play"
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> "next"
                else -> "other ${b.playerCommand}"
            }
        }
        assertEquals(listOf(LockScreenMedia.LIKE, "previous", "play", "next", LockScreenMedia.REPEAT), names)
    }

    @Test fun tappingRepeatCyclesTheMode() {
        val p = session.player
        assertEquals(Player.REPEAT_MODE_OFF, p.repeatMode)
        assertEquals(CommandButton.ICON_REPEAT_OFF, repeatButton().icon)
        val expected = listOf(
            Player.REPEAT_MODE_ALL to CommandButton.ICON_REPEAT_ALL,
            Player.REPEAT_MODE_ONE to CommandButton.ICON_REPEAT_ONE,
            Player.REPEAT_MODE_OFF to CommandButton.ICON_REPEAT_OFF,
        )
        for ((mode, icon) in expected) {
            controller.sendCustomCommand(LockScreenMedia.repeatCommand, Bundle.EMPTY)
            idle()
            assertEquals(mode, p.repeatMode)
            assertEquals(icon, repeatButton().icon)
        }
        // Changed elsewhere (the app's queue pane): the button follows too.
        controller.repeatMode = Player.REPEAT_MODE_ONE
        idle()
        assertEquals(CommandButton.ICON_REPEAT_ONE, repeatButton().icon)
    }

    @Test fun repeatLabelsAreDistinct() {
        val res = RuntimeEnvironment.getApplication().resources
        val labels = listOf(
            com.avikobeat.app.R.string.cd_repeat_off, com.avikobeat.app.R.string.cd_repeat_all_on, com.avikobeat.app.R.string.cd_repeat_one_on,
        ).map { res.getString(it) }
        assertEquals(3, labels.toSet().size)
        assertTrue(labels.all { it.isNotBlank() })
    }

    @Test fun untrustedControllerLacksTheCommands() {
        val buttons = session.mediaButtonPreferences
        val other = SessionAccess.connectionResult(session, info("com.example.other", 10_999, trusted = false), buttons)
        assertFalse(other.availableSessionCommands.contains(LockScreenMedia.likeCommand))
        assertFalse(other.availableSessionCommands.contains(LockScreenMedia.repeatCommand))
        assertTrue(other.mediaButtonPreferences.isNullOrEmpty())
        val own = SessionAccess.connectionResult(session, info(RuntimeEnvironment.getApplication().packageName, android.os.Process.myUid(), trusted = true), buttons)
        assertTrue(own.availableSessionCommands.contains(LockScreenMedia.likeCommand))
        assertTrue(own.availableSessionCommands.contains(LockScreenMedia.repeatCommand))
        assertEquals(buttons.size, own.mediaButtonPreferences?.size)
    }

    @Test fun orderKeepsTransportInTheMiddleWithoutAHeart() {
        // A link or a song that cannot be liked: only repeat, after next.
        val repeat = LockScreenMedia.repeatButton(Player.REPEAT_MODE_OFF, "r")
        val prev = CommandButton.Builder(CommandButton.ICON_PREVIOUS).setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build()
        val play = CommandButton.Builder(CommandButton.ICON_PLAY).setPlayerCommand(Player.COMMAND_PLAY_PAUSE).build()
        val next = CommandButton.Builder(CommandButton.ICON_NEXT).setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).build()
        val out = LockScreenMedia.order(listOf(prev, play, next, repeat), listOf(repeat))
        assertEquals(listOf(prev, play, next, repeat), out)
        val heart = LockScreenMedia.likeButton(false, "h")
        assertEquals(listOf(heart, prev, play, next, repeat), LockScreenMedia.order(listOf(prev, play, next, heart, repeat), listOf(heart, repeat)))
    }
}
