package com.island.dynamic.ui.island

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Interaction state of the island, shared by the overlay, services and the settings screen. */
object IslandUi {
    var expanded by mutableStateOf(false)
    var searchOpen by mutableStateOf(false)
    /** Text typed into search; the island grows into a results list once it's non-blank. */
    var searchQuery by mutableStateOf("")
    /** Activity the user brought to the front (tapping the bubble / swiping); null = by priority. */
    var pinnedKey by mutableStateOf<String?>(null)

    fun collapse() {
        expanded = false
        searchOpen = false
        searchQuery = ""
    }

    fun openSearch() {
        expanded = false
        searchQuery = ""
        searchOpen = true
    }
}
