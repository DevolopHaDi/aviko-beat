package com.avikobeat.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import com.avikobeat.app.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.hypot

// The 1.5.8 icon (white note on coral red, design/make_icon.py): the note of
// the adaptive foreground and the themed (monochrome) layer stays inside the
// 66 dp safe circle, so no launcher mask (circle, squircle, rounded square)
// cuts it; the background is the red gradient; the notification icon is a
// white silhouette. Renders in build/shots/icon/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class AppIconTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val out = File((System.getProperty("shotsDir") ?: "build/shots") + "/icon").apply { mkdirs() }

    private fun draw(id: Int, px: Int): Bitmap {
        val d = ContextCompat.getDrawable(ctx, id)!!
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, px, px)
        d.draw(Canvas(b))
        return b
    }

    private fun save(b: Bitmap, name: String) = File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun noteStaysInTheSafeZone() {
        for (id in listOf(R.drawable.ic_launcher_foreground, R.drawable.ic_launcher_monochrome)) {
            val px = 432 // 108 dp at 4 px per dp
            val b = draw(id, px)
            save(b, if (id == R.drawable.ic_launcher_foreground) "foreground.png" else "monochrome.png")
            var painted = 0
            var farthest = 0.0
            for (y in 0 until px) for (x in 0 until px) {
                if (android.graphics.Color.alpha(b.getPixel(x, y)) > 128) {
                    painted++
                    farthest = maxOf(farthest, hypot(x + 0.5 - px / 2.0, y + 0.5 - px / 2.0))
                }
            }
            assertTrue("the note is drawn: $painted px", painted > px * px / 20)
            assertTrue("farthest point ${farthest / 4} dp from the centre (safe 33 dp)", farthest / 4 <= 33.0)
        }
    }

    @Test fun backgroundIsTheCoralGradient() {
        val b = draw(R.drawable.ic_launcher_background, 108)
        val tl = b.getPixel(2, 2)
        val br = b.getPixel(105, 105)
        assertTrue(android.graphics.Color.red(tl) > 230 && android.graphics.Color.red(br) > 220)
        assertTrue("lighter at the top left", android.graphics.Color.green(tl) > android.graphics.Color.green(br))
        val full = draw(R.mipmap.ic_launcher, 432)
        save(full, "adaptive.png")
    }

    @Test fun notificationIconIsAWhiteSilhouette() {
        val b = draw(R.drawable.ic_notification, 96)
        save(b, "notification.png")
        var painted = 0
        for (y in 0 until 96) for (x in 0 until 96) {
            val c = b.getPixel(x, y)
            if (android.graphics.Color.alpha(c) > 200) {
                painted++
                assertTrue(android.graphics.Color.red(c) > 240 && android.graphics.Color.green(c) > 240 && android.graphics.Color.blue(c) > 240)
            }
        }
        assertTrue(painted > 500)
    }
}
