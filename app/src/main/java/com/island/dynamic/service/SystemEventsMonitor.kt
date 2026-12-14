package com.island.dynamic.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.IslandSettings

/** Charger plugged in, low battery and ringer (silent / vibrate) changes. */
class SystemEventsMonitor(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val battery = context.getSystemService(BatteryManager::class.java)
    private var lastRingerMode = audio.ringerMode
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val cfg = IslandSettings.config.value
            if (!cfg.enabled) return
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED ->
                    if (cfg.showCharging) IslandRepository.showAlert(IslandAlert.Charging(level()))
                Intent.ACTION_BATTERY_LOW ->
                    if (cfg.showCharging) IslandRepository.showAlert(IslandAlert.LowBattery(level()))
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    if (isInitialStickyBroadcast) return
                    val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, audio.ringerMode)
                    if (mode != lastRingerMode) {
                        lastRingerMode = mode
                        if (cfg.showSilent) IslandRepository.showAlert(IslandAlert.Silent(mode))
                    }
                }
            }
        }
    }

    fun level(): Int = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

    fun start() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
    }

    fun stop() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }
}
