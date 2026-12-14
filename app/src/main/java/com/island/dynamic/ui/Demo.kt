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

/** Fake events so every island state can be tried without waiting for a real call or song. */
object Demo {
    private var silent = false

    fun music(context: Context) {
        IslandRepository.mediaControls = DemoControls
        IslandRepository.setMedia(
            MediaInfo(
                packageName = context.packageName,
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
                key = "demo-call", packageName = "", caller = "Alex Morgan", avatar = null,
                incoming = true, startedAt = System.currentTimeMillis(),
                answer = null, decline = null, hangUp = null, contentIntent = null, demo = true,
            )
        )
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

    fun charging(context: Context) =
        IslandRepository.showAlert(IslandAlert.Charging(level(context)))

    fun lowBattery() = IslandRepository.showAlert(IslandAlert.LowBattery(20))

    fun silent() {
        silent = !silent
        IslandRepository.showAlert(
            IslandAlert.Silent(if (silent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL)
        )
    }

    fun clear() {
        IslandRepository.dismissAlert()
        IslandRepository.clearCall("demo-call")
        if (IslandRepository.mediaControls === DemoControls) {
            IslandRepository.setMedia(null)
            IslandRepository.mediaControls = null
        }
    }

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
