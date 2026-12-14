package com.island.dynamic.ui.island

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.data.IslandAlert
import kotlinx.coroutines.delay

/**
 * Face ID-style unlock: the island becomes a rounded square, the face glyph "scans",
 * then turns into a checkmark, then (optionally) your photo.
 * Purely visual: the phone's own fingerprint / face unlock does the real unlocking.
 */
@Composable
internal fun FaceIdView(alert: IslandAlert.Face, m: IslandMetrics, photo: Bitmap?, name: String) {
    val scan = rememberInfiniteTransition(label = "scan")
    val breathe by scan.animateFloat(0.9f, 1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val check = remember { Animatable(0f) }
    var showPhoto by remember { mutableStateOf(false) }
    val wobble = remember { Animatable(0f) }

    LaunchedEffect(alert.success) {
        if (!alert.success) {
            check.snapTo(0f)
            showPhoto = false
            // The little "looking around" wiggle iOS does while scanning.
            while (true) {
                wobble.animateTo(0f, keyframes { durationMillis = 900; -8f at 150; 8f at 450; 0f at 900 })
                delay(300)
            }
        } else {
            check.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            if (photo != null) {
                delay(550)
                showPhoto = true
            }
        }
    }

    Box(Modifier.fillMaxSize().padding(top = m.clearTop, bottom = 12.dp), contentAlignment = Alignment.Center) {
        if (!showPhoto) {
            Canvas(
                Modifier.size(52.dp).graphicsLayer {
                    val s = if (alert.success) 1f else breathe
                    scaleX = s; scaleY = s
                    rotationY = wobble.value * 3f
                },
            ) { drawFaceId(check.value) }
        }
        AnimatedVisibility(
            visible = showPhoto,
            enter = fadeIn(tween(250)) + scaleIn(spring(0.6f, 400f), initialScale = 0.6f),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val image = remember(photo) { photo?.asImageBitmap() }
                if (image != null) {
                    Image(image, null, Modifier.size(38.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                }
                Spacer(Modifier.height(3.dp))
                IText(if (name.isBlank()) "Welcome back" else "Hi, $name", 12.sp, weight = FontWeight.SemiBold)
            }
        }
    }
}

/** Face ID glyph in a 1x1 box: corner brackets + face, morphing into a checkmark as [check] goes 0→1. */
private fun DrawScope.drawFaceId(check: Float) {
    val w = size.width
    val stroke = Stroke(width = w * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val white = Color.White
    fun p(x: Float, y: Float) = Offset(x * w, y * w)

    // Corner brackets
    val c = 0.13f
    val l = 0.30f
    val corners = Path().apply {
        moveTo(0f, l * w); lineTo(0f, c * w); quadraticTo(0f, 0f, c * w, 0f); lineTo(l * w, 0f)
        moveTo((1 - l) * w, 0f); lineTo((1 - c) * w, 0f); quadraticTo(w, 0f, w, c * w); lineTo(w, l * w)
        moveTo(w, (1 - l) * w); lineTo(w, (1 - c) * w); quadraticTo(w, w, (1 - c) * w, w); lineTo((1 - l) * w, w)
        moveTo(l * w, w); lineTo(c * w, w); quadraticTo(0f, w, 0f, (1 - c) * w); lineTo(0f, (1 - l) * w)
    }
    drawPath(corners, white, style = stroke)

    // Face, fading out as the check comes in
    val faceAlpha = (1f - check * 1.6f).coerceIn(0f, 1f)
    if (faceAlpha > 0f) {
        val face = Path().apply {
            moveTo(0.33f * w, 0.36f * w); lineTo(0.33f * w, 0.44f * w)          // left eye
            moveTo(0.67f * w, 0.36f * w); lineTo(0.67f * w, 0.44f * w)          // right eye
            moveTo(0.5f * w, 0.36f * w); lineTo(0.5f * w, 0.57f * w); lineTo(0.44f * w, 0.57f * w) // nose
            moveTo(0.34f * w, 0.68f * w); quadraticTo(0.5f * w, 0.8f * w, 0.66f * w, 0.68f * w)  // smile
        }
        drawPath(face, white.copy(alpha = faceAlpha), style = stroke)
    }

    // Checkmark, drawn progressively
    val t = ((check - 0.25f) / 0.75f).coerceIn(0f, 1f)
    if (t > 0f) {
        val a = p(0.3f, 0.52f); val b = p(0.45f, 0.67f); val e = p(0.72f, 0.36f)
        val first = 0.35f
        val path = Path().apply {
            moveTo(a.x, a.y)
            if (t < first) {
                val k = t / first
                lineTo(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k)
            } else {
                lineTo(b.x, b.y)
                val k = (t - first) / (1 - first)
                lineTo(b.x + (e.x - b.x) * k, b.y + (e.y - b.y) * k)
            }
        }
        drawPath(path, white, style = stroke)
    }
}

/** Padlock in the leading slot; the shackle lifts and swings open on unlock. */
@Composable
internal fun LockView(alert: IslandAlert.Lock, m: IslandMetrics) {
    val h = m.pillH
    val open = remember { Animatable(if (alert.unlocked) 0f else 0f) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(alert.unlocked) {
        if (alert.unlocked) open.animateTo(1f, spring(0.55f, 300f))
        else {
            open.snapTo(0f)
            shake.animateTo(0f, keyframes { durationMillis = 500; -10f at 80; 9f at 180; -6f at 280; 3f at 380; 0f at 500 })
        }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = h * 0.32f), verticalAlignment = Alignment.CenterVertically) {
        Padlock(open.value, if (alert.unlocked) Color.White else Color.White, h * 0.56f, Modifier.graphicsLayer { rotationZ = shake.value })
        Spacer(Modifier.weight(1f))
        IText(if (alert.unlocked) "Unlocked" else "Locked", 13.sp, Ios.Gray, FontWeight.SemiBold)
    }
}

@Composable
internal fun Padlock(open: Float, color: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val stroke = w * 0.11f
        // body
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.18f, w * 0.46f),
            size = Size(w * 0.64f, w * 0.5f),
            cornerRadius = CornerRadius(w * 0.1f),
        )
        // shackle: pivots on its left leg and lifts
        val pivot = Offset(w * 0.32f, w * 0.46f)
        translate(top = -w * 0.1f * open) {
            rotate(degrees = -28f * open, pivot = pivot) {
                val shackle = Path().apply {
                    moveTo(w * 0.32f, w * 0.48f)
                    lineTo(w * 0.32f, w * 0.3f)
                    cubicTo(w * 0.32f, w * 0.06f, w * 0.68f, w * 0.06f, w * 0.68f, w * 0.3f)
                    lineTo(w * 0.68f, w * 0.48f - w * 0.1f * open)
                }
                drawPath(shackle, color, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}
