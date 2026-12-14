package com.island.dynamic.data

import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Single source of truth for what the island shows. Services write, the overlay reads. */
object IslandRepository {
    private val scope = MainScope()

    private val media = MutableStateFlow<MediaInfo?>(null)
    private val call = MutableStateFlow<CallInfo?>(null)
    private val ongoing = MutableStateFlow<Map<String, OngoingInfo>>(emptyMap())
    private val alert = MutableStateFlow<IslandAlert?>(null)
    private val locked = MutableStateFlow(false)
    private val foreground = MutableStateFlow<String?>(null)
    private var alertJob: Job? = null

    private val activities = combine(media, call, ongoing) { m, c, o ->
        buildList {
            c?.let { add(LiveActivity.Call(it)) }
            m?.let { add(LiveActivity.Media(it)) }
            o.values.forEach { add(LiveActivity.Ongoing(it)) }
        }.sortedWith(compareByDescending<LiveActivity> { it.priority }.thenByDescending { it.since })
    }

    val state: StateFlow<IslandState> = combine(activities, alert, locked, foreground) { a, al, l, f ->
        IslandState(a, al, l, f)
    }.stateIn(scope, SharingStarted.Eagerly, IslandState())

    /** Apps seen recently (notifications, media), used as search suggestions. */
    val recentPackages = MutableStateFlow<List<String>>(emptyList())

    @Volatile
    var mediaControls: MediaControls? = null

    fun setMedia(info: MediaInfo?) {
        media.value = info
        info?.let { noteRecent(it.packageName) }
    }
    fun updateMedia(transform: (MediaInfo) -> MediaInfo?) { media.update { it?.let(transform) } }

    fun setCall(info: CallInfo?) { call.value = info }
    fun clearCall(key: String) { call.update { if (it?.key == key) null else it } }

    fun putOngoing(info: OngoingInfo) { ongoing.update { it + (info.key to info) } }
    fun removeOngoing(key: String) { ongoing.update { if (key in it) it - key else it } }
    fun clearOngoing() { ongoing.value = emptyMap() }

    fun setLocked(value: Boolean) { locked.value = value }
    fun setForeground(pkg: String?) { foreground.value = pkg }

    fun noteRecent(pkg: String) {
        if (pkg.isBlank()) return
        recentPackages.update { (listOf(pkg) + it.filter { p -> p != pkg }).take(8) }
    }

    val currentAlert: IslandAlert? get() = alert.value

    fun showAlert(newAlert: IslandAlert, durationMs: Long = newAlert.durationMs) {
        alert.value = newAlert
        alertJob?.cancel()
        alertJob = scope.launch {
            delay(durationMs)
            alert.update { if (it?.id == newAlert.id) null else it }
        }
    }

    fun dismissAlert() {
        alertJob?.cancel()
        alert.value = null
    }
}
