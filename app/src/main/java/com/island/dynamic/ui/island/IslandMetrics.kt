package com.island.dynamic.ui.island

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.island.dynamic.data.IdleStyle
import com.island.dynamic.data.IslandConfig
import com.island.dynamic.util.ScreenInfo

/** Where the camera is and how big each island shape is, all in screen dp. */
data class IslandMetrics(
    val screenW: Dp,
    val holeX: Dp,
    val holeY: Dp,
    val holeD: Dp,
    /** Height of every compact shape (pill). */
    val pillH: Dp,
    val compactW: Dp,
    val idleW: Dp,
    val idleH: Dp,
    val fullW: Dp,
) {
    /** Compact and expanded shapes are hung from here; the camera sits in their top middle. */
    val pillTop: Dp get() = maxOf(holeY - pillH / 2, 1.dp)
    val idleTop: Dp get() = maxOf(holeY - idleH / 2, 0.dp)

    /** Room for leading / trailing compact content on each side of the camera. */
    val sideW: Dp get() = maxOf((compactW - holeD) / 2 - 14.dp, 24.dp)

    /** Horizontal centre for a shape: on the camera, but kept on screen (corner cameras). */
    fun centerXFor(width: Dp): Dp {
        val half = width / 2 + 6.dp
        return if (screenW < half * 2) screenW / 2 else holeX.coerceIn(half, screenW - half)
    }

    companion object {
        fun from(cfg: IslandConfig, screen: ScreenInfo): IslandMetrics {
            val hole = if (cfg.autoAlign) screen.hole else null
            val holeD = hole?.diameterDp ?: cfg.holeSizeDp
            val holeX = (hole?.centerXDp ?: (screen.widthDp / 2 + cfg.holeXDp)) + cfg.nudgeXDp
            val holeY = (hole?.centerYDp ?: cfg.holeYDp) + cfg.nudgeYDp
            val pillH = maxOf(cfg.pillHeightDp, holeD + 8f)
            val fullW = minOf(screen.widthDp - 22f, 440f)
            val idleD = holeD + cfg.holePaddingDp * 2
            val (idleW, idleH) = when (cfg.idleStyle) {
                IdleStyle.Camera -> idleD to idleD
                IdleStyle.Pill -> maxOf(cfg.idlePillWidthDp, pillH * 1.6f) to pillH
            }
            return IslandMetrics(
                screenW = screen.widthDp.dp,
                holeX = holeX.dp,
                holeY = holeY.dp,
                holeD = holeD.dp,
                pillH = pillH.dp,
                compactW = cfg.compactWidthDp.coerceIn(pillH * 3f, fullW).dp,
                idleW = idleW.dp,
                idleH = idleH.dp,
                fullW = fullW.dp,
            )
        }
    }
}
