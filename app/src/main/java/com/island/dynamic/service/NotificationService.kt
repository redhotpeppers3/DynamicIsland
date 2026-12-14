package com.island.dynamic.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import com.island.dynamic.data.CallInfo
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.IslandSettings

class NotificationService : NotificationListenerService() {
    private var tracker: MediaSessionTracker? = null
    private val lastPosted = HashMap<String, Long>()

    override fun onListenerConnected() {
        tracker?.stop()
        tracker = MediaSessionTracker(this).also { it.start() }
        runCatching { activeNotifications?.forEach { handleCall(it) } }
    }

    override fun onListenerDisconnected() {
        tracker?.stop()
        tracker = null
    }

    override fun onDestroy() {
        tracker?.stop()
        tracker = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        if (handleCall(sbn)) return
        maybeShowAlert(sbn, rankingMap)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        IslandRepository.clearCall(sbn.key)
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

    // -------------------------------------------------------- notifications

    private fun maybeShowAlert(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val cfg = IslandSettings.config.value
        if (!cfg.enabled || !cfg.showNotifications) return
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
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

        val ex = n.extras
        val title = (ex.getCharSequence(Notification.EXTRA_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE_BIG))
            ?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT))
            ?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val pm = packageManager
        val appName = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString() }
            .getOrDefault(sbn.packageName)
        val appIcon = runCatching { pm.getApplicationIcon(sbn.packageName).toBitmap(96, 96) }.getOrNull()
        val large = n.getLargeIcon()?.let(::iconBitmap)

        IslandRepository.showAlert(
            IslandAlert.Notification(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                title = title.ifBlank { appName },
                text = text,
                icon = large,
                appIcon = appIcon,
                contentIntent = n.contentIntent,
            )
        )
    }

    private fun iconBitmap(icon: Icon): Bitmap? =
        runCatching { icon.loadDrawable(this)?.toBitmap(144, 144) }.getOrNull()
}
