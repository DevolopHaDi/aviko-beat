package com.avikobeat.app.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// The playing song's cover as bytes on its media item (artworkData), which
// the media notification shows as its large picture, and the lock screen
// and Now Bar too (NotificationArt).
//
// - A new song: its cover is read once, a lookup on the network allowed.
// - A cover saved later anywhere (Artwork.arrived): only while the user
//   wants the song to play, and only from what is already on the phone. A
//   paused or closed player (its notification may be dismissed) is not
//   touched, so a late cover never brings a notification back, and an
//   arrival never starts another download or lookup.
// - The cover goes into the item once; the same item is never filled twice.
class NowArtwork(
    private val scope: CoroutineScope,
    private val player: Player,
    private val load: suspend (item: MediaItem, allowNetwork: Boolean) -> ByteArray?,
    private val onError: (Exception) -> Unit = {},
) {
    private var job: Job? = null
    // The item that got (or is getting) cover bytes, so they are taken off
    // when it is left: a long queue does not keep a picture for every song.
    private var artItem: String? = null

    // How many times a cover was read for the playing song (tests).
    var reads = 0
        private set

    fun onNewItem() = fill(allowNetwork = true)

    fun onArrived() {
        if (!player.playWhenReady) return
        fill(allowNetwork = false)
    }

    private fun fill(allowNetwork: Boolean) {
        val item = player.currentMediaItem ?: return
        if (item.mediaMetadata.artworkData != null) {
            artItem = item.mediaId
            return
        }
        if (job?.isActive == true && artItem == item.mediaId) return
        job?.cancel()
        artItem = item.mediaId
        val index = player.currentMediaItemIndex
        reads++
        job = scope.launch {
            try {
                val bytes = load(item, allowNetwork) ?: return@launch
                if (index >= player.mediaItemCount) return@launch
                val cur = player.getMediaItemAt(index)
                if (cur.mediaId != item.mediaId || cur.mediaMetadata.artworkData != null) return@launch
                val meta = cur.mediaMetadata.buildUpon()
                    .setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .build()
                player.replaceMediaItem(index, cur.buildUpon().setMediaMetadata(meta).build())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
        }
    }

    // The playing song got a better cover of its own (2.5.1: the picture the
    // player read from the file): what the item holds is replaced, from the
    // phone only.
    fun refresh() {
        val index = player.currentMediaItemIndex
        if (index < 0 || index >= player.mediaItemCount) return
        job?.cancel()
        val cur = player.getMediaItemAt(index)
        if (cur.mediaMetadata.artworkData != null) {
            player.replaceMediaItem(index, cur.buildUpon().setMediaMetadata(cur.mediaMetadata.buildUpon().setArtworkData(null, null).build()).build())
        }
        fill(allowNetwork = false)
    }

    // A better picture for the playing item (2.5.2: a real cover found after
    // the generated one was shown): put in place of what the item holds.
    fun replace(mediaId: String, bytes: ByteArray) {
        val index = player.currentMediaItemIndex
        if (index < 0 || index >= player.mediaItemCount) return
        val cur = player.getMediaItemAt(index)
        if (cur.mediaId != mediaId) return
        job?.cancel()
        artItem = mediaId
        val meta = cur.mediaMetadata.buildUpon().setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
        player.replaceMediaItem(index, cur.buildUpon().setMediaMetadata(meta).build())
    }

    // The song changed: the bytes leave the item that was playing.
    fun drop() {
        val id = artItem ?: return
        artItem = null
        job?.cancel()
        for (i in 0 until player.mediaItemCount) {
            val it = player.getMediaItemAt(i)
            if (it.mediaId == id && it.mediaMetadata.artworkData != null && i != player.currentMediaItemIndex) {
                player.replaceMediaItem(i, it.buildUpon().setMediaMetadata(it.mediaMetadata.buildUpon().setArtworkData(null, null).build()).build())
            }
        }
    }
}
