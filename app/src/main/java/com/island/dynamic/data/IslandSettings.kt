package com.island.dynamic.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class IslandConfig(
    val enabled: Boolean = true,
    /** Resting pill size. iPhone 15 Pro is 126 x 37 pt; 112 x 34 dp suits most Android punch-holes. */
    val widthDp: Float = 112f,
    val heightDp: Float = 34f,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 10f,
    val showMedia: Boolean = true,
    val showNotifications: Boolean = true,
    val showCharging: Boolean = true,
    val showSilent: Boolean = true,
    val haptics: Boolean = true,
    val hideInLandscape: Boolean = true,
)

object IslandSettings {
    private lateinit var prefs: SharedPreferences
    private val _config = MutableStateFlow(IslandConfig())
    val config: StateFlow<IslandConfig> = _config

    fun init(context: Context) {
        prefs = context.getSharedPreferences("island", Context.MODE_PRIVATE)
        val d = IslandConfig()
        _config.value = IslandConfig(
            enabled = prefs.getBoolean("enabled", d.enabled),
            widthDp = prefs.getFloat("widthDp", d.widthDp),
            heightDp = prefs.getFloat("heightDp", d.heightDp),
            offsetXDp = prefs.getFloat("offsetXDp", d.offsetXDp),
            offsetYDp = prefs.getFloat("offsetYDp", d.offsetYDp),
            showMedia = prefs.getBoolean("showMedia", d.showMedia),
            showNotifications = prefs.getBoolean("showNotifications", d.showNotifications),
            showCharging = prefs.getBoolean("showCharging", d.showCharging),
            showSilent = prefs.getBoolean("showSilent", d.showSilent),
            haptics = prefs.getBoolean("haptics", d.haptics),
            hideInLandscape = prefs.getBoolean("hideInLandscape", d.hideInLandscape),
        )
    }

    fun update(transform: (IslandConfig) -> IslandConfig) {
        val c = transform(_config.value)
        _config.value = c
        prefs.edit()
            .putBoolean("enabled", c.enabled)
            .putFloat("widthDp", c.widthDp)
            .putFloat("heightDp", c.heightDp)
            .putFloat("offsetXDp", c.offsetXDp)
            .putFloat("offsetYDp", c.offsetYDp)
            .putBoolean("showMedia", c.showMedia)
            .putBoolean("showNotifications", c.showNotifications)
            .putBoolean("showCharging", c.showCharging)
            .putBoolean("showSilent", c.showSilent)
            .putBoolean("haptics", c.haptics)
            .putBoolean("hideInLandscape", c.hideInLandscape)
            .apply()
    }
}
