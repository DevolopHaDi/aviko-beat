package com.avikobeat.app.playback

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.ApicFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

// 2.5.1: the picture the player read from the file's tags is the one the app keeps.
class TrackPictureTest {
    private val front = ByteArray(200) { 1 }
    private val back = ByteArray(200) { 2 }

    @Test fun frontCoverFirst() {
        val md = Metadata(
            ApicFrame("image/jpeg", "", MediaMetadata.PICTURE_TYPE_BACK_COVER, back),
            ApicFrame("image/jpeg", "", MediaMetadata.PICTURE_TYPE_FRONT_COVER, front),
        )
        assertArrayEquals(front, TrackPicture.fromMetadata(md))
    }

    @Test fun anyPictureWhenNoFrontCover() {
        val md = Metadata(ApicFrame("image/png", "", MediaMetadata.PICTURE_TYPE_OTHER, back))
        assertArrayEquals(back, TrackPicture.fromMetadata(md))
    }

    @Test fun noPicture() {
        assertNull(TrackPicture.fromMetadata(Metadata()))
    }
}
