package com.island.dynamic.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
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
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Dp
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.IslandSettings
import com.island.dynamic.ui.island.DynamicIsland
import com.island.dynamic.ui.island.IslandActions
import com.island.dynamic.ui.island.IslandMetrics
import com.island.dynamic.ui.island.IslandUi
import com.island.dynamic.util.CameraCutout
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The window the island lives in. It is anchored top-centre of the display and only ever as big
 * as the island (plus a little margin), so the rest of the status bar stays touchable. It grows
 * at once when the island grows and shrinks only after the spring has settled, so the morph is
 * never clipped. Because it is always centred, resizing never moves what's drawn inside.
 */
class IslandOverlay(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val actions = IslandActions(context)

    private var owner: OverlayLifecycleOwner? = null
    private var root: IslandRootLayout? = null
    private var targetW = 0
    private var targetH = 0
    private var screenWidthDp = 0f

    private val baseFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

    private val params = WindowManager.LayoutParams(
        px(160f), px(60f),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        baseFlags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        x = 0
        y = 0
        title = "DynamicIsland"
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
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
        val layout = IslandRootLayout(context, onOutside = { IslandUi.collapse() }, onBack = { IslandUi.collapse() }).apply {
            addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        lifecycle.attachTo(layout)
        wm.addView(layout, params)
        lifecycle.resume()
        owner = lifecycle
        root = layout
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        IslandUi.collapse()
        root?.let { runCatching { wm.removeViewImmediate(it) } }
        root = null
        owner?.destroy()
        owner = null
    }

    @Composable
    private fun OverlayContent() {
        val state by IslandRepository.state.collectAsState()
        val config by IslandSettings.config.collectAsState()
        val photo by IslandSettings.photo.collectAsState()
        val conf = LocalConfiguration.current
        // Re-read the camera position whenever the display configuration changes.
        val screen = remember(conf.orientation, conf.screenWidthDp, conf.densityDpi) { CameraCutout.screen(context) }
        screenWidthDp = screen.widthDp
        val hidden = config.hideInLandscape && conf.orientation == Configuration.ORIENTATION_LANDSCAPE

        LaunchedEffect(IslandUi.searchOpen) { setFocusable(IslandUi.searchOpen) }

        if (hidden) {
            SideEffect { onBounds(null) }
            Box {}
            return
        }
        val metrics = remember(config, screen) { IslandMetrics.from(config, screen) }
        DynamicIsland(
            state = state,
            config = config,
            m = metrics,
            photo = photo,
            actions = actions,
            onBounds = { l, r, b -> onBounds(Triple(l, r, b)) },
        )
    }

    /** Island bounds in screen dp (left, right, bottom); null hides the window. */
    private fun onBounds(bounds: Triple<Dp, Dp, Dp>?) {
        val tw: Int
        val th: Int
        if (bounds == null) {
            tw = 1; th = 1
        } else {
            val (l, r, b) = bounds
            val centre = screenWidthDp / 2f
            val half = max(centre - l.value, r.value - centre) + H_MARGIN_DP
            tw = px(half * 2f)
            th = px(b.value + B_MARGIN_DP)
        }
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
        val untouchable = w <= 1 || h <= 1
        val flags = if (untouchable) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (params.width == w && params.height == h && params.flags == flags) return
        params.width = w
        params.height = h
        params.flags = flags
        update()
    }

    /**
     * Search needs the keyboard, which needs a focusable window. Like iOS, the screen behind it
     * also blurs and dims (Android 12+ where the phone supports window blur).
     */
    private fun setFocusable(focusable: Boolean) {
        val blur = WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND
        val canBlur = Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled
        var flags = if (focusable) params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        flags = if (focusable && canBlur) flags or blur else flags and blur.inv()
        if (flags == params.flags) return
        params.flags = flags
        if (Build.VERSION.SDK_INT >= 31) params.blurBehindRadius = if (focusable && canBlur) px(26f) else 0
        params.dimAmount = 0.18f
        update()
    }

    private fun update() {
        val view = root ?: return
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun px(dp: Float): Int = (dp * density).roundToInt()

    /** Collapses the island when the user touches anywhere else, and handles Back during search. */
    @SuppressLint("ViewConstructor")
    private class IslandRootLayout(
        context: Context,
        val onOutside: () -> Unit,
        val onBack: () -> Unit,
    ) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                onOutside()
                return false
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) onBack()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    private companion object {
        const val H_MARGIN_DP = 8f    // room for horizontal spring overshoot
        const val B_MARGIN_DP = 12f   // room for vertical overshoot, press bounce, swipe target
        const val SETTLE_MS = 850L
    }
}
