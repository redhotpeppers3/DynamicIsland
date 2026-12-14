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

enum class OngoingKind { Timer, Elapsed, Navigation, Progress, Generic }

data class NotificationAction(val title: String, val intent: PendingIntent?)

/** Any other app's ongoing notification: timers, navigation, downloads, recorders, rides… */
data class OngoingInfo(
    val key: String,
    val packageName: String,
    val appName: String,
    val kind: OngoingKind,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val appIcon: Bitmap?,
    /** 0..1, -1 for indeterminate, null when there is no progress bar. */
    val progress: Float?,
    /** Wall-clock base of a chronometer: end time for countdowns, start time otherwise. */
    val chronoBase: Long?,
    val countDown: Boolean,
    val accent: Int,
    val actions: List<NotificationAction>,
    val contentIntent: PendingIntent?,
    val postTime: Long,
)

/** Something that lives in the island for as long as it lasts (iOS "Live Activity"). */
sealed interface LiveActivity {
    val key: String
    val packageName: String
    val priority: Int
    val since: Long

    data class Media(val info: MediaInfo) : LiveActivity {
        override val key: String get() = "media"
        override val packageName: String get() = info.packageName
        override val priority: Int get() = 60
        override val since: Long get() = 0L
    }

    data class Call(val info: CallInfo) : LiveActivity {
        override val key: String get() = "call"
        override val packageName: String get() = info.packageName
        override val priority: Int get() = 100
        override val since: Long get() = info.startedAt
    }

    data class Ongoing(val info: OngoingInfo) : LiveActivity {
        override val key: String get() = info.key
        override val packageName: String get() = info.packageName
        override val priority: Int
            get() = when (info.kind) {
                OngoingKind.Navigation -> 90
                OngoingKind.Timer -> 80
                OngoingKind.Elapsed -> 70
                OngoingKind.Progress -> 40
                OngoingKind.Generic -> 20
            }
        override val since: Long get() = info.postTime
    }
}

/** Short-lived events that take over the island for a few seconds, then hand it back. */
sealed interface IslandAlert {
    val id: Long
    val durationMs: Long
    /** Alerts with the same key morph into each other instead of cross-fading. */
    val contentKey: String get() = "alert-$id"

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
        override val durationMs: Long = 4_500L,
        override val id: Long = AlertIds.next(),
    ) : IslandAlert

    data class Bluetooth(
        val address: String,
        val name: String,
        val audio: Boolean,
        val battery: Int?,
        override val id: Long = AlertIds.next(),
    ) : IslandAlert {
        override val durationMs: Long get() = 3_500L
        override val contentKey: String get() = "bt-$address"
    }

    data class Focus(val on: Boolean, override val id: Long = AlertIds.next()) : IslandAlert {
        override val durationMs: Long get() = 2_400L
    }

    /** Face ID-style scan; [success] turns the face into a checkmark. */
    data class Face(val success: Boolean, override val id: Long = AlertIds.next()) : IslandAlert {
        override val durationMs: Long get() = if (success) 2_300L else 2_800L
        override val contentKey: String get() = "face"
    }

    data class Lock(val unlocked: Boolean, override val id: Long = AlertIds.next()) : IslandAlert {
        override val durationMs: Long get() = 1_600L
        override val contentKey: String get() = "lock"
    }
}

internal object AlertIds {
    private val counter = AtomicLong()
    fun next(): Long = counter.incrementAndGet()
}

data class IslandState(
    val activities: List<LiveActivity> = emptyList(),
    val alert: IslandAlert? = null,
    val locked: Boolean = false,
    /** Package of the full-screen app in front, whose own activity iOS hides. */
    val foregroundPackage: String? = null,
) {
    fun visibleActivities(cfg: IslandConfig): List<LiveActivity> = activities.filter { a ->
        if (a.packageName in cfg.blockedApps) return@filter false
        if (cfg.hideForegroundApp && a !is LiveActivity.Call && a.packageName == foregroundPackage) return@filter false
        when (a) {
            is LiveActivity.Media -> cfg.showMedia
            is LiveActivity.Call -> cfg.showCalls
            is LiveActivity.Ongoing -> when (a.info.kind) {
                OngoingKind.Timer, OngoingKind.Elapsed -> cfg.showTimers
                OngoingKind.Navigation -> cfg.showNavigation
                OngoingKind.Progress -> cfg.showProgress
                OngoingKind.Generic -> cfg.showOtherOngoing
            }
        }
    }
}

interface MediaControls {
    fun playPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun open()
}
