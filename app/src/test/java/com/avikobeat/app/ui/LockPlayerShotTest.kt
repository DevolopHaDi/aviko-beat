package com.avikobeat.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.captureRoboImage
import com.avikobeat.app.Nava
import com.avikobeat.app.Settings
import com.avikobeat.app.ThemeMode
import com.avikobeat.app.art.Artwork
import com.avikobeat.app.data.Song
import com.avikobeat.app.playback.MediaItems
import com.avikobeat.app.playback.PlayerConnection
import com.avikobeat.app.playback.PlayerUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

// The full-screen player over the lock screen on a 720 px phone (360 dp,
// like the Galaxy A04), Persian, dark: playing with its cover, and with the
// cover not loaded yet. Every button is at least 48 dp; no text is cut.
// The cover is a made-up abstract picture. Images in build/shots/lock-player/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-w360dp-h800dp-port-xhdpi")
class LockPlayerShotTest {
    @get:Rule val rule = createComposeRule()
    private val out = (System.getProperty("shotsDir") ?: "build/shots") + "/lock-player"
    private val dir = File(System.getProperty("java.io.tmpdir"), "nava-lock/Music").apply { mkdirs() }

    private val withCover = Song(9101, "شب‌های تهران", "آوا", "شهر نور", 91, durationMs = 214_000L, path = File(dir, "a.mp3").path)
    private val noCover = Song(9102, "Midnight Drive", "Neon Coast", "Afterglow", 92, durationMs = 187_000L, path = File(dir, "b.mp3").path)

    private fun abstractCover(): Bitmap {
        val n = 720f
        val b = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, n, n, 0xFF3A1C71.toInt(), 0xFFFF5F6D.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, n, n, p)
        for ((x, y, r) in listOf(Triple(0.3f, 0.35f, 0.42f), Triple(0.75f, 0.62f, 0.38f), Triple(0.45f, 0.88f, 0.3f))) {
            p.shader = RadialGradient(n * x, n * y, n * r, intArrayOf(0xFFFFC371.toInt(), 0x00000000), null, Shader.TileMode.CLAMP)
            c.drawCircle(n * x, n * y, n * r, p)
        }
        return b
    }

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        Settings.init(app)
        Settings.update { it.copy(onboarded = true, reduceMotion = true, onlineCovers = false, theme = ThemeMode.DARK) }
        Artwork.init(app)
        Artwork.putForTest(withCover.id, abstractCover())
        Nava.library.publish(listOf(withCover, noCover))
    }

    private fun show(song: Song, state: (PlayerUi) -> PlayerUi = { it }) {
        val player = PlayerConnection(RuntimeEnvironment.getApplication(), CoroutineScope(SupervisorJob() + Dispatchers.Main))
        val item = MediaItems.of(song)
        // playWhenReady (pause button shown); isPlaying stays false so the
        // seek line does not redraw every frame in the test.
        player.showForTest(state(PlayerUi(connected = true, current = item, index = 0, playWhenReady = true, durationMs = song.durationMs)), listOf(item))
        rule.setContent {
            NavaTheme(Settings.value.copy(theme = ThemeMode.DARK)) {
                LockPlayerScreen(player, emptySet(), onLike = {}, onDismiss = {}, onQueue = {})
            }
        }
        rule.waitForIdle()
    }

    private fun checkLayout() {
        val root = rule.onNode(hasTestTag("lockPlayer")).fetchSemanticsNode()
        val density = root.layoutInfo.density.density
        // Every button: at least 48 dp each way.
        val buttons = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("prev, play, next, shuffle, queue, heart, repeat", buttons.size >= 7)
        val names = buttons.mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() }
        val res = RuntimeEnvironment.getApplication().resources
        for (id in listOf(
            com.avikobeat.app.R.string.cd_prev, com.avikobeat.app.R.string.cd_next, com.avikobeat.app.R.string.cd_shuffle,
            com.avikobeat.app.R.string.player_queue, com.avikobeat.app.R.string.action_favorite_add,
        )) {
            val want = res.getString(id)
            assertTrue("$want in $names", names.any { it == want })
        }
        assertTrue("repeat in $names", names.any { it.startsWith(res.getString(com.avikobeat.app.R.string.cd_repeat)) })
        for (b in buttons) {
            val w = b.boundsInRoot.width / density
            val h = b.boundsInRoot.height / density
            val name = b.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
            assertTrue("$name ${w}x$h dp", w >= 47.9f && h >= 47.9f)
            // Inside the screen.
            assertTrue(name, b.boundsInRoot.left >= 0f && b.boundsInRoot.right <= root.boundsInRoot.right + 0.5f)
        }
        // No text cut, wrapped past its lines or running off the screen.
        val texts = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes()
        assertTrue(texts.isNotEmpty())
        for (t in texts) {
            val res = mutableListOf<TextLayoutResult>()
            t.config[SemanticsActions.GetTextLayoutResult].action?.invoke(res)
            val l = res.singleOrNull() ?: continue
            val text = l.layoutInput.text.text
            // Every line fits the width the text was given, and no line is cut off below.
            assertFalse("cut below: $text", l.didOverflowHeight)
            for (i in 0 until l.lineCount) {
                val w = l.getLineRight(i) - l.getLineLeft(i)
                assertTrue("too wide: $text ($w > ${l.size.width})", w <= l.size.width + 1f)
            }
            assertFalse("ellipsis: $text", (0 until l.lineCount).any { l.isLineEllipsized(it) })
            assertTrue("off screen: $text", t.boundsInRoot.left >= -0.5f && t.boundsInRoot.right <= root.boundsInRoot.right + 0.5f)
        }
    }

    @Test fun playingWithCover() {
        show(withCover)
        rule.onRoot().captureRoboImage("$out/lock-player-playing.png")
        checkLayout()
    }

    // Paused within the session, shuffle on, repeat one: the row shows the
    // states and nothing moves or gets cut.
    @Test fun pausedWithShuffleAndRepeatOne() {
        show(withCover) { it.copy(playWhenReady = false, shuffle = true, repeat = androidx.media3.common.Player.REPEAT_MODE_ONE) }
        rule.onRoot().captureRoboImage("$out/lock-player-paused.png")
        checkLayout()
        val extras = rule.onAllNodes(androidx.compose.ui.test.hasAnyAncestor(hasTestTag("lockPlayerExtras")) and hasClickAction()).fetchSemanticsNodes()
        val selected = extras.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }
        assertTrue("shuffle and repeat marked on", selected.size == 2)
    }

    @Test fun coverNotLoadedYet() {
        show(noCover)
        rule.onRoot().captureRoboImage("$out/lock-player-no-cover.png")
        checkLayout()
    }
}
