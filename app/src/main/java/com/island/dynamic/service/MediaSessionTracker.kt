package com.island.dynamic.service

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.MediaControls
import com.island.dynamic.data.MediaInfo
import com.island.dynamic.util.AccentColor
import com.island.dynamic.util.Intents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Follows every active MediaSession (Spotify, YouTube Music, podcasts…) and publishes the
 * one that is playing. Like iOS, a paused session lingers for a while and then leaves the island.
 * Needs notification-listener access, which is what grants getActiveSessions().
 */
class MediaSessionTracker(private val context: Context) : MediaControls {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, NotificationService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = MainScope()

    private var controllers: List<MediaController> = emptyList()
    private var active: MediaController? = null
    private var lastArt: Bitmap? = null
    private var lastAccent: Int = AccentColor.DEFAULT
    private var lastPublished: MediaInfo? = null

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onSessionDestroyed() = refresh()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        setControllers(list.orEmpty())
    }

    private val hidePaused = Runnable {
        if (active?.playbackState?.let(::isPlaying) != true) {
            active = null
            lastPublished = null
            IslandRepository.setMedia(null)
        }
    }

    fun start() {
        try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            setControllers(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            // Notification access not granted (yet).
        }
    }

    fun stop() {
        runCatching { manager.removeOnActiveSessionsChangedListener(sessionsListener) }
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers = emptyList()
        active = null
        handler.removeCallbacks(hidePaused)
        IslandRepository.setMedia(null)
        if (IslandRepository.mediaControls === this) IslandRepository.mediaControls = null
        scope.cancel()
    }

    private fun setControllers(list: List<MediaController>) {
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers = list
        list.forEach { it.registerCallback(callback, handler) }
        refresh()
    }

    private fun refresh() {
        val playing = controllers.firstOrNull { it.playbackState?.let(::isPlaying) == true }
        val chosen = playing ?: active?.let { a -> controllers.firstOrNull { it.sessionToken == a.sessionToken } }
        active = chosen
        handler.removeCallbacks(hidePaused)
        if (chosen?.metadata == null) {
            lastPublished = null
            IslandRepository.setMedia(null)
            return
        }
        if (chosen.playbackState?.let(::isPlaying) != true) handler.postDelayed(hidePaused, PAUSED_TIMEOUT_MS)
        publish(chosen)
    }

    private fun publish(c: MediaController) {
        val md = c.metadata
        val ps = c.playbackState
        val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: appLabel(c.packageName)

        if (art == null) { lastArt = null; lastAccent = AccentColor.DEFAULT }
        val needsAccent = art != null && art !== lastArt
        if (needsAccent) lastArt = art

        IslandRepository.mediaControls = this
        val info = MediaInfo(
                packageName = c.packageName,
                title = title,
                artist = artist,
                art = art,
                accent = lastAccent,
                isPlaying = ps?.let(::isPlaying) == true,
                durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
                positionMs = ps?.position ?: 0L,
                positionUpdatedAt = ps?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
                speed = ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            )
        // Many players re-send their position every second; skip updates the island would
        // draw identically (same track, state, and a position where we already expected it).
        val prev = lastPublished
        val same = prev != null &&
            prev.copy(positionMs = info.positionMs, positionUpdatedAt = info.positionUpdatedAt, accent = info.accent) == info &&
            abs(prev.currentPosition() - info.currentPosition()) < 1_500
        if (!same) {
            lastPublished = info
            IslandRepository.setMedia(info)
        }

        if (needsAccent && art != null) {
            scope.launch {
                val color = withContext(Dispatchers.Default) { AccentColor.from(art) }
                if (lastArt === art) lastAccent = color
                lastPublished = lastPublished?.let { if (it.art === art) it.copy(accent = color) else it }
                IslandRepository.updateMedia { if (it.art === art) it.copy(accent = color) else it }
            }
        }
    }

    private fun appLabel(pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { "" }

    private fun isPlaying(s: PlaybackState): Boolean =
        s.state == PlaybackState.STATE_PLAYING || s.state == PlaybackState.STATE_BUFFERING

    // ---- MediaControls ----
    override fun playPause() {
        val c = active ?: return
        if (c.playbackState?.let(::isPlaying) == true) c.transportControls.pause() else c.transportControls.play()
    }
    override fun next() { active?.transportControls?.skipToNext() }
    override fun previous() { active?.transportControls?.skipToPrevious() }
    override fun seekTo(positionMs: Long) { active?.transportControls?.seekTo(positionMs) }
    override fun open() {
        val c = active ?: return
        if (!Intents.send(context, c.sessionActivity)) Intents.launchApp(context, c.packageName)
    }

    private companion object {
        const val PAUSED_TIMEOUT_MS = 60_000L
    }
}
