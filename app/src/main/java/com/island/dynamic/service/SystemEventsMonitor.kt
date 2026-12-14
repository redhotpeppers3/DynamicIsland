package com.island.dynamic.service

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.IslandSettings
import com.island.dynamic.ui.island.IslandUi

/** Charger, battery, ringer, Do Not Disturb, Bluetooth and lock / unlock. */
class SystemEventsMonitor(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var lastRingerMode = audio.ringerMode
    private var lastFocus = focusOn()
    private val btBattery = HashMap<String, Int>()
    private var registered = false

    private val showLockedAfterScan = Runnable {
        if (keyguard.isKeyguardLocked) IslandRepository.showAlert(IslandAlert.Lock(unlocked = false))
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val cfg = IslandSettings.config.value
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    handler.removeCallbacks(showLockedAfterScan)
                    IslandUi.collapse()
                    IslandRepository.setLocked(true)
                }
                Intent.ACTION_SCREEN_ON -> {
                    val locked = keyguard.isKeyguardLocked
                    IslandRepository.setLocked(locked)
                    if (locked && cfg.enabled && cfg.showLockUnlock) {
                        if (cfg.faceIdAnimation) {
                            IslandRepository.showAlert(IslandAlert.Face(success = false))
                            handler.postDelayed(showLockedAfterScan, 2_600)
                        } else {
                            IslandRepository.showAlert(IslandAlert.Lock(unlocked = false))
                        }
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    handler.removeCallbacks(showLockedAfterScan)
                    IslandRepository.setLocked(false)
                    if (cfg.enabled && cfg.showLockUnlock) {
                        IslandRepository.showAlert(
                            if (cfg.faceIdAnimation) IslandAlert.Face(success = true) else IslandAlert.Lock(unlocked = true)
                        )
                    }
                }
            }
            if (!cfg.enabled) return
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED ->
                    if (cfg.showCharging) IslandRepository.showAlert(IslandAlert.Charging(level()))
                Intent.ACTION_BATTERY_LOW ->
                    if (cfg.showLowBattery) IslandRepository.showAlert(IslandAlert.LowBattery(level()))
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    if (isInitialStickyBroadcast) return
                    val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, audio.ringerMode)
                    if (mode != lastRingerMode) {
                        lastRingerMode = mode
                        if (cfg.showSilent) IslandRepository.showAlert(IslandAlert.Silent(mode))
                    }
                }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    val on = focusOn()
                    if (on != lastFocus) {
                        lastFocus = on
                        if (cfg.showFocus) IslandRepository.showAlert(IslandAlert.Focus(on))
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> if (cfg.showBluetooth) bluetooth(intent, connected = true)
                ACTION_BT_BATTERY -> if (cfg.showBluetooth) bluetooth(intent, connected = false)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun bluetooth(intent: Intent, connected: Boolean) {
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            ?: return
        val address = runCatching { device.address }.getOrNull() ?: return
        if (!connected) {
            val level = intent.getIntExtra(EXTRA_BT_BATTERY, -1)
            if (level < 0) return
            btBattery[address] = level
            // Battery usually arrives just after "connected": refresh that alert in place.
            val current = IslandRepository.currentAlert
            if (current is IslandAlert.Bluetooth && current.address == address) {
                IslandRepository.showAlert(current.copy(battery = level, id = current.id + 1_000_000))
            }
            return
        }
        val name = runCatching { if (android.os.Build.VERSION.SDK_INT >= 30) device.alias ?: device.name else device.name }.getOrNull() ?: "Bluetooth device"
        val audioDevice = runCatching {
            device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
        }.getOrDefault(false)
        IslandRepository.showAlert(IslandAlert.Bluetooth(address, name, audioDevice, btBattery[address]))
    }

    private fun focusOn(): Boolean {
        val f = notifications.currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    fun level(): Int = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

    fun start() {
        if (registered) return
        IslandRepository.setLocked(keyguard.isKeyguardLocked)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(ACTION_BT_BATTERY)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        registered = true
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    private companion object {
        // Sent by the Bluetooth stack on most phones (hidden API constant).
        const val ACTION_BT_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BT_BATTERY = "android.bluetooth.device.extra.BATTERY_LEVEL"
    }
}
