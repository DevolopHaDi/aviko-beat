package com.avikobeat.app.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs

// The generated cover of an album as a picture (notification, lock screen),
// the same colours as GeneratedCover draws in the app: two related colours
// picked from the album (so every song of an album matches) and a note.
object GeneratedArt {
    // HSV colours (hue, saturation, value) for a seed; dark theme values.
    fun colors(seed: String): Pair<FloatArray, FloatArray> {
        val hue = (abs(seed.hashCode()) % 360).toFloat()
        return floatArrayOf(hue, 0.28f, 0.44f) to floatArrayOf((hue + 28f) % 360f, 0.36f, 0.25f)
    }

    fun draw(context: Context, seed: String, side: Int): Bitmap {
        val (a, b) = colors(seed)
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(side * 0.3f, side * 0.25f, side * 0.95f, android.graphics.Color.HSVToColor(a), android.graphics.Color.HSVToColor(b), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, side.toFloat(), side.toFloat(), p)
        androidx.core.content.ContextCompat.getDrawable(context, com.avikobeat.app.R.drawable.ic_music_note)?.mutate()?.let { d ->
            val icon = (side * 0.32f).toInt()
            val l = (side - icon) / 2
            d.setBounds(l, l, l + icon, l + icon)
            d.setTint(android.graphics.Color.argb(153, 255, 255, 255))
            d.draw(c)
        }
        return bmp
    }
}
