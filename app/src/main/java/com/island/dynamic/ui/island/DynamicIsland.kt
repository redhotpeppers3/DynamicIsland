package com.island.dynamic.ui.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.island.dynamic.data.CallInfo
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandConfig
import com.island.dynamic.data.IslandState
import com.island.dynamic.data.MediaInfo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Everything the island can look like. Same key = same layout, so data updates don't re-animate. */
sealed interface IslandContent {
    val key: Any

    data object Idle : IslandContent { override val key: Any get() = "idle" }
    data class CompactMedia(val media: MediaInfo) : IslandContent { override val key: Any get() = "c-media" }
    data class ExpandedMedia(val media: MediaInfo) : IslandContent { override val key: Any get() = "e-media" }
    data class CompactCall(val call: CallInfo) : IslandContent { override val key: Any get() = "c-call" }
    data class ExpandedCall(val call: CallInfo) : IslandContent { override val key: Any get() = "e-call" }
    data class IncomingCall(val call: CallInfo) : IslandContent { override val key: Any get() = "i-call" }
    data class Alert(val alert: IslandAlert) : IslandContent { override val key: Any get() = "alert-${alert.id}" }
}

internal data class IslandMetrics(val idleW: Dp, val idleH: Dp, val fullW: Dp) {
    /** Width of each leading / trailing compact region (beside the camera). */
    val side: Dp get() = maxOf(idleH * 1.5f, 46.dp)
    val compactW: Dp get() = minOf(idleW + side * 2, fullW)
}

internal fun IslandContent.size(m: IslandMetrics): DpSize = when (this) {
    IslandContent.Idle -> DpSize(m.idleW, m.idleH)
    is IslandContent.CompactMedia, is IslandContent.CompactCall -> DpSize(m.compactW, m.idleH)
    is IslandContent.ExpandedMedia -> DpSize(m.fullW, 162.dp + m.idleH)
    is IslandContent.ExpandedCall, is IslandContent.IncomingCall -> DpSize(m.fullW, 50.dp + m.idleH)
    is IslandContent.Alert -> when (alert) {
        is IslandAlert.Silent -> DpSize(minOf(m.compactW + 28.dp, m.fullW), m.idleH)
        is IslandAlert.Charging -> DpSize(minOf(m.compactW + 48.dp, m.fullW), m.idleH)
        is IslandAlert.LowBattery -> DpSize(m.fullW, 50.dp + m.idleH)
        is IslandAlert.Notification -> DpSize(m.fullW, 54.dp + m.idleH)
    }
}

internal fun resolveContent(state: IslandState, expanded: Boolean, config: IslandConfig): IslandContent {
    val media = state.media?.takeIf { config.showMedia }
    val call = state.call
    state.alert?.let { return IslandContent.Alert(it) }
    if (call?.incoming == true) return IslandContent.IncomingCall(call)
    if (expanded) {
        call?.let { return IslandContent.ExpandedCall(it) }
        media?.let { return IslandContent.ExpandedMedia(it) }
    }
    call?.let { return IslandContent.CompactCall(it) }
    media?.let { return IslandContent.CompactMedia(it) }
    return IslandContent.Idle
}

// iOS-like springs: quick, with a small overshoot when growing.
private val WidthSpring = spring<Dp>(dampingRatio = 0.68f, stiffness = 330f)
private val HeightSpring = spring<Dp>(dampingRatio = 0.74f, stiffness = 360f)
private val MaxCorner = 44.dp

@Composable
fun DynamicIsland(
    state: IslandState,
    config: IslandConfig,
    screenWidth: Dp,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    actions: IslandActions,
    modifier: Modifier = Modifier,
    onTargetSize: (Dp, Dp) -> Unit = { _, _ -> },
) {
    val metrics = IslandMetrics(
        idleW = config.widthDp.dp,
        idleH = config.heightDp.dp,
        fullW = (screenWidth - 22.dp).coerceIn(config.widthDp.dp, 440.dp),
    )
    val content = resolveContent(state, expanded, config)
    val target = content.size(metrics)

    // Two live activities at once → iOS splits off a small circle on the right.
    val secondary: MediaInfo? = if (content is IslandContent.CompactCall) state.media?.takeIf { config.showMedia } else null
    val bubble = metrics.idleH
    val gap = 7.dp
    val totalWidth = if (secondary != null) target.width + (gap + bubble) * 2 else target.width
    SideEffect { onTargetSize(totalWidth, target.height) }

    // Nothing left to expand → collapse.
    val canExpand = state.call != null || (state.media != null && config.showMedia)
    LaunchedEffect(canExpand) { if (!canExpand && expanded) onExpandedChange(false) }
    // Expanded view settles back on its own after a while, like iOS.
    LaunchedEffect(expanded, content.key) {
        if (expanded) { delay(10_000); onExpandedChange(false) }
    }

    val width by animateDpAsState(target.width, WidthSpring, label = "width")
    val height by animateDpAsState(target.height, HeightSpring, label = "height")
    val corner = if (height / 2 < MaxCorner) height / 2 else MaxCorner

    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        if (pressed) 1.04f else 1f, spring(dampingRatio = 0.5f, stiffness = 700f), label = "press",
    )
    val haptic = LocalHapticFeedback.current
    val latestConfig by rememberUpdatedState(config)
    val latestOnExpandedChange by rememberUpdatedState(onExpandedChange)
    val density = LocalDensity.current
    val current by rememberUpdatedState(content)
    val currentExpanded by rememberUpdatedState(expanded)

    fun tap(c: IslandContent) {
        when (c) {
            IslandContent.Idle -> Unit
            is IslandContent.CompactMedia, is IslandContent.ExpandedMedia -> {
                actions.openMedia(); latestOnExpandedChange(false)
            }
            is IslandContent.CompactCall -> actions.openCall(c.call)
            is IslandContent.ExpandedCall -> { actions.openCall(c.call); latestOnExpandedChange(false) }
            is IslandContent.IncomingCall -> actions.openCall(c.call)
            is IslandContent.Alert -> when (val a = c.alert) {
                is IslandAlert.Notification -> actions.openNotification(a)
                else -> actions.dismissAlert()
            }
        }
    }

    fun longPress(c: IslandContent) {
        if (c is IslandContent.CompactMedia || c is IslandContent.CompactCall) {
            if (latestConfig.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            latestOnExpandedChange(true)
        }
    }

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = pressScale; scaleY = pressScale
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .size(width.coerceAtLeast(1.dp), height.coerceAtLeast(1.dp))
                .clip(RoundedCornerShape(corner))
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            if (current != IslandContent.Idle) pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = { tap(current) },
                        onLongPress = { longPress(current) },
                    )
                }
                .pointerInput(Unit) {
                    var dy = 0f
                    val threshold = with(density) { 22.dp.toPx() }
                    detectVerticalDragGestures(
                        onDragStart = { dy = 0f },
                        onVerticalDrag = { change, amount -> dy += amount; change.consume() },
                        onDragEnd = {
                            val c = current
                            when {
                                dy < -threshold && c is IslandContent.Alert -> actions.dismissAlert()
                                dy < -threshold && currentExpanded -> latestOnExpandedChange(false)
                                dy > threshold -> longPress(c)
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = content,
                contentKey = { it.key },
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    (fadeIn(tween(220, delayMillis = 90)) +
                        scaleIn(tween(340, delayMillis = 40), initialScale = 0.88f))
                        .togetherWith(fadeOut(tween(110)) + scaleOut(tween(180), targetScale = 0.92f))
                        .using(SizeTransform(clip = false))
                },
                label = "island-content",
            ) { c ->
                // Lay out at the final size so content doesn't reflow while the shape morphs.
                Box(Modifier.requiredSize(c.size(metrics))) {
                    IslandBody(c, metrics, actions)
                }
            }
        }

        AnimatedVisibility(
            visible = secondary != null,
            modifier = Modifier.offset {
                IntOffset(((width / 2 + gap + bubble / 2).toPx()).roundToInt(), 0)
            },
            enter = fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 420f), initialScale = 0.2f),
            exit = fadeOut(tween(120)) + scaleOut(tween(180), targetScale = 0.2f),
            label = "bubble",
        ) {
            Box(
                Modifier
                    .size(bubble)
                    .clip(CircleShape)
                    .background(Color.Black)
                    .pointerInput(Unit) { detectTapGestures(onTap = { actions.openMedia() }) },
                contentAlignment = Alignment.Center,
            ) {
                secondary?.let { MinimalMedia(it, bubble) }
            }
        }
    }
}

@Composable
private fun IslandBody(c: IslandContent, m: IslandMetrics, actions: IslandActions) {
    when (c) {
        IslandContent.Idle -> Box(Modifier.fillMaxSize())
        is IslandContent.CompactMedia -> CompactMediaView(c.media, m)
        is IslandContent.ExpandedMedia -> ExpandedMediaView(c.media, m, actions)
        is IslandContent.CompactCall -> CompactCallView(c.call, m)
        is IslandContent.ExpandedCall -> CallView(c.call, m, actions, incoming = false)
        is IslandContent.IncomingCall -> CallView(c.call, m, actions, incoming = true)
        is IslandContent.Alert -> when (val a = c.alert) {
            is IslandAlert.Silent -> SilentView(a, m)
            is IslandAlert.Charging -> ChargingView(a, m)
            is IslandAlert.LowBattery -> LowBatteryView(a, m)
            is IslandAlert.Notification -> NotificationView(a, m)
        }
    }
}
