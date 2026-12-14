package com.island.dynamic.ui.island

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.media.AudioManager
import com.island.dynamic.data.CallInfo
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.MediaInfo
import kotlinx.coroutines.delay
import java.util.Locale

// iOS system colours (dark appearance)
internal object Ios {
    val Green = Color(0xFF30D158)
    val Red = Color(0xFFFF453A)
    val Orange = Color(0xFFFF9F0A)
    val Gray = Color(0xFF8E8E93)
    val Fill = Color(0xFF2C2C2E)
    val Fill2 = Color(0xFF3A3A3C)
    val Blue = Color(0xFF0A84FF)
    val Purple = Color(0xFF5E5CE6)
}

// ------------------------------------------------------------------ shared bits

@Composable
internal fun IText(
    text: String, size: TextUnit, color: Color = Color.White, weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier, align: TextAlign? = null, maxLines: Int = 1,
) = Text(
    text = text, color = color, fontSize = size, fontWeight = weight, maxLines = maxLines,
    overflow = TextOverflow.Ellipsis, modifier = modifier, textAlign = align, letterSpacing = (-0.2).sp,
)

@Composable
internal fun AlbumArt(media: MediaInfo, size: Dp, corner: Dp) {
    val bmp = media.art
    val image = remember(bmp) { bmp?.asImageBitmap() }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(Color(media.accent).copy(alpha = 0.9f), Ios.Fill))),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
        }
    }
}

/**
 * The bouncing audio bars, tinted with the album's colour.
 * Battery: bars step about 11 times a second (not every display frame), and stop
 * completely while paused, so the screen can stay at its lowest refresh rate.
 */
@Composable
internal fun Waveform(playing: Boolean, color: Color, modifier: Modifier, bars: Int = 5) {
    val levels = remember(bars) { FloatArray(bars) { 0.3f } }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(playing) {
        if (!playing) {
            levels.fill(0f)
            tick++
            return@LaunchedEffect
        }
        val random = java.util.Random()
        while (true) {
            for (i in levels.indices) levels[i] = 0.25f + random.nextFloat() * 0.75f
            tick++
            delay(90)
        }
    }
    Canvas(modifier) {
        tick // redraw (not recompose) on every step
        val barW = size.width / (bars * 1.75f)
        val step = (size.width - barW) / (bars - 1)
        for (i in 0 until bars) {
            val lv = 0.16f + (levels[i] - 0.16f).coerceAtLeast(0f)
            val h = (size.height * lv).coerceAtLeast(barW)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * step, (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
}

@Composable
internal fun MinimalMedia(media: MediaInfo, size: Dp) {
    Waveform(media.isPlaying, Color(media.accent), Modifier.size(size * 0.5f, size * 0.36f), bars = 4)
}

@Composable
internal fun PressableIcon(
    icon: ImageVector, size: Dp, tint: Color = Color.White,
    background: Color? = null, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.84f else 1f, spring(0.55f, 600f), label = "btn")
    Box(
        Modifier.size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .then(if (background != null) Modifier.background(background) else Modifier)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(if (background != null) size * 0.5f else size * 0.82f))
    }
}

internal fun formatDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

@Composable
private fun rememberCallSeconds(startedAt: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - (now - startedAt) % 1000)
        }
    }
    return ((now - startedAt) / 1000).coerceAtLeast(0)
}

@Composable
internal fun Avatar(name: String, bitmap: android.graphics.Bitmap?, size: Dp) {
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xFFA1A1A6), Color(0xFF6E6E73)))),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else {
            val initials = name.split(' ').filter { it.isNotBlank() }.take(2)
                .joinToString("") { it.first().uppercase() }.ifBlank { "?" }
            IText(initials, (size.value * 0.38f).sp, weight = FontWeight.SemiBold)
        }
    }
}

// ------------------------------------------------------------------ media

@Composable
internal fun CompactMediaView(media: MediaInfo, m: IslandMetrics) {
    val h = m.pillH
    Row(
        Modifier.fillMaxSize().padding(horizontal = h * 0.2f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(media, h * 0.66f, h * 0.17f)
        Spacer(Modifier.weight(1f))
        Waveform(media.isPlaying, Color(media.accent), Modifier.size(h * 0.62f, h * 0.44f))
    }
}

internal fun mediaExpandedHeight(m: IslandMetrics) = m.openHeight(text = 42.dp, side = 48.dp) + 74.dp

@Composable
internal fun ExpandedMediaView(media: MediaInfo, m: IslandMetrics, actions: IslandActions) {
    val controls = actions.media
    // Art sits beside the camera; text in the middle starts just under it.
    val textTop = m.textTop
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = IslandMetrics.OpenPad)) {
        Row(verticalAlignment = Alignment.Top) {
            AlbumArt(media, 48.dp, 12.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 10.dp, top = textTop)) {
                IText(media.title.ifBlank { "Not Playing" }, 15.sp, weight = FontWeight.SemiBold)
                IText(media.artist, 14.sp, color = Ios.Gray)
            }
            Waveform(
                media.isPlaying, Color(media.accent),
                Modifier.padding(top = 14.dp).size(26.dp, 18.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        ProgressRow(media) { controls?.seekTo(it) }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PressableIcon(Icons.Rounded.FastRewind, 36.dp) { controls?.previous() }
            PressableIcon(if (media.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 44.dp) {
                controls?.playPause()
            }
            PressableIcon(Icons.Rounded.FastForward, 36.dp) { controls?.next() }
        }
    }
}

@Composable
private fun ProgressRow(media: MediaInfo, onSeek: (Long) -> Unit) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.isPlaying, media.positionUpdatedAt) {
        now = SystemClock.elapsedRealtime()
        while (media.isPlaying) { delay(500); now = SystemClock.elapsedRealtime() }
    }
    var drag by remember { mutableStateOf<Float?>(null) }
    val duration = media.durationMs
    val position = media.currentPosition(now)
    val fraction = (drag ?: if (duration > 0) position.toFloat() / duration else 0f).coerceIn(0f, 1f)
    val shown = if (drag != null) (fraction * duration).toLong() else position
    val barHeight by animateDpAsState(if (drag != null) 11.dp else 6.dp, spring(0.7f, 500f), label = "bar")

    Row(verticalAlignment = Alignment.CenterVertically) {
        IText(formatDuration(shown), 11.sp, Ios.Gray, FontWeight.Medium, Modifier.width(42.dp))
        Box(
            Modifier.weight(1f).height(24.dp)
                .pointerInput(duration) {
                    if (duration <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            drag = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = { drag?.let { onSeek((it * duration).toLong()) }; drag = null },
                        onDragCancel = { drag = null },
                    )
                }
                .pointerInput(duration) {
                    if (duration <= 0) return@pointerInput
                    detectTapGestures { onSeek(((it.x / size.width).coerceIn(0f, 1f) * duration).toLong()) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.fillMaxWidth().height(barHeight).clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.2f)),
            ) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White))
            }
        }
        IText(
            if (duration > 0) "-" + formatDuration(duration - shown) else "--:--",
            11.sp, Ios.Gray, FontWeight.Medium, Modifier.width(46.dp), TextAlign.End,
        )
    }
}

// ------------------------------------------------------------------ calls

@Composable
internal fun CompactCallView(call: CallInfo, m: IslandMetrics) {
    val h = m.pillH
    val seconds = rememberCallSeconds(call.startedAt)
    Row(
        Modifier.fillMaxSize().padding(horizontal = h * 0.3f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Call, null, tint = Ios.Green, modifier = Modifier.size(h * 0.46f))
        Spacer(Modifier.width(4.dp))
        IText(formatDuration(seconds * 1000), 13.sp, Ios.Green, FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Waveform(true, Ios.Green, Modifier.size(h * 0.62f, h * 0.42f))
    }
}

internal fun callHeight(m: IslandMetrics, incoming: Boolean) =
    m.openHeight(text = if (incoming) 42.dp else 60.dp, side = 44.dp)

@Composable
internal fun CallView(call: CallInfo, m: IslandMetrics, actions: IslandActions, incoming: Boolean) {
    val seconds = rememberCallSeconds(call.startedAt)
    Row(
        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = IslandMetrics.OpenPad),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(call.caller, call.avatar, 44.dp)
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 8.dp, top = m.textTop)) {
            IText(if (incoming) "Incoming call" else "Ongoing call", 13.sp, Ios.Gray)
            IText(call.caller, 17.sp, weight = FontWeight.SemiBold)
            if (!incoming) IText(formatDuration(seconds * 1000), 13.sp, Ios.Green, FontWeight.Medium)
        }
        if (incoming) {
            PressableIcon(Icons.Rounded.CallEnd, 44.dp, background = Ios.Red) { actions.decline(call) }
            Spacer(Modifier.width(10.dp))
            PressableIcon(Icons.Rounded.Call, 44.dp, background = Ios.Green) { actions.answer(call) }
        } else {
            PressableIcon(Icons.Rounded.CallEnd, 44.dp, background = Ios.Red) { actions.hangUp(call) }
        }
    }
}

// ------------------------------------------------------------------ alerts

@Composable
internal fun SilentView(alert: IslandAlert.Silent, m: IslandMetrics) {
    val h = m.pillH
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(alert.id) {
        rotation.animateTo(0f, keyframes {
            durationMillis = 700
            -22f at 80; 18f at 180; -12f at 290; 8f at 400; -3f at 520; 0f at 700
        })
    }
    val icon = when (alert.ringerMode) {
        AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration
        AudioManager.RINGER_MODE_SILENT -> Icons.Rounded.NotificationsOff
        else -> Icons.Rounded.Notifications
    }
    val label = when (alert.ringerMode) {
        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
        AudioManager.RINGER_MODE_SILENT -> "Silent"
        else -> "Ring"
    }
    Row(
        Modifier.fillMaxSize().padding(start = h * 0.14f, end = h * 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(h * 0.74f, h * 0.74f).clip(RoundedCornerShape(50))
                .background(if (alert.silent) Ios.Red else Ios.Fill2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, null, tint = Color.White,
                modifier = Modifier.size(h * 0.44f).graphicsLayer {
                    rotationZ = rotation.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.1f)
                },
            )
        }
        Spacer(Modifier.weight(1f))
        IText(label, 14.sp, if (alert.silent) Ios.Red else Color.White, FontWeight.SemiBold)
    }
}

@Composable
internal fun BatteryGlyph(level: Int, color: Color, modifier: Modifier) {
    val fill = remember { Animatable(0f) }
    LaunchedEffect(level) { fill.animateTo(level / 100f, tween(700, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val nubW = size.width * 0.07f
        val bodyW = size.width - nubW - size.width * 0.03f
        val stroke = size.height * 0.09f
        val r = size.height * 0.28f
        drawRoundRect(
            color = Color.White.copy(alpha = 0.35f), size = Size(bodyW, size.height),
            cornerRadius = CornerRadius(r), style = Stroke(stroke),
        )
        val inset = stroke * 1.6f
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size(((bodyW - inset * 2) * fill.value).coerceAtLeast(0f), size.height - inset * 2),
            cornerRadius = CornerRadius(r * 0.6f),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.35f),
            topLeft = Offset(size.width - nubW, size.height * 0.32f),
            size = Size(nubW, size.height * 0.36f),
            cornerRadius = CornerRadius(nubW),
        )
    }
}

@Composable
internal fun ChargingView(alert: IslandAlert.Charging, m: IslandMetrics) {
    val h = m.pillH
    Row(
        Modifier.fillMaxSize().padding(horizontal = h * 0.42f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IText("Charging", 14.sp, Color.White, FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        IText("${alert.level}%", 14.sp, Ios.Green, FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        BatteryGlyph(alert.level, Ios.Green, Modifier.size(h * 0.82f, h * 0.4f))
    }
}

@Composable
internal fun LowBatteryView(alert: IslandAlert.LowBattery, m: IslandMetrics) {
    Row(
        Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = IslandMetrics.OpenPad),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(top = m.textTop)) {
            IText("Low Battery", 16.sp, weight = FontWeight.SemiBold)
            IText("${alert.level}% remaining", 14.sp, Ios.Gray)
        }
        IText("${alert.level}%", 15.sp, Ios.Red, FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        BatteryGlyph(alert.level, Ios.Red, Modifier.padding(top = 2.dp).size(34.dp, 16.dp))
    }
}

@Composable
internal fun NotificationView(alert: IslandAlert.Notification, m: IslandMetrics) {
    val icon = remember(alert.icon) { alert.icon?.asImageBitmap() }
    val appIcon = remember(alert.appIcon) { alert.appIcon?.asImageBitmap() }
    Row(
        Modifier.fillMaxSize().padding(start = 12.dp, end = 14.dp, top = IslandMetrics.OpenPad, bottom = IslandMetrics.OpenPad),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(40.dp)) {
            when {
                icon != null -> Image(icon, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                appIcon != null -> Image(appIcon, null, Modifier.fillMaxSize().clip(RoundedCornerShape(11.dp)))
                else -> Box(Modifier.fillMaxSize().clip(RoundedCornerShape(11.dp)).background(Ios.Fill2))
            }
            // App badge on the avatar, like iOS communication notifications.
            if (icon != null && appIcon != null) {
                Image(
                    appIcon, null,
                    Modifier.size(16.dp).align(Alignment.BottomEnd).clip(RoundedCornerShape(4.dp)),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = m.textTop)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IText(alert.title, 15.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp))
                IText("now", 12.sp, Ios.Gray)
            }
            if (alert.text.isNotBlank()) IText(alert.text, 14.sp, Color(0xFFD1D1D6))
        }
    }
}
