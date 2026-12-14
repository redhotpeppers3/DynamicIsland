package com.island.dynamic.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.IslandSettings
import com.island.dynamic.ui.island.DynamicIsland
import com.island.dynamic.ui.island.IslandActions
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The window the island lives in. It is kept just big enough for the island so the rest of the
 * status bar (pull-down shade, etc.) stays touchable: it grows at once when the island grows and
 * shrinks only after the spring animation has settled, so the morph is never clipped.
 */
class IslandOverlay(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val expanded = mutableStateOf(false)
    private val actions = IslandActions(context)

    private var owner: OverlayLifecycleOwner? = null
    private var root: OutsideTouchLayout? = null
    private var targetW = 0
    private var targetH = 0

    private val params = WindowManager.LayoutParams(
        px(160f), px(60f),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        title = "DynamicIsland"
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private val settle = Runnable { applySize(targetW, targetH) }

    fun show() {
        if (root != null) return
        val lifecycle = OverlayLifecycleOwner().also { it.create() }
        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent { OverlayContent() }
        }
        val layout = OutsideTouchLayout(context) { expanded.value = false }.apply {
            addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        lifecycle.attachTo(layout)
        val cfg = IslandSettings.config.value
        params.x = px(cfg.offsetXDp)
        params.y = px(cfg.offsetYDp)
        wm.addView(layout, params)
        lifecycle.resume()
        owner = lifecycle
        root = layout
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        root?.let { runCatching { wm.removeViewImmediate(it) } }
        root = null
        owner?.destroy()
        owner = null
    }

    @Composable
    private fun OverlayContent() {
        val state by IslandRepository.state.collectAsState()
        val config by IslandSettings.config.collectAsState()
        val conf = LocalConfiguration.current
        val hidden = config.hideInLandscape && conf.orientation == Configuration.ORIENTATION_LANDSCAPE

        LaunchedEffect(config.offsetXDp, config.offsetYDp) { setOffset(config.offsetXDp, config.offsetYDp) }

        if (hidden) {
            SideEffect { onTargetSize(0.dp, 0.dp) }
            Box {}
            return
        }
        DynamicIsland(
            state = state,
            config = config,
            screenWidth = conf.screenWidthDp.dp,
            expanded = expanded.value,
            onExpandedChange = { expanded.value = it },
            actions = actions,
            onTargetSize = ::onTargetSize,
        )
    }

    private fun onTargetSize(w: Dp, h: Dp) {
        val empty = w.value <= 0f || h.value <= 0f
        val tw = if (empty) 1 else px(w.value + 2 * H_MARGIN_DP)
        val th = if (empty) 1 else px(h.value + B_MARGIN_DP)
        if (tw == targetW && th == targetH) return
        targetW = tw
        targetH = th
        handler.removeCallbacks(settle)
        val growW = max(params.width, tw)
        val growH = max(params.height, th)
        if (growW != params.width || growH != params.height) applySize(growW, growH)
        handler.postDelayed(settle, SETTLE_MS)
    }

    private fun applySize(w: Int, h: Int) {
        val view = root ?: return
        val untouchable = w <= 1 || h <= 1
        val flags = if (untouchable) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (params.width == w && params.height == h && params.flags == flags) return
        params.width = w
        params.height = h
        params.flags = flags
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun setOffset(xDp: Float, yDp: Float) {
        val view = root ?: return
        params.x = px(xDp)
        params.y = px(yDp)
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun px(dp: Float): Int = (dp * density).roundToInt()

    /** Collapses the expanded island when the user touches anywhere else, like iOS. */
    @SuppressLint("ViewConstructor")
    private class OutsideTouchLayout(context: Context, val onOutside: () -> Unit) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                onOutside()
                return false
            }
            return super.dispatchTouchEvent(ev)
        }
    }

    private companion object {
        const val H_MARGIN_DP = 14f   // room for horizontal spring overshoot
        const val B_MARGIN_DP = 18f   // room for vertical overshoot + press bounce
        const val SETTLE_MS = 800L
    }
}
