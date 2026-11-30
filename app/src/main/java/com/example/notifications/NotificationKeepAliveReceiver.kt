package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.ManojSonaliApp

class NotificationKeepAliveReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? ManojSonaliApp ?: return
        val uid = app.container.auth.currentUser?.uid ?: return

        ManojSonaliMessagingService.createChannels(context)
        IncomingMessageSyncWorker.schedule(context)
        IncomingMessageSyncWorker.scheduleExpeditedCheck(context)
        app.container.notificationMonitor.start(uid)
        BackgroundNotificationService.start(context)
    }

    companion object {
        const val ACTION_RESTART_LISTENER = "com.example.notifications.ACTION_RESTART_LISTENER"
    }
}
