package com.island.dynamic.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.IslandSettings
import com.island.dynamic.overlay.IslandOverlay
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Hosts the island window. Accessibility overlays are drawn above the status bar and inside
 * the display cutout, which is what makes the island sit around the camera like on iPhone.
 * It does not read any screen content (canRetrieveWindowContent=false).
 */
class IslandAccessibilityService : AccessibilityService() {
    private val scope = MainScope()
    private var overlay: IslandOverlay? = null
    private var events: SystemEventsMonitor? = null
    private var watchJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        events = SystemEventsMonitor(this).also { it.start() }
        watchJob?.cancel()
        watchJob = scope.launch {
            IslandSettings.config.map { it.enabled }.distinctUntilChanged().collect { enabled ->
                if (enabled) {
                    if (overlay == null) overlay = IslandOverlay(this@IslandAccessibilityService).also { it.show() }
                } else {
                    overlay?.hide(); overlay = null
                }
            }
        }
    }

    /** Tracks the full-screen app in front, so its own live activity can step aside (like iOS). */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !event.isFullScreen) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui") return
        IslandRepository.setForeground(if (pkg == packageName) null else pkg)
    }
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        tearDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        tearDown()
        scope.cancel()
        super.onDestroy()
    }

    private fun tearDown() {
        watchJob?.cancel(); watchJob = null
        overlay?.hide(); overlay = null
        events?.stop(); events = null
    }
}
