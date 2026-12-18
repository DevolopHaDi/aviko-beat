package com.avikobeat.app.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

// The notification's large picture comes from the playing item's
// artworkData. A cover that loads late still reaches it; a cover saved
// later is picked up from the phone while the song plays; a paused player
// is never touched (its notification may be dismissed: no notification
// coming back for a cover) and an arrival never goes to the network.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NowArtworkTest {
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cover = byteArrayOf(1, 2, 3, 4)

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri("https://example.com/$id.mp3")
        .setMediaMetadata(MediaMetadata.Builder().setTitle(id).build()).build()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before fun setUp() {
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        player.setMediaItems(listOf(item("cat:a"), item("cat:b")))
        idle()
    }

    @After fun tearDown() {
        scope.cancel()
        player.release()
    }

    @Test fun coverThatLoadsLateReachesTheNotification() {
        val late = CompletableDeferred<ByteArray?>()
        val asked = mutableListOf<Boolean>()
        val art = NowArtwork(scope, player, { _, net -> asked += net; late.await() })
        player.playWhenReady = true
        art.onNewItem()
        idle()
        // Cover not there yet: the notification has none.
        assertNull(player.currentMediaItem!!.mediaMetadata.artworkData)
        assertEquals(listOf(true), asked)

        late.complete(cover)
        idle()
        assertArrayEquals(cover, player.currentMediaItem!!.mediaMetadata.artworkData)
        // What the session (and so the notification's large icon) reads.
        assertArrayEquals(cover, player.mediaMetadata.artworkData)
        assertEquals("cat:a", player.currentMediaItem!!.mediaId)
    }

    @Test fun coverSavedLaterIsTakenFromThePhoneWhilePlaying() {
        var onPhone: ByteArray? = null
        val asked = mutableListOf<Boolean>()
        val art = NowArtwork(scope, player, { _, net -> asked += net; onPhone })
        player.playWhenReady = true
        art.onNewItem()
        idle()
        assertNull(player.mediaMetadata.artworkData)

        onPhone = cover
        art.onArrived()
        idle()
        assertArrayEquals(cover, player.mediaMetadata.artworkData)
        // The first read may look online; the arrival only reads the phone.
        assertEquals(listOf(true, false), asked)

        // Filled once: more arrivals read nothing more.
        art.onArrived(); art.onArrived()
        idle()
        assertEquals(2, asked.size)
    }

    @Test fun pausedPlayerIsNeverTouchedByArrivals() {
        val asked = mutableListOf<Boolean>()
        val art = NowArtwork(scope, player, { _, net -> asked += net; cover })
        player.playWhenReady = false
        repeat(5) { art.onArrived() }
        idle()
        assertTrue(asked.isEmpty())
        assertNull(player.mediaMetadata.artworkData)
    }

    @Test fun repeatedArrivalsNeverStartALookup() {
        val asked = mutableListOf<Boolean>()
        val art = NowArtwork(scope, player, { _, net -> asked += net; null })
        player.playWhenReady = true
        art.onNewItem()
        idle()
        repeat(10) { art.onArrived(); idle() }
        assertEquals(1, asked.count { it })
    }

    @Test fun leavingASongDropsItsBytes() {
        val art = NowArtwork(scope, player, { _, _ -> cover })
        player.playWhenReady = true
        art.onNewItem()
        idle()
        assertArrayEquals(cover, player.getMediaItemAt(0).mediaMetadata.artworkData)
        player.seekTo(1, 0)
        idle()
        art.drop()
        idle()
        assertNull(player.getMediaItemAt(0).mediaMetadata.artworkData)
    }
}
