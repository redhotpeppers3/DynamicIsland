package com.island.dynamic.util

import android.content.Context
import android.graphics.Point
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.min

/** Front camera position, in dp from the top-left of the screen. */
data class CameraHole(val centerXDp: Float, val centerYDp: Float, val diameterDp: Float)

data class ScreenInfo(val widthDp: Float, val heightDp: Float, val hole: CameraHole?)

object CameraCutout {
    fun screen(context: Context): ScreenInfo {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val density = context.resources.displayMetrics.density
        val size = Point()
        @Suppress("DEPRECATION")
        display.getRealSize(size)
        val hole = runCatching { hole(display, size, density) }.getOrNull()
        return ScreenInfo(size.x / density, size.y / density, hole)
    }

    private fun hole(display: Display, size: Point, density: Float): CameraHole? {
        if (Build.VERSION.SDK_INT < 29) return null
        val cutout = display.cutout ?: return null
        // Android 12+: the exact outline of the hole.
        if (Build.VERSION.SDK_INT >= 31) {
            cutout.cutoutPath?.let { path ->
                val r = RectF()
                @Suppress("DEPRECATION")
                path.computeBounds(r, true)
                if (!r.isEmpty && r.bottom < size.y / 4f) {
                    return CameraHole(r.centerX() / density, r.centerY() / density, min(r.width(), r.height()) / density)
                }
            }
        }
        // Older: the bounding box includes some margin around the lens.
        val rect = cutout.boundingRects
            .filter { it.top <= size.y / 8 && !it.isEmpty }
            .minByOrNull { abs(it.exactCenterX() - size.x / 2f) } ?: return null
        return CameraHole(
            rect.exactCenterX() / density,
            rect.exactCenterY() / density,
            min(rect.width(), rect.height()) * 0.78f / density,
        )
    }
}
