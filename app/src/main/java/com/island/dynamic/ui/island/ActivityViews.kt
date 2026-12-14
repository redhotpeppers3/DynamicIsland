package com.island.dynamic.ui.island

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.LiveActivity
import com.island.dynamic.data.OngoingInfo
import com.island.dynamic.data.OngoingKind
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// ------------------------------------------------------------------ helpers

@Composable
internal fun BitmapIcon(bitmap: android.graphics.Bitmap?, size: Dp, corner: Dp, fallback: @Composable () -> Unit = {}) {
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    if (image != null) {
        Image(image, null, Modifier.size(size).clip(RoundedCornerShape(corner)), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) { fallback() }
    }
}

/** Ticking timer text for chronometer notifications (countdown or count-up). */
@Composable
internal fun ChronoText(info: OngoingInfo, size: TextUnit, color: Color, weight: FontWeight = FontWeight.SemiBold, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(info.chronoBase) {
        if (info.chronoBase == null) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - Math.floorMod(now - info.chronoBase, 1000L))
        }
    }
    val base = info.chronoBase
    val text = when {
        base == null -> info.text.ifBlank { info.title }
        info.countDown -> formatDuration((base - now).coerceAtLeast(0))
        else -> formatDuration(now - base)
    }
    IText(text, size, color, weight, modifier, TextAlign.End)
}

@Composable
internal fun ProgressRing(progress: Float, color: Color, size: Dp, stroke: Dp = 3.dp) {
    // Only an indeterminate ring moves, and it steps ~15 times a second instead of every frame.
    var angle by remember { mutableFloatStateOf(0f) }
    if (progress < 0f) {
        LaunchedEffect(Unit) {
            while (true) { delay(66); angle = (angle + 24f) % 360f }
        }
    }
    Canvas(Modifier.size(size)) {
        val s = stroke.toPx()
        val arcSize = Size(this.size.width - s, this.size.height - s)
        val topLeft = Offset(s / 2, s / 2)
        drawArc(color.copy(alpha = 0.25f), 0f, 360f, false, topLeft, arcSize, style = Stroke(s))
        if (progress < 0f) {
            drawArc(color, angle, 90f, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
        } else {
            drawArc(color, -90f, 360f * progress, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
        }
    }
}

private fun OngoingInfo.color(): Color = when (kind) {
    OngoingKind.Timer -> Ios.Orange
    OngoingKind.Navigation -> Ios.Green
    else -> Color(accent)
}

@Composable
private fun OngoingLeading(info: OngoingInfo, size: Dp) {
    when (info.kind) {
        OngoingKind.Timer -> Icon(Icons.Rounded.Timer, null, tint = Ios.Orange, modifier = Modifier.size(size))
        OngoingKind.Navigation -> BitmapIcon(info.icon, size, size / 4) {
            Icon(Icons.Rounded.Navigation, null, tint = Ios.Green, modifier = Modifier.size(size))
        }
        else -> BitmapIcon(info.appIcon, size, size / 4)
    }
}

// ------------------------------------------------------------------ compact

@Composable
internal fun OngoingCompact(info: OngoingInfo, m: IslandMetrics) {
    val h = m.pillH
    Row(Modifier.fillMaxSize().padding(horizontal = h * 0.24f), verticalAlignment = Alignment.CenterVertically) {
        OngoingLeading(info, h * 0.6f)
        Spacer(Modifier.weight(1f))
        Box(Modifier.widthIn(max = m.sideW), contentAlignment = Alignment.CenterEnd) {
            when (info.kind) {
                OngoingKind.Timer, OngoingKind.Elapsed ->
                    ChronoText(info, 14.sp, if (info.kind == OngoingKind.Timer) Ios.Orange else Color.White)
                OngoingKind.Navigation -> IText(info.title, 13.sp, Ios.Green, FontWeight.SemiBold)
                OngoingKind.Progress -> ProgressRing(info.progress ?: -1f, info.color(), h * 0.56f)
                OngoingKind.Generic -> IText(info.title, 12.sp, Color.White, FontWeight.Medium)
            }
        }
    }
}

/** The single icon shown in the split-off circle. */
@Composable
internal fun MinimalView(activity: LiveActivity, size: Dp) {
    when (activity) {
        is LiveActivity.Media -> MinimalMedia(activity.info, size)
        is LiveActivity.Call -> Icon(Icons.Rounded.Call, null, tint = Ios.Green, modifier = Modifier.size(size * 0.5f))
        is LiveActivity.Ongoing -> when (activity.info.kind) {
            OngoingKind.Progress -> ProgressRing(activity.info.progress ?: -1f, activity.info.color(), size * 0.6f)
            else -> OngoingLeading(activity.info, size * 0.56f)
        }
    }
}

// ------------------------------------------------------------------ expanded

internal fun ongoingExpandedHeight(info: OngoingInfo, m: IslandMetrics): Dp {
    val showText = info.text.isNotBlank() && info.kind != OngoingKind.Timer
    var h = m.openHeight(text = if (showText) 60.dp else 40.dp, side = 42.dp)
    if (info.progress != null) h += 16.dp
    if (info.actions.isNotEmpty()) h += 46.dp
    return h
}

@Composable
internal fun OngoingExpanded(info: OngoingInfo, m: IslandMetrics, actions: IslandActions) {
    val accent = info.color()
    val textTop = m.textTop
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = IslandMetrics.OpenPad)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                if (info.kind == OngoingKind.Generic || info.kind == OngoingKind.Progress) {
                    BitmapIcon(info.icon ?: info.appIcon, 42.dp, 10.dp)
                } else {
                    OngoingLeading(info, 36.dp)
                }
            }
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 8.dp, top = textTop)) {
                IText(info.appName, 12.sp, Ios.Gray)
                IText(info.title, 16.sp, weight = FontWeight.SemiBold)
                if (info.text.isNotBlank() && info.kind != OngoingKind.Timer) IText(info.text, 14.sp, Color(0xFFD1D1D6))
            }
            Box(Modifier.padding(top = 4.dp)) {
                when (info.kind) {
                    OngoingKind.Timer, OngoingKind.Elapsed ->
                        ChronoText(info, 24.sp, if (info.kind == OngoingKind.Timer) Ios.Orange else Color.White, FontWeight.Light)
                    OngoingKind.Progress -> info.progress?.takeIf { it >= 0f }?.let {
                        IText("${(it * 100).roundToInt()}%", 17.sp, accent, FontWeight.SemiBold)
                    }
                    else -> Unit
                }
            }
        }
        info.progress?.let { p ->
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f))) {
                if (p >= 0f) Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(accent))
            }
        }
        if (info.actions.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                info.actions.forEach { a ->
                    Box(
                        Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(18.dp))
                            .background(Ios.Fill2).clickable { actions.action(a) },
                        contentAlignment = Alignment.Center,
                    ) { IText(a.title, 14.sp, weight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ alerts

@Composable
internal fun BluetoothView(alert: IslandAlert.Bluetooth, m: IslandMetrics) {
    val h = m.pillH
    Row(Modifier.fillMaxSize().padding(horizontal = h * 0.3f), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (alert.audio) Icons.Rounded.Headphones else Icons.Rounded.Bluetooth, null,
            tint = Color.White, modifier = Modifier.size(h * 0.55f),
        )
        Spacer(Modifier.width(8.dp))
        IText(alert.name, 13.sp, Color.White, FontWeight.SemiBold, Modifier.widthIn(max = m.sideW))
        Spacer(Modifier.weight(1f))
        val level = alert.battery
        if (level != null) {
            IText("$level%", 13.sp, Ios.Green, FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            ProgressRing(level / 100f, Ios.Green, h * 0.5f)
        } else {
            IText("Connected", 13.sp, Ios.Gray, FontWeight.Medium)
        }
    }
}

@Composable
internal fun FocusView(alert: IslandAlert.Focus, m: IslandMetrics) {
    val h = m.pillH
    val tint = if (alert.on) Ios.Purple else Ios.Gray
    Row(Modifier.fillMaxSize().padding(horizontal = h * 0.32f), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(h * 0.7f).clip(CircleShape).background(tint.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.DarkMode, null, tint = tint, modifier = Modifier.size(h * 0.42f))
        }
        Spacer(Modifier.weight(1f))
        IText(if (alert.on) "Do Not Disturb" else "Focus Off", 13.sp, tint, FontWeight.SemiBold)
    }
}
