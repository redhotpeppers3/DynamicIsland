package com.island.dynamic.ui.island

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandConfig
import com.island.dynamic.data.IslandState
import com.island.dynamic.data.LiveActivity
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Everything the island can look like. Same key = same layout, so data updates don't re-animate. */
sealed interface IslandContent {
    val key: Any

    data object Idle : IslandContent { override val key: Any get() = "idle" }
    data object Search : IslandContent { override val key: Any get() = "search" }
    data class Compact(val activity: LiveActivity) : IslandContent { override val key: Any get() = "c-${activity.key}" }
    data class Expanded(val activity: LiveActivity, val index: Int, val count: Int) : IslandContent {
        override val key: Any get() = "e-${activity.key}"
    }
    data class IncomingCall(val activity: LiveActivity.Call) : IslandContent { override val key: Any get() = "i-call" }
    data class Alert(val alert: IslandAlert) : IslandContent { override val key: Any get() = alert.contentKey }
}

internal fun IslandContent.size(m: IslandMetrics): DpSize = when (this) {
    IslandContent.Idle -> DpSize(m.idleW, m.idleH)
    IslandContent.Search -> DpSize(m.fullW, searchHeight(m, IslandUi.searchQuery.isNotBlank()))
    is IslandContent.Compact -> DpSize(m.compactW, m.pillH)
    is IslandContent.Expanded -> {
        val h = when (val a = activity) {
            is LiveActivity.Media -> mediaExpandedHeight(m)
            is LiveActivity.Call -> callHeight(m, incoming = false)
            is LiveActivity.Ongoing -> ongoingExpandedHeight(a.info, m)
        }
        DpSize(m.openW, if (count > 1) h + 8.dp else h)
    }
    is IslandContent.IncomingCall -> DpSize(m.openW, callHeight(m, incoming = true))
    is IslandContent.Alert -> when (alert) {
        is IslandAlert.Silent -> DpSize(minOf(m.compactW + 28.dp, m.openW), m.pillH)
        is IslandAlert.Charging -> DpSize(minOf(m.compactW + 48.dp, m.openW), m.pillH)
        is IslandAlert.Bluetooth -> DpSize(minOf(m.compactW + 70.dp, m.openW), m.pillH)
        is IslandAlert.Focus -> DpSize(minOf(m.compactW + 40.dp, m.openW), m.pillH)
        is IslandAlert.Lock -> DpSize(m.compactW, m.pillH)
        is IslandAlert.Face -> {
            val h = m.clearTop + 56.dp + 12.dp
            DpSize(maxOf(h, 112.dp), h)
        }
        is IslandAlert.LowBattery -> DpSize(m.openW, m.openHeight(text = 42.dp))
        is IslandAlert.Notification -> DpSize(
            m.openW,
            m.openHeight(text = if (alert.text.isBlank()) 22.dp else 42.dp, side = 40.dp),
        )
    }
}

internal fun resolveContent(state: IslandState, visible: List<LiveActivity>, primary: LiveActivity?): IslandContent {
    if (IslandUi.searchOpen) return IslandContent.Search
    state.alert?.let { return IslandContent.Alert(it) }
    visible.firstOrNull { it is LiveActivity.Call && it.info.incoming }?.let {
        return IslandContent.IncomingCall(it as LiveActivity.Call)
    }
    if (primary != null) {
        if (IslandUi.expanded) return IslandContent.Expanded(primary, visible.indexOf(primary), visible.size)
        return IslandContent.Compact(primary)
    }
    return IslandContent.Idle
}

private const val MaxCornerDp = 44f

/**
 * The island. Positioned in screen coordinates: its window is centred horizontally on the screen
 * and starts at the very top, so [IslandMetrics] values map straight onto the display.
 */
@Composable
fun DynamicIsland(
    state: IslandState,
    config: IslandConfig,
    m: IslandMetrics,
    photo: Bitmap?,
    actions: IslandActions,
    modifier: Modifier = Modifier,
    onBounds: (left: Dp, right: Dp, bottom: Dp) -> Unit = { _, _, _ -> },
) {
    val ui = IslandUi
    val visible = state.visibleActivities(config)
    val primary = visible.firstOrNull { it.key == ui.pinnedKey } ?: visible.firstOrNull()
    val secondary = visible.firstOrNull { it.key != primary?.key }
    val content = resolveContent(state, visible, primary)
    val target = content.size(m)

    // ---- geometry -------------------------------------------------------
    val targetTop = if (content == IslandContent.Idle) m.idleTop else m.pillTop
    val targetCx = m.centerXFor(target.width)
    val showBubble = content is IslandContent.Compact && secondary != null
    val bubble = m.pillH
    val gap = 7.dp
    val bubbleOnRight = targetCx + target.width / 2 + gap + bubble <= m.screenW - 4.dp
    run {
        var left = targetCx - target.width / 2
        var right = targetCx + target.width / 2
        if (showBubble) {
            if (bubbleOnRight) right += gap + bubble else left -= gap + bubble
        }
        SideEffect { onBounds(left, right, targetTop + target.height) }
    }

    // iOS-like springs; "bounce" and "speed" come from settings.
    val damping = 0.92f - 0.4f * config.bounce
    val stiffness = 200f + 480f * config.speed
    // Animated values are read only in layout / draw lambdas below, so a morph never
    // re-runs this function: it only re-measures and re-draws one small node per frame.
    val width = animateDpAsState(target.width, spring(damping, stiffness), label = "w")
    val height = animateDpAsState(target.height, spring(minOf(damping + 0.06f, 1f), stiffness * 1.1f), label = "h")
    val top = animateDpAsState(targetTop, spring(Spring.DampingRatioNoBouncy, stiffness), label = "top")
    val cx = animateDpAsState(targetCx, spring(damping, stiffness), label = "cx")
    val blackAlpha = animateFloatAsState(
        if (content == IslandContent.Search) 0f else 1f, tween(260), label = "black",
    )

    // ---- housekeeping -----------------------------------------------------
    LaunchedEffect(primary == null) { if (primary == null) ui.expanded = false }
    LaunchedEffect(ui.expanded, content.key) {
        if (ui.expanded && config.autoCollapseSeconds > 0f) {
            delay((config.autoCollapseSeconds * 1000).toLong())
            ui.expanded = false
        }
    }

    var pressed by remember { mutableStateOf(false) }
    val pressScale = animateFloatAsState(
        if (pressed) 1.04f else 1f, spring(dampingRatio = 0.5f, stiffness = 700f), label = "press",
    )
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val current by rememberUpdatedState(content)
    val currentVisible by rememberUpdatedState(visible)
    val currentConfig by rememberUpdatedState(config)
    val currentSecondary by rememberUpdatedState(secondary)

    fun buzz() { if (currentConfig.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }

    fun openSearch() {
        if (!currentConfig.searchEnabled) return
        buzz()
        ui.openSearch()
    }

    fun tap(c: IslandContent) {
        when (c) {
            IslandContent.Idle, IslandContent.Search -> Unit
            is IslandContent.Compact -> actions.open(c.activity)
            is IslandContent.Expanded -> { actions.open(c.activity); ui.collapse() }
            is IslandContent.IncomingCall -> actions.openCall(c.activity.info)
            is IslandContent.Alert -> when (val a = c.alert) {
                is IslandAlert.Notification -> actions.openNotification(a)
                else -> actions.dismissAlert()
            }
        }
    }

    fun longPress(c: IslandContent) {
        when (c) {
            is IslandContent.Compact -> { buzz(); ui.expanded = true }
            IslandContent.Idle -> openSearch()
            else -> Unit
        }
    }

    fun page(step: Int) {
        val list = currentVisible
        val c = current as? IslandContent.Expanded ?: return
        if (list.size < 2) return
        buzz()
        ui.pinnedKey = list[(c.index + step + list.size) % list.size].key
    }

    // The whole window listens too, so the touch target around the camera is generous.
    Box(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { ui.collapse() }) }
            .pointerInput(Unit) {
                var dy = 0f
                val threshold = with(density) { 18.dp.toPx() }
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onVerticalDrag = { change, amount -> dy += amount; change.consume() },
                    onDragEnd = { if (dy > threshold && current == IslandContent.Idle) openSearch() },
                )
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        // ---- the island -----------------------------------------------------
        Box(
            Modifier
                .offset { IntOffset((cx.value - m.screenW / 2).roundToPx(), top.value.roundToPx()) }
                .graphicsLayer {
                    scaleX = pressScale.value; scaleY = pressScale.value
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    val h = height.value
                    val r = if (h / 2 < MaxCornerDp.dp) h / 2 else MaxCornerDp.dp
                    // Search draws its own glass pieces (34 dp corners): don't let the outline cut them.
                    val a = blackAlpha.value
                    shape = RoundedCornerShape(r * a + 34.dp * (1f - a))
                    clip = true
                }
                .layout { measurable, _ ->
                    val w = width.value.roundToPx().coerceAtLeast(1)
                    val h = height.value.roundToPx().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { placeable.place(0, 0) }
                }
                .drawBehind { drawRect(Color.Black.copy(alpha = blackAlpha.value)) }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            val c = current
                            if (c != IslandContent.Idle && c != IslandContent.Search) pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = { tap(current) },
                        onLongPress = { longPress(current) },
                    )
                }
                .pointerInput(Unit) {
                    var dy = 0f
                    val threshold = with(density) { 20.dp.toPx() }
                    detectVerticalDragGestures(
                        onDragStart = { dy = 0f },
                        onVerticalDrag = { change, amount -> dy += amount; change.consume() },
                        onDragEnd = {
                            val c = current
                            when {
                                dy < -threshold && c is IslandContent.Alert -> actions.dismissAlert()
                                dy < -threshold -> ui.collapse()
                                dy > threshold && c == IslandContent.Idle -> openSearch()
                                dy > threshold && c is IslandContent.Compact -> longPress(c)
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    var dx = 0f
                    val threshold = with(density) { 40.dp.toPx() }
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onHorizontalDrag = { change, amount -> dx += amount; change.consume() },
                        onDragEnd = {
                            if (dx < -threshold) page(1) else if (dx > threshold) page(-1)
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
                        scaleIn(tween(340, delayMillis = 40), initialScale = 0.86f))
                        .togetherWith(fadeOut(tween(110)) + scaleOut(tween(180), targetScale = 0.9f))
                        .using(SizeTransform(clip = false))
                },
                label = "island-content",
            ) { c ->
                // Lay out at the final size so content doesn't reflow while the shape morphs.
                Box(Modifier.requiredSize(c.size(m))) {
                    IslandBody(c, m, config, photo, actions)
                }
            }
            val expandedContent = content as? IslandContent.Expanded
            if (expandedContent != null && expandedContent.count > 1) {
                PageDots(expandedContent.index, expandedContent.count, Modifier.align(Alignment.BottomCenter))
            }
        }

        // ---- second activity: the little circle that splits off ---------------
        AnimatedVisibility(
            visible = showBubble,
            modifier = Modifier.offset {
                val bubbleOffset = width.value / 2 + gap + bubble / 2
                val x = if (bubbleOnRight) cx.value + bubbleOffset else cx.value - bubbleOffset
                IntOffset((x - m.screenW / 2).roundToPx(), m.pillTop.roundToPx())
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
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { currentSecondary?.let { buzz(); ui.pinnedKey = it.key } },
                            onLongPress = { currentSecondary?.let { buzz(); ui.pinnedKey = it.key; ui.expanded = true } },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                secondary?.let { MinimalView(it, bubble) }
            }
        }
    }
}

@Composable
private fun PageDots(index: Int, count: Int, modifier: Modifier) {
    Row(modifier.padding(bottom = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(count) { i ->
            Box(
                Modifier.size(5.dp).clip(CircleShape)
                    .background(if (i == index) Color.White else Color.White.copy(alpha = 0.3f)),
            )
        }
    }
}

@Composable
private fun IslandBody(c: IslandContent, m: IslandMetrics, config: IslandConfig, photo: Bitmap?, actions: IslandActions) {
    when (c) {
        IslandContent.Idle -> Box(Modifier.fillMaxSize())
        IslandContent.Search -> SearchPanel(m, config, actions)
        is IslandContent.Compact -> when (val a = c.activity) {
            is LiveActivity.Media -> CompactMediaView(a.info, m)
            is LiveActivity.Call -> CompactCallView(a.info, m)
            is LiveActivity.Ongoing -> OngoingCompact(a.info, m)
        }
        is IslandContent.Expanded -> when (val a = c.activity) {
            is LiveActivity.Media -> ExpandedMediaView(a.info, m, actions)
            is LiveActivity.Call -> CallView(a.info, m, actions, incoming = false)
            is LiveActivity.Ongoing -> OngoingExpanded(a.info, m, actions)
        }
        is IslandContent.IncomingCall -> CallView(c.activity.info, m, actions, incoming = true)
        is IslandContent.Alert -> when (val a = c.alert) {
            is IslandAlert.Silent -> SilentView(a, m)
            is IslandAlert.Charging -> ChargingView(a, m)
            is IslandAlert.LowBattery -> LowBatteryView(a, m)
            is IslandAlert.Notification -> NotificationView(a, m)
            is IslandAlert.Bluetooth -> BluetoothView(a, m)
            is IslandAlert.Focus -> FocusView(a, m)
            is IslandAlert.Face -> FaceIdView(a, m, photo, config.profileName)
            is IslandAlert.Lock -> LockView(a, m)
        }
    }
}
