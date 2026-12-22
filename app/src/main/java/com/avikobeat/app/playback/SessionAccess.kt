@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.avikobeat.app.playback

import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession

// What a controller that connects to the media session may do (1.5.4).
//
// 1.5.3 overrode the deprecated MediaSession.Callback.onConnect and started
// from super.onConnect(). In Media3 1.11 that default is only a "not
// implemented" marker: accepted, but with no session commands and no player
// commands. Built again without the marker, it became the real answer, so
// every controller (the app's own, the lock screen controls, the notification)
// connected without play, prepare or set items, and Media3 dropped those
// calls with only a log line: tapping a song did nothing.
//
// Now the result starts from Media3's own default for this controller (a
// trusted controller, i.e. this app and the system, gets every command; any
// other app read-only) and only adds the heart and repeat, and their
// buttons, for trusted controllers.
object SessionAccess {
    fun connectionResult(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        buttons: List<CommandButton>,
    ): MediaSession.ConnectionResult {
        val base = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
        val commands = if (controller.isTrusted) {
            base.availableSessionCommands.buildUpon()
                .add(LockScreenMedia.likeCommand)
                .add(LockScreenMedia.repeatCommand)
                .build()
        } else {
            base.availableSessionCommands
        }
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailableSessionCommands(commands)
            .setAvailablePlayerCommands(base.availablePlayerCommands)
            .setMediaButtonPreferences(if (controller.isTrusted) buttons else emptyList())
            .build()
    }
}
