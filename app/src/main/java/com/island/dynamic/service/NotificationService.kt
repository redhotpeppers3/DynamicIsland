package com.island.dynamic.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import com.island.dynamic.data.CallInfo
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.IslandSettings
import com.island.dynamic.data.NotificationAction
import com.island.dynamic.data.OngoingInfo
import com.island.dynamic.data.OngoingKind
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class NotificationService : NotificationListenerService() {
    private var tracker: MediaSessionTracker? = null
    private val lastPosted = HashMap<String, Long>()
    private val appIcons = HashMap<String, Bitmap?>()
    private val appNames = HashMap<String, String>()

    // Battery: some apps (fitness, VPN meters, downloads) repost their notification many times
    // a second. Each key reaches the island at most once a second; the latest post wins.
    private val handler = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private val published = HashMap<String, OngoingInfo>()
    private val lastOngoingAt = HashMap<String, Long>()
    private val pendingOngoing = HashMap<String, Runnable>()

    override fun onListenerConnected() {
        tracker?.stop()
        tracker = MediaSessionTracker(this).also { it.start() }
        rescan()
        // Re-check what is shown when the relevant settings change.
        scope.launch {
            IslandSettings.config
                .map { listOf(it.enabled, it.showTimers, it.showNavigation, it.showProgress, it.showOtherOngoing, it.blockedApps) }
                .distinctUntilChanged()
                .drop(1)
                .collect { rescan() }
        }
    }

    private fun rescan() {
        clearOngoingState()
        runCatching {
            val ranking = currentRanking
            activeNotifications?.forEach { if (!handleCall(it)) handleOngoing(it, ranking, force = true) }
        }
    }

    private fun clearOngoingState() {
        pendingOngoing.values.forEach(handler::removeCallbacks)
        pendingOngoing.clear()
        published.clear()
        lastOngoingAt.clear()
        IslandRepository.clearOngoing()
    }

    private fun removeOngoing(key: String) {
        pendingOngoing.remove(key)?.let(handler::removeCallbacks)
        published.remove(key)
        lastOngoingAt.remove(key)
        IslandRepository.removeOngoing(key)
    }

    override fun onListenerDisconnected() {
        tracker?.stop()
        tracker = null
        scope.coroutineContext.cancelChildren()
        clearOngoingState()
    }

    override fun onDestroy() {
        tracker?.stop()
        tracker = null
        scope.cancel()
        clearOngoingState()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        if (handleCall(sbn)) return
        if (handleOngoing(sbn, rankingMap)) return
        maybeShowAlert(sbn, rankingMap)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        IslandRepository.clearCall(sbn.key)
        removeOngoing(sbn.key)
    }

    // ---------------------------------------------------------------- calls

    private fun handleCall(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (n.category != Notification.CATEGORY_CALL) return false
        // Missed-call notifications are CATEGORY_CALL too, but neither ongoing nor full-screen.
        if (!sbn.isOngoing && n.fullScreenIntent == null) return false
        val ex = n.extras

        var answer: PendingIntent? = null
        var decline: PendingIntent? = null
        var hangUp: PendingIntent? = null
        var person: Person? = null
        var callType = 0
        if (Build.VERSION.SDK_INT >= 31) {
            answer = BundleCompat.getParcelable(ex, Notification.EXTRA_ANSWER_INTENT, PendingIntent::class.java)
            decline = BundleCompat.getParcelable(ex, Notification.EXTRA_DECLINE_INTENT, PendingIntent::class.java)
            hangUp = BundleCompat.getParcelable(ex, Notification.EXTRA_HANG_UP_INTENT, PendingIntent::class.java)
            person = BundleCompat.getParcelable(ex, Notification.EXTRA_CALL_PERSON, Person::class.java)
            callType = ex.getInt(Notification.EXTRA_CALL_TYPE, 0)
        }
        // Older dialers: match buttons by their labels.
        n.actions?.forEach { a ->
            val t = a.title?.toString()?.lowercase().orEmpty()
            when {
                answer == null && ("answer" in t || "accept" in t) -> answer = a.actionIntent
                decline == null && ("decline" in t || "reject" in t) -> decline = a.actionIntent
                hangUp == null && ("hang up" in t || "end call" in t || "hang" in t) -> hangUp = a.actionIntent
            }
        }
        val incoming = when (callType) {
            1 -> true          // CallStyle.CALL_TYPE_INCOMING
            2, 3 -> false      // ONGOING, SCREENING
            else -> answer != null || n.fullScreenIntent != null
        }
        val caller = person?.name?.toString()?.takeIf { it.isNotBlank() }
            ?: ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
            ?: "Call"
        val avatar = person?.icon?.let(::iconBitmap) ?: n.getLargeIcon()?.let(::iconBitmap)

        IslandRepository.setCall(
            CallInfo(
                key = sbn.key,
                packageName = sbn.packageName,
                caller = caller,
                avatar = avatar,
                incoming = incoming,
                startedAt = if (n.`when` > 0) n.`when` else sbn.postTime,
                answer = answer,
                decline = decline ?: hangUp,
                hangUp = hangUp ?: decline,
                contentIntent = n.contentIntent,
            )
        )
        return true
    }

    // ------------------------------------------------------ ongoing activities

    /** Returns true when [sbn] is an ongoing notification (shown as a live activity, never as an alert). */
    private fun handleOngoing(sbn: StatusBarNotification, rankingMap: RankingMap?, force: Boolean = false): Boolean {
        val n = sbn.notification
        val ongoing = sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0
        if (!ongoing) {
            if (sbn.key in published) removeOngoing(sbn.key)
            return false
        }
        if (sbn.packageName == packageName || sbn.packageName in SYSTEM_PACKAGES) return true
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return true // handled by MediaSessionTracker
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return true

        val ex = n.extras
        val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val countDown = ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
        val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val value = ex.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val kind = when {
            n.category == Notification.CATEGORY_NAVIGATION -> OngoingKind.Navigation
            n.category == "stopwatch" || (chrono && countDown) -> OngoingKind.Timer
            chrono -> OngoingKind.Elapsed
            max > 0 || indeterminate -> OngoingKind.Progress
            else -> OngoingKind.Generic
        }
        // Don't spend anything on activities that are switched off.
        val cfg = IslandSettings.config.value
        val wanted = cfg.enabled && sbn.packageName !in cfg.blockedApps && when (kind) {
            OngoingKind.Timer, OngoingKind.Elapsed -> cfg.showTimers
            OngoingKind.Navigation -> cfg.showNavigation
            OngoingKind.Progress -> cfg.showProgress
            OngoingKind.Generic -> cfg.showOtherOngoing
        }
        if (!wanted) {
            if (sbn.key in published) removeOngoing(sbn.key)
            return true
        }

        val (title, text) = titleAndText(n)
        val previous = published[sbn.key]
        val now = SystemClock.elapsedRealtime()
        val since = now - (lastOngoingAt[sbn.key] ?: 0L)
        val important = previous == null || previous.kind != kind || previous.title != title
        if (!force && !important && since < MIN_ONGOING_INTERVAL_MS) {
            pendingOngoing.remove(sbn.key)?.let(handler::removeCallbacks)
            val retry = Runnable {
                pendingOngoing.remove(sbn.key)
                handleOngoing(sbn, null, force = true)
            }
            pendingOngoing[sbn.key] = retry
            handler.postDelayed(retry, MIN_ONGOING_INTERVAL_MS - since)
            return true
        }
        lastOngoingAt[sbn.key] = now

        if (kind == OngoingKind.Generic) {
            // "App is running" style notifications are usually silent; skip those.
            val ranking = Ranking()
            if (rankingMap?.getRanking(sbn.key, ranking) == true &&
                ranking.importance < NotificationManager.IMPORTANCE_LOW
            ) return true
            if (title.isBlank() && text.isBlank()) return true
        }

        val info = OngoingInfo(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName(sbn.packageName),
                kind = kind,
                title = title.ifBlank { appName(sbn.packageName) },
                text = text,
                // Decoding icons is the expensive part; reuse the last one unless the content moved on.
                icon = if (previous != null && !important) previous.icon else n.getLargeIcon()?.let(::iconBitmap),
                appIcon = appIcon(sbn.packageName),
                progress = when {
                    max > 0 -> (value.toFloat() / max).coerceIn(0f, 1f)
                    indeterminate -> -1f
                    else -> null
                },
                chronoBase = if (chrono || kind == OngoingKind.Timer) n.`when`.takeIf { it > 0 } else null,
                countDown = countDown,
                accent = readableAccent(n.color),
                actions = n.actions.orEmpty()
                    .filter { it.remoteInputs.isNullOrEmpty() && !it.title.isNullOrBlank() }
                    .take(3)
                    .map { NotificationAction(it.title.toString(), it.actionIntent) },
                contentIntent = n.contentIntent,
                postTime = previous?.postTime ?: sbn.postTime,
            )
        if (previous != null && previous.copy(actions = info.actions, contentIntent = info.contentIntent) == info) return true
        published[sbn.key] = info
        IslandRepository.putOngoing(info)
        return true
    }

    // -------------------------------------------------------- notifications

    private fun maybeShowAlert(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val cfg = IslandSettings.config.value
        if (!cfg.enabled || !cfg.showNotifications) return
        if (sbn.packageName == packageName || sbn.packageName in cfg.blockedApps) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return

        // Only things that would make a sound / heads-up, and respect Do Not Disturb.
        val ranking = Ranking()
        if (rankingMap?.getRanking(sbn.key, ranking) == true) {
            if (ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) return
            if (!ranking.matchesInterruptionFilter()) return
        }

        val now = SystemClock.elapsedRealtime()
        val previous = lastPosted.put(sbn.key, now)
        if (lastPosted.size > 300) lastPosted.clear()
        if (previous != null && (n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 || now - previous < 1_500)) return

        var (title, text) = titleAndText(n)
        if (title.isBlank() && text.isBlank()) return
        val appName = appName(sbn.packageName)
        var large = n.getLargeIcon()?.let(::iconBitmap)

        // Like iOS "Show previews: when unlocked".
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (locked && cfg.hidePreviewsWhenLocked && n.visibility != Notification.VISIBILITY_PUBLIC) {
            title = appName
            text = "Notification"
            large = null
        }
        IslandRepository.noteRecent(sbn.packageName)
        IslandRepository.showAlert(
            IslandAlert.Notification(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                title = title.ifBlank { appName },
                text = text,
                icon = large,
                appIcon = appIcon(sbn.packageName),
                contentIntent = n.contentIntent,
                durationMs = (cfg.notificationSeconds * 1000).toLong(),
            )
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun titleAndText(n: Notification): Pair<String, String> {
        val ex = n.extras
        val title = (ex.getCharSequence(Notification.EXTRA_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE_BIG))
            ?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_SUB_TEXT))?.toString().orEmpty()
        return title to text
    }

    private fun appName(pkg: String): String = appNames.getOrPut(pkg) {
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }
            .getOrDefault(pkg)
    }

    private fun appIcon(pkg: String): Bitmap? = appIcons.getOrPut(pkg) {
        runCatching { packageManager.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull()
    }

    private fun iconBitmap(icon: Icon): Bitmap? =
        runCatching { icon.loadDrawable(this)?.toBitmap(144, 144) }.getOrNull()

    private fun readableAccent(color: Int): Int {
        if (color == Notification.COLOR_DEFAULT || color == 0) return DEFAULT_ACCENT
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color or 0xFF000000.toInt(), hsl)
        hsl[2] = hsl[2].coerceIn(0.55f, 0.8f)
        return ColorUtils.HSLToColor(hsl)
    }

    private companion object {
        const val DEFAULT_ACCENT = 0xFF0A84FF.toInt()
        const val MIN_ONGOING_INTERVAL_MS = 1_000L
        val SYSTEM_PACKAGES = setOf("android", "com.android.systemui", "com.android.providers.downloads.ui.debug")
    }
}
