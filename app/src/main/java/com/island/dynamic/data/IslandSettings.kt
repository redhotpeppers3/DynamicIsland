package com.island.dynamic.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.min

@Serializable
enum class IdleStyle { Camera, Pill }

@Serializable
enum class SearchEngine(val label: String, val url: String) {
    Google("Google", "https://www.google.com/search?q="),
    DuckDuckGo("DuckDuckGo", "https://duckduckgo.com/?q="),
    Bing("Bing", "https://www.bing.com/search?q="),
}

@Serializable
data class IslandConfig(
    val enabled: Boolean = true,

    // Camera & position
    val autoAlign: Boolean = true,
    val holeXDp: Float = 0f,          // manual: camera centre, from screen centre
    val holeYDp: Float = 20f,         // manual: camera centre, from top
    val holeSizeDp: Float = 24f,      // manual: camera diameter
    val nudgeXDp: Float = 0f,
    val nudgeYDp: Float = 0f,
    val holePaddingDp: Float = 2f,    // how much the resting circle covers around the lens
    val pillHeightDp: Float = 36f,
    val compactWidthDp: Float = 210f,
    val openWidthDp: Float = 340f,
    val idleStyle: IdleStyle = IdleStyle.Camera,
    val idlePillWidthDp: Float = 112f,

    // Look & motion
    val bounce: Float = 0.5f,
    val speed: Float = 0.5f,
    val notificationSeconds: Float = 4.5f,
    val autoCollapseSeconds: Float = 10f,
    val haptics: Boolean = true,
    val hideInLandscape: Boolean = true,
    val hideForegroundApp: Boolean = true,

    // Live activities
    val showMedia: Boolean = true,
    val showCalls: Boolean = true,
    val showTimers: Boolean = true,
    val showNavigation: Boolean = true,
    val showProgress: Boolean = true,
    val showOtherOngoing: Boolean = false,

    // Alerts
    val showNotifications: Boolean = true,
    val hidePreviewsWhenLocked: Boolean = true,
    val showCharging: Boolean = true,
    val showLowBattery: Boolean = true,
    val showSilent: Boolean = true,
    val showBluetooth: Boolean = true,
    val showFocus: Boolean = true,

    // Lock screen
    val showLockUnlock: Boolean = true,
    val faceIdAnimation: Boolean = true,
    val profileName: String = "",

    // Search
    val searchEnabled: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.Google,
    val searchApps: Boolean = true,
    val searchSettings: Boolean = true,
    val searchWeb: Boolean = true,
    val searchCalculator: Boolean = true,

    // Apps that never appear in the island
    val blockedApps: Set<String> = emptySet(),
)

object IslandSettings {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = MainScope()
    private lateinit var prefs: SharedPreferences
    private lateinit var photoFile: File

    private val _config = MutableStateFlow(IslandConfig())
    val config: StateFlow<IslandConfig> = _config

    private val _photo = MutableStateFlow<Bitmap?>(null)
    /** Optional picture shown after the Face ID animation. */
    val photo: StateFlow<Bitmap?> = _photo

    fun init(context: Context) {
        prefs = context.getSharedPreferences("island", Context.MODE_PRIVATE)
        photoFile = File(context.filesDir, "profile.jpg")
        _config.value = prefs.getString("config", null)
            ?.let { runCatching { json.decodeFromString<IslandConfig>(it) }.getOrNull() }
            ?: IslandConfig()
        scope.launch {
            _photo.value = withContext(Dispatchers.IO) {
                if (photoFile.exists()) BitmapFactory.decodeFile(photoFile.path) else null
            }
        }
    }

    private var saveJob: Job? = null

    fun update(transform: (IslandConfig) -> IslandConfig) {
        val c = transform(_config.value)
        if (c == _config.value) return
        _config.value = c
        // Sliders fire on every pixel: apply instantly, write to disk once they settle.
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(400)
            val text = json.encodeToString(_config.value)
            withContext(Dispatchers.IO) { prefs.edit().putString("config", text).apply() }
        }
    }

    fun setPhoto(context: Context, uri: Uri) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    val full = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                        val scale = 512f / maxOf(info.size.width, info.size.height)
                        if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    val side = min(full.width, full.height)
                    val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
                    photoFile.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    square
                }.getOrNull()
            }
            if (bmp != null) _photo.value = bmp
        }
    }

    fun clearPhoto() {
        _photo.value = null
        scope.launch(Dispatchers.IO) { photoFile.delete() }
    }
}
