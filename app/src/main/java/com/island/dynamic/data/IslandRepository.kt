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
    private val alert = MutableStateFlow<IslandAlert?>(null)
    private var alertJob: Job? = null

    val state: StateFlow<IslandState> = combine(media, call, alert) { m, c, a -> IslandState(m, c, a) }
        .stateIn(scope, SharingStarted.Eagerly, IslandState())

    @Volatile
    var mediaControls: MediaControls? = null

    fun setMedia(info: MediaInfo?) { media.value = info }
    fun updateMedia(transform: (MediaInfo) -> MediaInfo?) { media.update { it?.let(transform) } }

    fun setCall(info: CallInfo?) { call.value = info }
    fun clearCall(key: String) { call.update { if (it?.key == key) null else it } }

    fun showAlert(newAlert: IslandAlert) {
        alert.value = newAlert
        alertJob?.cancel()
        alertJob = scope.launch {
            delay(newAlert.durationMs)
            alert.update { if (it?.id == newAlert.id) null else it }
        }
    }

    fun dismissAlert() {
        alertJob?.cancel()
        alert.value = null
    }
}
