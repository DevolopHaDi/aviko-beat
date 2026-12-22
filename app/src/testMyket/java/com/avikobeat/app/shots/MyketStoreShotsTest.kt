package com.avikobeat.app.shots

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import com.avikobeat.app.Flavor
import com.avikobeat.app.MainActivity
import com.avikobeat.app.Nava
import com.avikobeat.app.Settings
import com.avikobeat.app.ThemeMode
import com.avikobeat.app.art.Artwork
import com.avikobeat.app.data.Song
import com.avikobeat.app.sound.SoundProfile
import com.avikobeat.app.sound.SoundStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import java.util.Random

// Myket store screenshots of the real Myket build (1.5.8): 1080 x 1920
// (360 x 640 dp at xxhdpi), Persian, dark. A made-up library (invented
// names, generated abstract covers, no real artwork) whose sound is
// "measured" (rows in sound_features), so Home shows the sound-made mixes.
// Images in build/shots/myket-store/ (scripts/store/frame_shots.py frames them).
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-w360dp-h640dp-port-xxhdpi")
class MyketStoreShotsTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val out = (System.getProperty("shotsDir") ?: "build/shots") + "/myket-store"
    private val dir = File(System.getProperty("java.io.tmpdir"), "aviko-store/Music").apply { mkdirs() }

    private data class Kind(val artists: List<String>, val titles: List<String>, val colors: IntArray, val style: Int, val profile: (Random) -> SoundProfile)

    private fun j(r: Random, v: Float, s: Float) = v + (r.nextGaussian() * s).toFloat()

    private val kinds = listOf(
        Kind(listOf("آوا", "Neon Coast", "رها", "Lumen"),
            listOf("رقص نور", "Midnight Drive", "شب‌های شهر", "Golden Hour", "تپش", "Afterglow", "چراغ‌ها", "Satin", "موج", "City Lights", "ستاره", "Run Away", "جشن", "Pulse", "بی‌قرار", "Neon"),
            intArrayOf(0xFFFF5F6D.toInt(), 0xFFFFC371.toInt(), 0xFF3A1C71.toInt()), 0) { r ->
            SoundProfile(j(r, 124f, 3f), j(r, 0.7f, 0.05f), j(r, -9f, 0.7f), j(r, 8f, 1f), j(r, 2300f, 120f), 0.6f, j(r, 4.5f, 0.3f), j(r, 0.6f, 0.1f), 0)
        },
        Kind(listOf("سارا", "Paper Moons", "کیان", "Velvet Hours"),
            listOf("باران", "Echoes", "دلتنگی", "Slow Rain", "پاییز", "Letters", "کوچه‌باغ", "Blue Hour", "خاطره", "Faded", "مه", "Quiet Room", "آسمان", "Embers", "سکوت", "Undertow"),
            intArrayOf(0xFF2193B0.toInt(), 0xFF6DD5ED.toInt(), 0xFF0F3057.toInt()), 1) { r ->
            SoundProfile(j(r, 70f, 5f), j(r, 0.3f, 0.05f), j(r, -22f, 1.5f), j(r, 18f, 2f), j(r, 1100f, 120f), 0.2f, j(r, 1.2f, 0.2f), j(r, -0.5f, 0.1f), 9)
        },
        Kind(listOf("نوید", "Lumen Trio", "ترانه", "Still Water"),
            listOf("نسیم", "Morning Notes", "دریا", "Glass Garden", "پرواز", "First Light", "نقش", "Drift", "برگ", "Paper Boats", "شبنم", "Ivory", "سپیده", "Soft Focus", "ماه", "Tides"),
            intArrayOf(0xFF11998E.toInt(), 0xFF38EF7D.toInt(), 0xFF0F2027.toInt()), 2) { r ->
            SoundProfile(j(r, 85f, 6f), j(r, 0.25f, 0.05f), j(r, -20f, 1.5f), j(r, 12f, 1.5f), j(r, 1500f, 120f), 0.35f, j(r, 2f, 0.3f), j(r, 0.3f, 0.1f), 7)
        },
        Kind(listOf("طوفان", "Iron Bloom", "آتش", "Static Kings"),
            listOf("طوفان", "Wildfire", "فریاد", "Overdrive", "رعد", "Breakline", "شتاب", "Riot", "بیداری", "Voltage", "مرز", "Hollow", "آتشفشان", "Gravity", "سرکش", "Thunder"),
            intArrayOf(0xFFF7971E.toInt(), 0xFFFFD200.toInt(), 0xFF8E2DE2.toInt()), 3) { r ->
            SoundProfile(j(r, 150f, 6f), j(r, 0.5f, 0.05f), j(r, -8f, 0.7f), j(r, 10f, 1f), j(r, 2600f, 120f), 0.7f, j(r, 5f, 0.3f), j(r, -0.5f, 0.1f), 4)
        },
    )

    // 360 px: 64 covers fit Artwork's memory cache (48 MB) all at once.
    private fun art(colors: IntArray, style: Int, seed: Int): Bitmap {
        val n = 360f
        val b = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = Random(seed.toLong())
        val (c1, c2, c3) = Triple(colors[0], colors[1], colors[2])
        p.shader = LinearGradient(0f, 0f, n * r.nextFloat(), n, c3, c1, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, n, n, p)
        when (style) {
            0 -> {
                val x = 0.3f + r.nextFloat() * 0.4f
                p.shader = RadialGradient(n * x, n * 0.42f, n * 0.3f, intArrayOf(c2, c1), null, Shader.TileMode.CLAMP)
                c.drawCircle(n * x, n * 0.42f, n * (0.2f + r.nextFloat() * 0.1f), p)
                p.shader = null; p.color = c3
                for (k in 0 until 7) c.drawRect(0f, n * (0.55f + k * 0.065f), n, n * (0.55f + k * 0.065f) + n * 0.018f * (k + 1), p)
            }
            1 -> for (k in 0 until 6) {
                p.shader = LinearGradient(0f, 0f, n, 0f, c1, c2, Shader.TileMode.CLAMP)
                p.alpha = 70 + k * 25
                val path = android.graphics.Path()
                val y = n * (0.25f + k * 0.12f + r.nextFloat() * 0.05f)
                path.moveTo(0f, y); path.cubicTo(n * 0.3f, y - n * 0.18f, n * 0.6f, y + n * 0.18f, n, y - n * 0.05f)
                path.lineTo(n, n); path.lineTo(0f, n); path.close()
                c.drawPath(path, p)
            }
            2 -> {
                p.style = Paint.Style.STROKE
                val cx = 0.35f + r.nextFloat() * 0.3f
                for (k in 8 downTo 1) {
                    p.shader = LinearGradient(0f, 0f, n, n, c2, c1, Shader.TileMode.CLAMP)
                    p.strokeWidth = n * 0.035f; p.alpha = 255 - k * 22
                    c.drawCircle(n * cx, n * 0.6f, n * 0.07f * k, p)
                }
                p.style = Paint.Style.FILL
            }
            else -> for (k in 0 until 3) {
                p.shader = RadialGradient(n * r.nextFloat(), n * r.nextFloat(), n * 0.42f, intArrayOf(c2, 0x00000000), null, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, n, n, p)
            }
        }
        return b
    }

    private val songs: List<Song>
    private val profiles = HashMap<Long, SoundProfile>()

    init {
        val r = Random(7)
        val list = ArrayList<Song>()
        var id = 1L
        kinds.forEachIndexed { ki, k ->
            k.titles.forEachIndexed { i, t ->
                val artist = k.artists[i % k.artists.size]
                val albumId = (ki * 10 + i % k.artists.size + 1).toLong()
                list += Song(id, t, artist, "آلبوم $artist", albumId, durationMs = 170_000L + (id * 7_919L) % 90_000L, track = i / 4 + 1,
                    path = File(dir, "s$id.mp3").path, dateAddedSec = 1_765_000_000L - id * 30_000L, sizeBytes = 4_000_000 + id)
                profiles[id] = k.profile(r)
                id++
            }
        }
        songs = list
    }

    private fun setUp() {
        Locale.setDefault(Locale.forLanguageTag("fa"))
        Flavor.overrideLocalOnly = true
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.avikobeat.app.playback.PlaybackService::class.java))
        Settings.init(app)
        Settings.update { it.copy(onboarded = true, reduceMotion = true, onlineCovers = false, theme = ThemeMode.DARK) }
        Artwork.init(app)
        Nava.player.showForTest(com.avikobeat.app.playback.PlayerUi(), emptyList())
        for (s in songs) {
            val k = kinds[((s.id - 1) / 16).toInt()]
            Artwork.putForTest(s.id, art(k.colors, k.style, s.albumId.toInt()))
        }
        runBlocking {
            val dao = Nava.db.dao()
            dao.clearSound()
            dao.putSound(songs.map { SoundStore.entity("store|${it.id}", it, profiles[it.id], 1) })
        }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(600)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun storeShots() {
        setUp()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                rule.waitForIdle()
                Thread.sleep(800)
                Nava.library.publish(songs)
                rule.waitForIdle()
                Thread.sleep(1500)
                rule.waitForIdle()
                shot("01-home-mixes")
                // Now playing: a sound-made mix playing, the queue next.
                val queue = listOf(0, 17, 33, 2, 49, 18, 34, 5).map { com.avikobeat.app.playback.MediaItems.of(songs[it]) }
                Nava.player.showForTest(
                    com.avikobeat.app.playback.PlayerUi(connected = true, current = queue[0], index = 0, playWhenReady = true, durationMs = songs[0].durationMs),
                    queue,
                )
                rule.waitForIdle()
                rule.onAllNodes(hasTestTag("miniPlayer"))[0].performClick()
                shot("02-now-playing")
                val res = RuntimeEnvironment.getApplication().resources
                runCatching { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(res.getString(com.avikobeat.app.R.string.player_queue)))[0].performClick() }
                shot("02b-now-playing-queue")
            }
        } finally {
            Flavor.overrideLocalOnly = null
        }
        assertTrue(File("$out/01-home-mixes.png").exists())
    }
}

// The lock-screen player alone (the activity shown over the keyguard), same size.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-w360dp-h640dp-port-xxhdpi")
class MyketStoreLockShotTest {
    @get:Rule val rule = createComposeRule()
    private val out = (System.getProperty("shotsDir") ?: "build/shots") + "/myket-store"

    @Test fun lockPlayer() {
        val app = RuntimeEnvironment.getApplication()
        Settings.init(app)
        Settings.update { it.copy(onboarded = true, reduceMotion = true, onlineCovers = false, theme = ThemeMode.DARK) }
        Artwork.init(app)
        val song = Song(9301, "شب‌های شهر", "آوا", "آلبوم آوا", 931, durationMs = 214_000L, path = File(System.getProperty("java.io.tmpdir"), "aviko-store/l.mp3").path)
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
        Artwork.putForTest(song.id, b)
        Nava.library.publish(listOf(song))
        val player = com.avikobeat.app.playback.PlayerConnection(app, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main))
        val item = com.avikobeat.app.playback.MediaItems.of(song)
        player.showForTest(com.avikobeat.app.playback.PlayerUi(connected = true, current = item, index = 0, playWhenReady = true, durationMs = song.durationMs), listOf(item))
        rule.setContent {
            com.avikobeat.app.ui.NavaTheme(Settings.value.copy(theme = ThemeMode.DARK)) {
                com.avikobeat.app.ui.LockPlayerScreen(player, setOf(com.avikobeat.app.library.Likes.songKey(song.id)), onLike = {}, onDismiss = {}, onQueue = {})
            }
        }
        rule.waitForIdle()
        Thread.sleep(600)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$out/03-lock-player.png")
    }
}
