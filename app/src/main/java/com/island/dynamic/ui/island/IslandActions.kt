package com.island.dynamic.ui.island

import android.content.Context
import com.island.dynamic.data.CallInfo
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.util.Intents

/** What happens when the island (or one of its buttons) is tapped. */
class IslandActions(private val context: Context) {
    val media get() = IslandRepository.mediaControls

    fun openMedia() { IslandRepository.mediaControls?.open() }

    fun openCall(call: CallInfo) {
        if (call.demo) return
        if (!Intents.send(context, call.contentIntent)) Intents.launchApp(context, call.packageName)
    }

    fun answer(call: CallInfo) {
        if (call.demo || !Intents.send(context, call.answer)) {
            IslandRepository.setCall(call.copy(incoming = false, startedAt = System.currentTimeMillis()))
        }
    }

    fun decline(call: CallInfo) {
        if (!call.demo) Intents.send(context, call.decline)
        IslandRepository.clearCall(call.key)
    }

    fun hangUp(call: CallInfo) {
        if (!call.demo) Intents.send(context, call.hangUp)
        IslandRepository.clearCall(call.key)
    }

    fun openNotification(alert: IslandAlert.Notification) {
        if (alert.packageName != context.packageName &&
            !Intents.send(context, alert.contentIntent)
        ) Intents.launchApp(context, alert.packageName)
        IslandRepository.dismissAlert()
    }

    fun dismissAlert() = IslandRepository.dismissAlert()
}
