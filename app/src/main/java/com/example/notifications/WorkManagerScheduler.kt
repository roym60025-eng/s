package com.example.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ManojSonaliApp
import com.example.domain.model.CallSession
import com.example.domain.model.CallStatus
import com.example.domain.model.CallType
import com.example.domain.model.ChatRoom
import com.example.domain.model.GroupChat
import com.example.domain.model.UserPrivateSettings
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

class IncomingMessageSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ManojSonaliApp ?: return Result.success()
        val container = app.container
        val uid = container.auth.currentUser?.uid ?: return Result.success()
        BackgroundNotificationService.start(applicationContext)

        return try {
            val settingsSnap = container.firestore
                .collection("users").document(uid)
                .collection("private").document("settings")
                .get()
                .await()
            val settings = settingsSnap.toObject(UserPrivateSettings::class.java)
            val allowMessages = settings?.notifyMessages ?: true
            val allowGroups = settings?.notifyGroups ?: true
            val allowCalls = settings?.notifyCalls ?: true
            val blocked = settings?.blockedUserIds.orEmpty().toSet()

            var lastNotifiedMs = container.preferencesDataStore.getLastNotifiedMessageMs()
            if (lastNotifiedMs == 0L) {
                lastNotifiedMs = System.currentTimeMillis()
                container.preferencesDataStore.updateLastNotifiedMessageMs(lastNotifiedMs)
            }
            var newestMs = lastNotifiedMs

            val chatSnaps = container.firestore
                .collection("chats")
                .whereArrayContains("participantIds", uid)
                .get()
                .await()
            val rooms = chatSnaps.toObjects(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            rooms.forEach { room ->
                val msgTimeMs = room.lastMessageTime?.toDate()?.time ?: 0L
                val unread = room.unreadFor(uid)
                val peerId = room.peerId(uid)
                if (unread > 0 && room.lastMessageSenderId != uid) {
                    container.chatRepository.markChatDelivered(room.id)
                }
                if (allowMessages &&
                    unread > 0 &&
                    room.lastMessage.isNotBlank() &&
                    room.lastMessageSenderId != uid &&
                    uid !in room.mutedBy &&
                    peerId !in blocked &&
                    msgTimeMs > lastNotifiedMs
                ) {
                    val peerProfile = container.authAndUserRepository.getUserProfileOnce(peerId)
                    val senderName = peerProfile?.displayName
                        ?.takeIf { it.isNotBlank() }
                        ?: "New message"
                    ManojSonaliMessagingService.showNotificationAsync(
                        context = applicationContext,
                        type = "message",
                        title = senderName,
                        body = room.lastMessage,
                        targetId = room.id,
                        senderPhotoUrl = peerProfile?.photoUrl,
                        senderName = senderName
                    )
                    if (msgTimeMs > newestMs) {
                        newestMs = msgTimeMs
                    }
                }
            }

            if (allowGroups) {
                val myName = container.authAndUserRepository.getUserProfileOnce(uid)?.displayName
                val groupSnaps = container.firestore
                    .collection("groups")
                    .whereArrayContains("memberIds", uid)
                    .get()
                    .await()
                val groups = groupSnaps.toObjects(GroupChat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                groups.forEach { group ->
                    val msgTimeMs = group.lastMessageTime?.toDate()?.time ?: 0L
                    if (group.lastMessage.isNotBlank() &&
                        group.lastMessageSenderName != null &&
                        group.lastMessageSenderName != myName &&
                        uid !in group.mutedBy &&
                        msgTimeMs > lastNotifiedMs
                    ) {
                        ManojSonaliMessagingService.showNotificationAsync(
                            context = applicationContext,
                            type = "group",
                            title = group.name,
                            body = group.lastMessage,
                            targetId = group.id,
                            senderPhotoUrl = group.imageUrl,
                            senderName = group.lastMessageSenderName
                        )
                        if (msgTimeMs > newestMs) {
                            newestMs = msgTimeMs
                        }
                    }
                }
            }

            if (allowCalls) {
                val cutoff = System.currentTimeMillis() - 90_000L
                val callSnaps = container.firestore
                    .collection("calls")
                    .whereArrayContains("participantIds", uid)
                    .get()
                    .await()
                val calls = callSnaps.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                calls.forEach { call ->
                    val startedMs = call.startedAt?.toDate()?.time
                        ?: if (call.statusEnum == CallStatus.RINGING) System.currentTimeMillis() else 0L
                    val isIncomingOneToOne = !call.groupCall &&
                        call.receiverId == uid &&
                        call.statusEnum == CallStatus.RINGING
                    val isIncomingGroup = call.groupCall &&
                        call.callerId != uid &&
                        uid !in call.activeParticipantIds &&
                        (call.statusEnum == CallStatus.RINGING || call.statusEnum == CallStatus.ACCEPTED)
                    if ((isIncomingOneToOne || isIncomingGroup) &&
                        call.callerId !in blocked &&
                        startedMs >= cutoff
                    ) {
                        val isVideo = call.typeEnum == CallType.VIDEO
                        val kind = if (isVideo) "video" else "voice"
                        val callerName = call.callerName ?: "Caller"
                        val title = if (call.groupCall) {
                            "${call.groupName ?: "Group"} · $callerName"
                        } else {
                            callerName
                        }
                        val body = if (call.groupCall) {
                            "Incoming group $kind call"
                        } else {
                            "Incoming $kind call"
                        }
                        ManojSonaliMessagingService.showNotificationAsync(
                            context = applicationContext,
                            type = "call",
                            title = title,
                            body = body,
                            targetId = call.id,
                            senderPhotoUrl = call.callerPhotoUrl,
                            senderName = callerName,
                            isVideoCall = isVideo,
                            silent = false
                        )
                    }
                }
            }

            if (newestMs > lastNotifiedMs) {
                container.preferencesDataStore.updateLastNotifiedMessageMs(newestMs)
            }
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }

    companion object {
        private const val WORK_NAME = "manoj_sonali_incoming_message_sync"
        private const val EXPEDITED_WORK_NAME = "manoj_sonali_incoming_message_expedited"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<IncomingMessageSyncWorker>(
                15, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun scheduleExpeditedCheck(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<IncomingMessageSyncWorker>()
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                EXPEDITED_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
