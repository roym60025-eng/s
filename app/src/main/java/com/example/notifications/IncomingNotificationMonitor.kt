package com.example.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.calls.CallRingtoneController
import com.example.data.local.PreferencesDataStore
import com.example.data.repository.AuthAndUserRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.GroupRepository
import com.example.domain.model.CallSession
import com.example.domain.model.CallStatus
import com.example.domain.model.CallType
import com.example.domain.model.UserPrivateSettings
import com.example.domain.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class NotificationNavTarget(
    val type: String,
    val targetId: String,
    val autoAcceptCall: Boolean = false
)

class IncomingNotificationMonitor(
    private val appContext: Context,
    private val authRepository: AuthAndUserRepository,
    private val chatRepository: ChatRepository,
    private val groupRepository: GroupRepository,
    private val callRepository: CallRepository,
    private val preferencesDataStore: PreferencesDataStore,
    private val callRingtoneController: CallRingtoneController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var monitorJob: Job? = null
    private var observedUid: String? = null

    @Volatile
    private var isAppInForeground: Boolean = false

    @Volatile
    private var activeChatId: String? = null

    @Volatile
    private var activeGroupId: String? = null

    private val _pendingNavTarget = MutableStateFlow<NotificationNavTarget?>(null)
    val pendingNavTarget: StateFlow<NotificationNavTarget?> = _pendingNavTarget.asStateFlow()

    fun setAppForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
    }

    fun setActiveChat(chatId: String?) {
        activeChatId = chatId
    }

    fun setActiveGroup(groupId: String?) {
        activeGroupId = groupId
    }

    fun onNotificationIntent(intent: Intent?) {
        val type = intent?.getStringExtra(ManojSonaliMessagingService.EXTRA_NAV_TYPE) ?: return
        val targetId = intent.getStringExtra(ManojSonaliMessagingService.EXTRA_NAV_ID) ?: return
        val autoAccept = intent.getBooleanExtra(ManojSonaliMessagingService.EXTRA_AUTO_ACCEPT_CALL, false)
        _pendingNavTarget.value = NotificationNavTarget(type, targetId, autoAccept)
        intent.removeExtra(ManojSonaliMessagingService.EXTRA_NAV_TYPE)
        intent.removeExtra(ManojSonaliMessagingService.EXTRA_NAV_ID)
        intent.removeExtra(ManojSonaliMessagingService.EXTRA_AUTO_ACCEPT_CALL)
    }

    fun consumePendingNavTarget() {
        _pendingNavTarget.value = null
    }

    fun start(uid: String) {
        if (observedUid == uid && monitorJob?.isActive == true) return
        stop()
        observedUid = uid

        monitorJob = scope.launch {
            val usersFlow = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
            val contactsFlow = MutableStateFlow<Map<String, String>>(emptyMap())
            val settingsFlow = MutableStateFlow<UserPrivateSettings?>(null)

            launch {
                authRepository.observeDiscoverableUsers()
                    .catch { emit(emptyList()) }
                    .collectLatest { list ->
                        usersFlow.value = list.associateBy { it.uid }
                    }
            }

            launch {
                authRepository.observeSavedContacts()
                    .catch { emit(emptyList()) }
                    .collectLatest { list ->
                        contactsFlow.value = list.associate { it.contactUid to it.displayName }
                    }
            }

            launch {
                authRepository.observePrivateSettings(uid)
                    .catch { emit(null) }
                    .collectLatest { settings ->
                        settingsFlow.value = settings
                    }
            }

            var baselineMs = preferencesDataStore.getLastNotifiedMessageMs()
            if (baselineMs == 0L) {
                baselineMs = System.currentTimeMillis()
                preferencesDataStore.updateLastNotifiedMessageMs(baselineMs)
            }

            // 1. Direct Chats Listener
            launch {
                var initialized = false
                val seenChatMessageTime = mutableMapOf<String, Long>()
                val seenChatUnread = mutableMapOf<String, Int>()
                val deliveredSyncedTime = mutableMapOf<String, Long>()
                val deliveredSyncedUnread = mutableMapOf<String, Int>()

                fun maybeAcknowledgeDelivery(roomId: String, msgTimeMs: Long, unreadCount: Int, isViewingThisChat: Boolean, senderId: String?) {
                    if (isViewingThisChat || unreadCount <= 0 || senderId == uid) return
                    val lastTime = deliveredSyncedTime[roomId] ?: -1L
                    val lastUnread = deliveredSyncedUnread[roomId] ?: -1
                    if (msgTimeMs > lastTime || unreadCount != lastUnread) {
                        deliveredSyncedTime[roomId] = msgTimeMs
                        deliveredSyncedUnread[roomId] = unreadCount
                        launch {
                            chatRepository.markChatDelivered(roomId)
                        }
                    }
                }

                combine(
                    chatRepository.observeMyChats().catch { emit(emptyList()) },
                    usersFlow,
                    contactsFlow,
                    settingsFlow
                ) { chats, usersMap, contactNames, settings ->
                    ChatNotificationSnapshot(chats, usersMap, contactNames, settings)
                }.collectLatest { snap ->
                    val settings = snap.settings
                    val blocked = settings?.blockedUserIds.orEmpty().toSet()
                    val allowMessageNotifications = settings?.notifyMessages ?: true

                    if (!initialized) {
                        snap.chats.forEach { room ->
                            val msgTimeMs = room.lastMessageTime?.toDate()?.time ?: 0L
                            val unreadCount = room.unreadFor(uid)
                            seenChatMessageTime[room.id] = msgTimeMs
                            seenChatUnread[room.id] = unreadCount

                            val peerId = room.peerId(uid)
                            val isViewingThisChat = isAppInForeground && activeChatId == room.id
                            maybeAcknowledgeDelivery(room.id, msgTimeMs, unreadCount, isViewingThisChat, room.lastMessageSenderId)
                            if (unreadCount > 0 &&
                                room.lastMessage.isNotBlank() &&
                                room.lastMessageSenderId != null &&
                                room.lastMessageSenderId != uid &&
                                msgTimeMs > baselineMs &&
                                allowMessageNotifications &&
                                !isViewingThisChat &&
                                uid !in room.mutedBy &&
                                peerId !in blocked
                            ) {
                                val senderName = snap.contactNames[peerId]
                                    ?: snap.usersMap[peerId]?.displayName
                                    ?: "New message"
                                val senderPhoto = snap.usersMap[peerId]?.photoUrl
                                ManojSonaliMessagingService.showNotificationAsync(
                                    context = appContext,
                                    type = "message",
                                    title = senderName,
                                    body = room.lastMessage,
                                    targetId = room.id,
                                    senderPhotoUrl = senderPhoto,
                                    senderName = senderName
                                )
                                preferencesDataStore.updateLastNotifiedMessageMs(msgTimeMs)
                            }
                        }
                        initialized = true
                        return@collectLatest
                    }

                    snap.chats.forEach { room ->
                        val msgTimeMs = room.lastMessageTime?.toDate()?.time ?: 0L
                        val unreadCount = room.unreadFor(uid)
                        val prevTime = seenChatMessageTime[room.id] ?: 0L
                        val prevUnread = seenChatUnread[room.id] ?: 0

                        seenChatMessageTime[room.id] = maxOf(prevTime, msgTimeMs)
                        seenChatUnread[room.id] = unreadCount

                        val peerId = room.peerId(uid)
                        val isNewIncoming = room.lastMessage.isNotBlank() &&
                            room.lastMessageSenderId != null &&
                            room.lastMessageSenderId != uid &&
                            (msgTimeMs > prevTime || unreadCount > prevUnread)

                        val isViewingThisChat = isAppInForeground && activeChatId == room.id
                        val isMuted = uid in room.mutedBy
                        val isBlocked = peerId in blocked

                        maybeAcknowledgeDelivery(room.id, msgTimeMs, unreadCount, isViewingThisChat, room.lastMessageSenderId)

                        if (isNewIncoming && allowMessageNotifications && !isViewingThisChat && !isMuted && !isBlocked) {
                            val senderName = snap.contactNames[peerId]
                                ?: snap.usersMap[peerId]?.displayName
                                ?: "New message"
                            val senderPhoto = snap.usersMap[peerId]?.photoUrl
                            ManojSonaliMessagingService.showNotificationAsync(
                                context = appContext,
                                type = "message",
                                title = senderName,
                                body = room.lastMessage,
                                targetId = room.id,
                                senderPhotoUrl = senderPhoto,
                                senderName = senderName
                            )
                            if (msgTimeMs > 0L) {
                                preferencesDataStore.updateLastNotifiedMessageMs(msgTimeMs)
                            }
                        }
                    }
                }
            }

            // 2. Group Chats Listener
            launch {
                var initialized = false
                val seenGroupTime = mutableMapOf<String, Long>()

                combine(
                    groupRepository.observeMyGroups().catch { emit(emptyList()) },
                    usersFlow,
                    settingsFlow
                ) { groups, usersMap, settings ->
                    Triple(groups, usersMap, settings)
                }.collectLatest { (groups, usersMap, settings) ->
                    val myDisplayName = usersMap[uid]?.displayName
                    val allowGroupNotifications = settings?.notifyGroups ?: true

                    if (!initialized) {
                        groups.forEach { group ->
                            val msgTimeMs = group.lastMessageTime?.toDate()?.time ?: 0L
                            seenGroupTime[group.id] = msgTimeMs
                            val isViewingThisGroup = isAppInForeground && activeGroupId == group.id
                            if (group.lastMessage.isNotBlank() &&
                                msgTimeMs > baselineMs &&
                                group.lastMessageSenderName != null &&
                                group.lastMessageSenderName != myDisplayName &&
                                allowGroupNotifications &&
                                !isViewingThisGroup &&
                                uid !in group.mutedBy
                            ) {
                                val senderPhoto = usersMap.values
                                    .firstOrNull { it.displayName == group.lastMessageSenderName }
                                    ?.photoUrl
                                    ?: group.imageUrl
                                ManojSonaliMessagingService.showNotificationAsync(
                                    context = appContext,
                                    type = "group",
                                    title = group.name,
                                    body = group.lastMessage,
                                    targetId = group.id,
                                    senderPhotoUrl = senderPhoto,
                                    senderName = group.lastMessageSenderName
                                )
                                preferencesDataStore.updateLastNotifiedMessageMs(msgTimeMs)
                            }
                        }
                        initialized = true
                        return@collectLatest
                    }

                    groups.forEach { group ->
                        val msgTimeMs = group.lastMessageTime?.toDate()?.time ?: 0L
                        val prevTime = seenGroupTime[group.id] ?: 0L
                        seenGroupTime[group.id] = maxOf(prevTime, msgTimeMs)

                        val isNew = group.lastMessage.isNotBlank() &&
                            msgTimeMs > prevTime &&
                            group.lastMessageSenderName != null &&
                            group.lastMessageSenderName != myDisplayName

                        val isViewingThisGroup = isAppInForeground && activeGroupId == group.id
                        val isMuted = uid in group.mutedBy

                        if (isNew && allowGroupNotifications && !isViewingThisGroup && !isMuted) {
                            val senderPhoto = usersMap.values
                                .firstOrNull { it.displayName == group.lastMessageSenderName }
                                ?.photoUrl
                                ?: group.imageUrl
                            ManojSonaliMessagingService.showNotificationAsync(
                                context = appContext,
                                type = "group",
                                title = group.name,
                                body = group.lastMessage,
                                targetId = group.id,
                                senderPhotoUrl = senderPhoto,
                                senderName = group.lastMessageSenderName
                            )
                            if (msgTimeMs > 0L) {
                                preferencesDataStore.updateLastNotifiedMessageMs(msgTimeMs)
                            }
                        }
                    }
                }
            }

            // 3. Incoming Call Listener (ringtone + background notification + auto-cancel on end)
            launch {
                var initialized = false
                val seenCallIds = mutableSetOf<String>()
                val activeRingingCallIds = mutableSetOf<String>()

                fun isIncomingRingingForMe(call: CallSession, blocked: Set<String>): Boolean {
                    if (call.callerId in blocked) return false
                    if (call.groupCall) {
                        val isLive = call.statusEnum == CallStatus.RINGING || call.statusEnum == CallStatus.ACCEPTED
                        val notJoinedYet = uid !in call.activeParticipantIds
                        return isLive && uid in call.participantIds && call.callerId != uid && notJoinedYet
                    }
                    return call.receiverId == uid && call.statusEnum == CallStatus.RINGING
                }

                suspend fun triggerIncomingAlert(call: CallSession, usersMap: Map<String, UserProfile>) {
                    activeRingingCallIds.add(call.id)
                    val canNotify = NotificationManagerCompat.from(appContext).areNotificationsEnabled() &&
                        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(
                                appContext,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED)

                    if (isAppInForeground) {
                        callRingtoneController.startRinging(call.id)
                        return
                    }

                    if (!canNotify) {
                        callRingtoneController.startRinging(call.id)
                        return
                    }

                    val isVideo = call.typeEnum == CallType.VIDEO
                    val kind = if (isVideo) "video" else "voice"
                    val callerName = call.callerName ?: usersMap[call.callerId]?.displayName ?: "Caller"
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
                    val callerPhoto = call.callerPhotoUrl ?: usersMap[call.callerId]?.photoUrl
                    ManojSonaliMessagingService.showNotificationAsync(
                        context = appContext,
                        type = "call",
                        title = title,
                        body = body,
                        targetId = call.id,
                        senderPhotoUrl = callerPhoto,
                        senderName = callerName,
                        isVideoCall = isVideo,
                        silent = false
                    )
                }

                combine(
                    callRepository.observeCallHistory().catch { emit(emptyList()) },
                    usersFlow,
                    settingsFlow
                ) { calls, usersMap, settings ->
                    Triple(calls, usersMap, settings)
                }.collectLatest { (calls, usersMap, settings) ->
                    val allowCalls = settings?.notifyCalls ?: true
                    val blocked = settings?.blockedUserIds.orEmpty().toSet()

                    // Stop ringing & cancel call notifications for calls that are no longer ringing for me
                    val stillRingingIds = calls
                        .filter { isIncomingRingingForMe(it, blocked) }
                        .mapTo(mutableSetOf()) { it.id }
                    val endedOrAnswered = activeRingingCallIds - stillRingingIds
                    endedOrAnswered.forEach { oldId ->
                        activeRingingCallIds.remove(oldId)
                        callRingtoneController.stopRinging(oldId)
                        ManojSonaliMessagingService.cancelCallNotification(appContext, oldId)
                    }

                    if (!initialized) {
                        val recentCutoff = System.currentTimeMillis() - 90_000L
                        calls.forEach { call ->
                            seenCallIds.add(call.id)
                            val startedMs = call.startedAt?.toDate()?.time
                                ?: if (call.statusEnum == CallStatus.RINGING) System.currentTimeMillis() else 0L
                            if (allowCalls && startedMs >= recentCutoff && isIncomingRingingForMe(call, blocked)) {
                                triggerIncomingAlert(call, usersMap)
                            }
                        }
                        initialized = true
                        return@collectLatest
                    }

                    calls.forEach { call ->
                        if (call.id !in seenCallIds) {
                            seenCallIds.add(call.id)
                            if (allowCalls && isIncomingRingingForMe(call, blocked)) {
                                triggerIncomingAlert(call, usersMap)
                            }
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
        observedUid = null
        callRingtoneController.stopRinging()
    }

    private data class ChatNotificationSnapshot(
        val chats: List<com.example.domain.model.ChatRoom>,
        val usersMap: Map<String, UserProfile>,
        val contactNames: Map<String, String>,
        val settings: UserPrivateSettings?
    )
}
