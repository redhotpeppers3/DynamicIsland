package com.island.dynamic.ui.island

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.island.dynamic.data.AppIndex
import com.island.dynamic.data.CallInfo
import com.island.dynamic.data.IslandAlert
import com.island.dynamic.data.IslandRepository
import com.island.dynamic.data.LiveActivity
import com.island.dynamic.data.NotificationAction
import com.island.dynamic.util.Intents

/** What happens when the island (or one of its buttons) is tapped. */
class IslandActions(private val context: Context) {
    val media get() = IslandRepository.mediaControls

    fun open(activity: LiveActivity) {
        when (activity) {
            is LiveActivity.Media -> openMedia()
            is LiveActivity.Call -> openCall(activity.info)
            is LiveActivity.Ongoing -> if (!Intents.send(context, activity.info.contentIntent)) {
                Intents.launchApp(context, activity.info.packageName)
            }
        }
    }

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

    fun action(action: NotificationAction) { Intents.send(context, action.intent) }

    fun openNotification(alert: IslandAlert.Notification) {
        if (alert.packageName != context.packageName &&
            !Intents.send(context, alert.contentIntent)
        ) Intents.launchApp(context, alert.packageName)
        IslandRepository.dismissAlert()
    }

    fun dismissAlert() = IslandRepository.dismissAlert()

    // ---- search ----
    fun closeSearch() = IslandUi.collapse()

    /** Mic in the search bar: the phone's voice assistant / voice search. */
    fun voiceSearch() {
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess || runCatching {
            context.startActivity(
                Intent(android.speech.RecognizerIntent.ACTION_WEB_SEARCH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        if (ok) IslandUi.collapse()
    }

    fun run(result: SearchResult) {
        when (result) {
            is SearchResult.App -> AppIndex.launch(context, result.app)
            is SearchResult.Setting -> start(result.intent)
            is SearchResult.Web -> start(Intent(Intent.ACTION_VIEW, Uri.parse(result.url)))
            is SearchResult.Calc -> context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Result", result.result))
        }
        IslandUi.collapse()
    }

    private fun start(intent: Intent) {
        runCatching { context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
