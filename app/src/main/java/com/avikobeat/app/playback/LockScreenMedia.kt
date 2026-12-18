@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.avikobeat.app.playback

import android.app.Notification
import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.collect.ImmutableList

// What the lock screen shows of the song (every phone, player or not):
// the media notification is public, so the title, artist, cover and the
// controls show on a locked phone even when "hide sensitive content" is on;
// Android 13 and later draw the seek bar from the session.
//
// Two custom buttons: the heart left of previous and repeat right of next,
// so play/pause stays in the middle (One UI showed heart, previous, play,
// next with play off-centre). The secondary slots say where each goes; the
// overflow slot after it keeps them for controllers that only know
// previous / play / next (Media3 drops a button with no slot it can use).
// The list order is the same: heart first, then repeat.
object LockScreenMedia {
    const val LIKE = "com.avikobeat.app.LIKE"
    val likeCommand = SessionCommand(LIKE, Bundle.EMPTY)
    const val REPEAT = "com.avikobeat.app.REPEAT"
    val repeatCommand = SessionCommand(REPEAT, Bundle.EMPTY)

    fun likeButton(liked: Boolean, label: String): CommandButton =
        CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setSessionCommand(likeCommand)
            .setDisplayName(label)
            .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build()

    fun repeatButton(mode: Int, label: String): CommandButton =
        CommandButton.Builder(repeatIcon(mode))
            .setSessionCommand(repeatCommand)
            .setDisplayName(label)
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build()

    fun repeatIcon(mode: Int): Int = when (mode) {
        Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
        Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
        else -> CommandButton.ICON_REPEAT_OFF
    }

    // off -> all -> one -> off, as the player's own repeat button.
    fun nextRepeat(mode: Int): Int = when (mode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }

    // Heart (when the song can be liked) before repeat.
    fun buttons(like: CommandButton?, repeat: CommandButton): List<CommandButton> = listOfNotNull(like, repeat)

    // The notification's own row (Android 12 and older, and phones that draw
    // the notification's actions): Media3 puts every custom button after
    // next. Buttons asked for the back secondary slot go before previous,
    // those for the forward secondary slot right after next. Media3 has
    // already moved the custom ones to the overflow slot by now, so they are
    // matched by their command against the preferences.
    fun order(buttons: List<CommandButton>, preferences: List<CommandButton>): List<CommandButton> {
        fun action(b: CommandButton): String? = b.sessionCommand?.customAction
        fun wanted(slot: Int): Set<String> =
            preferences.filter { it.slots.length() > 0 && it.slots.get(0) == slot }.mapNotNull { action(it) }.toSet()
        val back = wanted(CommandButton.SLOT_BACK_SECONDARY)
        val forward = wanted(CommandButton.SLOT_FORWARD_SECONDARY)
        val first = buttons.filter { b -> action(b)?.let { it in back } == true }
        val after = buttons.filter { b -> action(b)?.let { it in forward } == true }
        val rest = buttons.filter { b -> first.none { it === b } && after.none { it === b } }
        val transport = rest.filter { it.sessionCommand == null }
        val others = rest.filter { it.sessionCommand != null }
        return first + transport + after + others
    }

    fun visibility(): Int = Notification.VISIBILITY_PUBLIC

    fun makePublic(n: MediaNotification): MediaNotification {
        n.notification.visibility = visibility()
        n.notification.publicVersion = null
        return n
    }
}

// Media3's notification with the heart before previous and repeat after next.
class OrderedNotificationProvider(context: Context) : DefaultMediaNotificationProvider(context) {
    public override fun getMediaButtons(
        session: MediaSession,
        playerCommands: Player.Commands,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        showPauseButton: Boolean,
    ): ImmutableList<CommandButton> = ImmutableList.copyOf(
        LockScreenMedia.order(super.getMediaButtons(session, playerCommands, mediaButtonPreferences, showPauseButton), mediaButtonPreferences),
    )
}

// Media3's notification, always public on the lock screen.
class PublicNotificationProvider(private val inner: DefaultMediaNotificationProvider) : MediaNotification.Provider {
    override fun createNotification(
        mediaSession: MediaSession,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification = LockScreenMedia.makePublic(
        inner.createNotification(mediaSession, mediaButtonPreferences, actionFactory) { n ->
            // A cover that loads late gives a new notification: public too.
            onNotificationChangedCallback.onNotificationChanged(LockScreenMedia.makePublic(n))
        },
    )

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
        inner.handleCustomCommand(session, action, extras)

    override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo = inner.notificationChannelInfo
}
