package com.avikobeat.app.playback

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks

// 2.5.1: the picture the player itself read from the playing file's tags
// (ID3 APIC, FLAC/Vorbis picture blocks). The media notification showed it
// (Media3 merges it into the player's metadata) while the app's own cover
// lookup for the same phone song could come back empty, so the cover was in
// the notification but not in the app. PlaybackService hands this picture to
// Artwork.adoptPlayerPicture, which keeps it as the song's own cover.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object TrackPicture {
    fun find(tracks: Tracks): ByteArray? {
        for (g in tracks.groups) for (i in 0 until g.length) {
            val md = g.getTrackFormat(i).metadata ?: continue
            fromMetadata(md)?.let { return it }
        }
        return null
    }

    // The front cover when there is one, otherwise the first picture.
    fun fromMetadata(md: Metadata): ByteArray? {
        var first: ByteArray? = null
        for (k in 0 until md.length()) {
            val b = MediaMetadata.Builder()
            runCatching { md.get(k).populateMediaMetadata(b) }
            val m = b.build()
            val data = m.artworkData?.takeIf { it.size >= 64 } ?: continue
            if (m.artworkDataType == MediaMetadata.PICTURE_TYPE_FRONT_COVER) return data
            if (first == null) first = data
        }
        return first
    }
}
