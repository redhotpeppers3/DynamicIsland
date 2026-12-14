package com.island.dynamic.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.graphics.drawable.toBitmap
import com.island.dynamic.data.CallInfo
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.MediaControls
import com.island.dynamic.data.MediaInfo
import com.island.dynamic.data.NotificationAction
import com.island.dynamic.data.OngoingInfo
import com.island.dynamic.data.OngoingKind
import com.island.dynamic.ui.island.IslandUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Fake events so every island state can be tried without waiting for a real call or song. */
object Demo {
    private val scope = MainScope()
    private var silent = false
    private var focus = false
    private var downloadJob: Job? = null
    private const val TIMER = "demo-timer"
    private const val NAV = "demo-nav"
    private const val DOWNLOAD = "demo-download"
    private const val DEMO_PKG = "demo.island"

    fun music(context: Context) {
        IslandRepository.mediaControls = DemoControls
        IslandRepository.setMedia(
            MediaInfo(
                packageName = DEMO_PKG,
                title = "Midnight Drive",
                artist = "Neon Coast",
                art = artwork(),
                accent = 0xFFFF7AD9.toInt(),
                isPlaying = true,
                durationMs = 214_000,
                positionMs = 37_000,
                positionUpdatedAt = SystemClock.elapsedRealtime(),
                speed = 1f,
            )
        )
    }

    fun incomingCall() {
        IslandRepository.setCall(
            CallInfo(
                key = "demo-call", packageName = DEMO_PKG, caller = "Alex Morgan", avatar = null,
                incoming = true, startedAt = System.currentTimeMillis(),
                answer = null, decline = null, hangUp = null, contentIntent = null, demo = true,
            )
        )
    }

    fun timer(context: Context) = IslandRepository.putOngoing(
        ongoing(context, TIMER, OngoingKind.Timer, "Timer", "Pasta").copy(
            chronoBase = System.currentTimeMillis() + 5 * 60_000 + 999,
            countDown = true,
            actions = listOf(NotificationAction("Pause", null), NotificationAction("Cancel", null)),
        )
    )

    fun navigation(context: Context) = IslandRepository.putOngoing(
        ongoing(context, NAV, OngoingKind.Navigation, "300 m", "Turn right onto Market Street")
    )

    fun download(context: Context) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            for (i in 0..100 step 2) {
                IslandRepository.putOngoing(
                    ongoing(context, DOWNLOAD, OngoingKind.Progress, "Downloading update.zip", "${i * 18 / 10} MB of 180 MB")
                        .copy(progress = i / 100f, accent = 0xFF0A84FF.toInt())
                )
                delay(250)
            }
            delay(800)
            IslandRepository.removeOngoing(DOWNLOAD)
        }
    }

    fun notification(context: Context) {
        val icon = runCatching { context.packageManager.getApplicationIcon(context.packageName).toBitmap(96, 96) }.getOrNull()
        IslandRepository.showAlert(
            IslandAlert.Notification(
                key = "demo", packageName = context.packageName, appName = "Messages",
                title = "Jamie", text = "Are we still on for tonight? 🍕",
                icon = null, appIcon = icon, contentIntent = null,
            )
        )
    }

    fun charging(context: Context) = IslandRepository.showAlert(IslandAlert.Charging(level(context)))
    fun lowBattery() = IslandRepository.showAlert(IslandAlert.LowBattery(20))

    fun silent() {
        silent = !silent
        IslandRepository.showAlert(
            IslandAlert.Silent(if (silent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL)
        )
    }

    fun bluetooth() {
        scope.launch {
            val first = IslandAlert.Bluetooth("demo-bt", "AirPods Pro", audio = true, battery = null)
            IslandRepository.showAlert(first)
            delay(900)
            IslandRepository.showAlert(first.copy(battery = 85, id = first.id + 1_000_000))
        }
    }

    fun focus() {
        focus = !focus
        IslandRepository.showAlert(IslandAlert.Focus(focus))
    }

    fun unlock() {
        scope.launch {
            IslandRepository.showAlert(IslandAlert.Face(success = false))
            delay(1_400)
            IslandRepository.showAlert(IslandAlert.Face(success = true))
        }
    }

    fun lock() {
        scope.launch {
            IslandRepository.showAlert(IslandAlert.Lock(unlocked = false))
            delay(1_100)
            IslandRepository.showAlert(IslandAlert.Lock(unlocked = true))
        }
    }

    fun search() = IslandUi.openSearch()

    fun clear() {
        downloadJob?.cancel()
        IslandUi.collapse()
        IslandUi.pinnedKey = null
        IslandRepository.dismissAlert()
        IslandRepository.clearCall("demo-call")
        listOf(TIMER, NAV, DOWNLOAD).forEach(IslandRepository::removeOngoing)
        if (IslandRepository.mediaControls === DemoControls) {
            IslandRepository.setMedia(null)
            IslandRepository.mediaControls = null
        }
    }

    private fun ongoing(context: Context, key: String, kind: OngoingKind, title: String, text: String) = OngoingInfo(
        key = key, packageName = DEMO_PKG, appName = "Island demo", kind = kind, title = title, text = text,
        icon = null,
        appIcon = runCatching { context.packageManager.getApplicationIcon(context.packageName).toBitmap(96, 96) }.getOrNull(),
        progress = null, chronoBase = null, countDown = false, accent = 0xFF0A84FF.toInt(),
        actions = emptyList(), contentIntent = null, postTime = System.currentTimeMillis(),
    )

    private fun level(context: Context): Int =
        context.getSystemService(BatteryManager::class.java)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

    private fun artwork(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(),
            intArrayOf(0xFF2B1055.toInt(), 0xFFD53A9D.toInt(), 0xFFFF9A44.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        p.shader = RadialGradient(size * 0.5f, size * 0.62f, size * 0.28f,
            0xFFFFE29A.toInt(), 0x00FFE29A, Shader.TileMode.CLAMP)
        c.drawCircle(size * 0.5f, size * 0.62f, size * 0.28f, p)
        return bmp
    }

    private object DemoControls : MediaControls {
        override fun playPause() = IslandRepository.updateMedia {
            val now = SystemClock.elapsedRealtime()
            it.copy(isPlaying = !it.isPlaying, positionMs = it.currentPosition(now), positionUpdatedAt = now)
        }
        override fun next() = IslandRepository.updateMedia {
            it.copy(title = "Golden Hour", artist = "Solar Bloom", positionMs = 0, positionUpdatedAt = SystemClock.elapsedRealtime())
        }
        override fun previous() = IslandRepository.updateMedia {
            it.copy(positionMs = 0, positionUpdatedAt = SystemClock.elapsedRealtime())
        }
        override fun seekTo(positionMs: Long) = IslandRepository.updateMedia {
            it.copy(positionMs = positionMs, positionUpdatedAt = SystemClock.elapsedRealtime())
        }
        override fun open() = Unit
    }
}
