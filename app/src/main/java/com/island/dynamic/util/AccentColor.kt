package com.island.dynamic.util

import android.graphics.Bitmap
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlin.math.max

object AccentColor {
    const val DEFAULT: Int = 0xFFFFFFFF.toInt()

    /** Vivid, readable-on-black colour from album art (what iOS tints the waveform with). */
    fun from(bitmap: Bitmap): Int = try {
        val bmp = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val p = Palette.from(bmp).maximumColorCount(16).resizeBitmapArea(112 * 112).generate()
        val swatch = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.dominantSwatch ?: p.mutedSwatch
        if (swatch == null) DEFAULT else {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(swatch.rgb, hsl)
            if (hsl[1] > 0.12f) hsl[1] = max(hsl[1], 0.55f)
            hsl[2] = hsl[2].coerceIn(0.58f, 0.82f)
            ColorUtils.HSLToColor(hsl)
        }
    } catch (e: Exception) {
        DEFAULT
    }
}
