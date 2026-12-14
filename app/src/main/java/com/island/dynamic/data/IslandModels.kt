package com.island.dynamic.data

import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong

/** Now-playing media from any app's MediaSession. */
data class MediaInfo(
    val packageName: String,
    val title: String,
    val artist: String,
    val art: Bitmap?,
    /** Accent taken from the album art, used for the waveform (like iOS). */
    val accent: Int,
    val isPlaying: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    /** SystemClock.elapsedRealtime() at which [positionMs] was sampled. */
    val positionUpdatedAt: Long,
    val speed: Float,
) {
    fun currentPosition(now: Long = SystemClock.elapsedRealtime()): Long {
        val p = if (isPlaying) positionMs + ((now - positionUpdatedAt) * speed).toLong() else positionMs
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

/** A phone / VoIP call, read from a CATEGORY_CALL notification. */
data class CallInfo(
    val key: String,
    val packageName: String,
    val caller: String,
    val avatar: Bitmap?,
    val incoming: Boolean,
    /** Wall-clock start time, for the running call timer. */
    val startedAt: Long,
    val answer: PendingIntent?,
    val decline: PendingIntent?,
    val hangUp: PendingIntent?,
    val contentIntent: PendingIntent?,
    val demo: Boolean = false,
)

/** Short-lived events that take over the island for a few seconds, then hand it back. */
sealed interface IslandAlert {
    val id: Long
    val durationMs: Long

    data class Charging(val level: Int, override val id: Long = AlertIds.next()) : IslandAlert {
        override val durationMs: Long get() = 3_000L
    }

    data class LowBattery(val level: Int, override val id: Long = AlertIds.next()) : IslandAlert {
        override val durationMs: Long get() = 4_500L
    }

    data class Silent(val ringerMode: Int, override val id: Long = AlertIds.next()) : IslandAlert {
        val silent: Boolean get() = ringerMode != AudioManager.RINGER_MODE_NORMAL
        override val durationMs: Long get() = 2_200L
    }

    data class Notification(
        val key: String,
        val packageName: String,
        val appName: String,
        val title: String,
        val text: String,
        val icon: Bitmap?,
        val appIcon: Bitmap?,
        val contentIntent: PendingIntent?,
        override val id: Long = AlertIds.next(),
    ) : IslandAlert {
        override val durationMs: Long get() = 4_500L
    }
}

internal object AlertIds {
    private val counter = AtomicLong()
    fun next(): Long = counter.incrementAndGet()
}

data class IslandState(
    val media: MediaInfo? = null,
    val call: CallInfo? = null,
    val alert: IslandAlert? = null,
)

interface MediaControls {
    fun playPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun open()
}
