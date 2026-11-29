package com.example.groups

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.remote.MediaUploadProgress
import com.example.data.remote.StorageMediaRepository
import com.example.data.repository.AuthAndUserRepository
import com.example.data.repository.GroupRepository
import com.example.domain.model.GroupChat
import com.example.domain.model.GroupMessage
import com.example.domain.model.MessageType
import com.example.domain.model.UiState
import com.example.domain.model.UserPrivateSettings
import com.example.domain.model.UserProfile
import com.example.messaging.DeliveryStatusPolicy
import com.example.messaging.TypingIndicatorController
import com.example.security.unwrapFirestoreError
import com.example.utils.VoicePlaybackState
import com.example.utils.VoiceRecorderPlayer
import com.example.utils.VoiceRecordingState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class GroupsViewModel(
    val currentUserId: String,
    private val authRepository: AuthAndUserRepository,
    private val groupRepository: GroupRepository,
    private val storageRepository: StorageMediaRepository,
    private val voiceRecorderPlayer: VoiceRecorderPlayer
) : ViewModel() {

    val voiceRecordingState: StateFlow<VoiceRecordingState> = voiceRecorderPlayer.recordingState
    val voicePlaybackState: StateFlow<VoicePlaybackState> = voiceRecorderPlayer.playbackState

    val allUsers: StateFlow<Map<String, UserProfile>> = authRepository.observeDiscoverableUsers()
        .map { list -> list.associateBy { it.uid } }
        .catch { unwrapFirestoreError(it); emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val currentUser: StateFlow<UserProfile?> = authRepository.observeUserProfile(currentUserId)
        .catch { unwrapFirestoreError(it); emit(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val privateSettings: StateFlow<UserPrivateSettings?> = authRepository.observePrivateSettings(currentUserId)
        .catch { unwrapFirestoreError(it); emit(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _uploadProgress = MutableStateFlow<Float?>(null)
    val uploadProgress: StateFlow<Float?> = _uploadProgress.asStateFlow()

    private val _uploadingPreviewUri = MutableStateFlow<Uri?>(null)
    val uploadingPreviewUri: StateFlow<Uri?> = _uploadingPreviewUri.asStateFlow()

    private val _uploadedGroupPhotoUrl = MutableStateFlow<String?>(null)
    val uploadedGroupPhotoUrl: StateFlow<String?> = _uploadedGroupPhotoUrl.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _replyingTo = MutableStateFlow<GroupMessage?>(null)
    val replyingTo: StateFlow<GroupMessage?> = _replyingTo.asStateFlow()

    fun startReply(message: GroupMessage) {
        _replyingTo.value = message
    }

    fun cancelReply() {
        _replyingTo.value = null
    }

    private val typingControllers = mutableMapOf<String, TypingIndicatorController>()

    private fun typingControllerFor(groupId: String): TypingIndicatorController =
        typingControllers.getOrPut(groupId) {
            TypingIndicatorController(
                scope = viewModelScope,
                onSetTyping = { isTyping ->
                    authRepository.setTypingStatus(isTyping = isTyping, chatId = groupId)
                }
            )
        }

    fun onGroupComposerChanged(groupId: String, text: String) {
        typingControllerFor(groupId).onComposerTextChanged(text)
    }

    fun clearGroupTyping(groupId: String, detached: Boolean = false) {
        typingControllers[groupId]?.clearTyping(detached = detached)
    }

    fun observeGroup(groupId: String): StateFlow<GroupChat?> = groupRepository.observeGroup(groupId)
        .catch { unwrapFirestoreError(it); emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    fun observeTypingMembers(groupId: String): StateFlow<List<UserProfile>> =
        groupRepository.observeGroup(groupId)
            .map { group -> group?.memberIds?.filter { it != currentUserId }.orEmpty().take(20) }
            .distinctUntilChanged()
            .flatMapLatest { peerIds ->
                if (peerIds.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(
                        peerIds.map { peerUid ->
                            authRepository.observeUserProfile(peerUid)
                                .catch { emit(null) }
                        }
                    ) { profiles ->
                        profiles.filterNotNull().filter { profile ->
                            profile.typing && (profile.typingChatId == null || profile.typingChatId == groupId)
                        }
                    }
                }
            }
            .distinctUntilChangedBy { list ->
                list.map { it.uid to (it.updatedAt?.toDate()?.time ?: 0L) }
            }
            .transformLatest { activeTypers ->
                emit(activeTypers)
                if (activeTypers.isNotEmpty()) {
                    delay(TypingIndicatorController.DEFAULT_STALE_PEER_TIMEOUT_MS)
                    emit(emptyList())
                }
            }
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun observeGroupMessages(groupId: String): StateFlow<UiState<List<GroupMessage>>> =
        groupRepository.observeGroupMessages(groupId)
            .map<List<GroupMessage>, UiState<List<GroupMessage>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreError(error)
                emit(UiState.Error(root.localizedMessage ?: "Failed to load group messages."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    fun uploadGroupAvatar(uri: Uri) {
        viewModelScope.launch {
            storageRepository.uploadUri("group_media/avatars", uri, isAvatar = true).collect { prog ->
                when (prog) {
                    is MediaUploadProgress.Uploading -> _uploadProgress.value = prog.fraction
                    is MediaUploadProgress.Completed -> {
                        _uploadProgress.value = null
                        _uploadedGroupPhotoUrl.value = prog.downloadUrl
                    }
                    is MediaUploadProgress.Failed -> {
                        _uploadProgress.value = null
                        _errorMessage.value = prog.message
                    }
                }
            }
        }
    }

    fun createGroup(
        name: String,
        description: String,
        selectedMemberIds: List<String>,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            groupRepository.createGroup(
                name = name,
                description = description,
                imageUrl = _uploadedGroupPhotoUrl.value,
                memberIds = selectedMemberIds
            ).fold(
                onSuccess = { groupId ->
                    _uploadedGroupPhotoUrl.value = null
                    onCreated(groupId)
                },
                onFailure = { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to create group"
                }
            )
        }
    }

    fun sendGroupMessage(
        group: GroupChat,
        text: String,
        replyTo: GroupMessage? = null
    ) {
        val activeReply = replyTo ?: _replyingTo.value
        _replyingTo.value = null
        val senderName = currentUser.value?.displayName?.takeIf { it.isNotBlank() }
            ?: authRepository.currentUser()?.displayName?.takeIf { it.isNotBlank() }
            ?: "Member"
        val wasTyping = typingControllers[group.id]?.onMessageSent() == true
        viewModelScope.launch {
            if (wasTyping) {
                authRepository.setTypingStatus(isTyping = false, chatId = null)
            }
            groupRepository.sendGroupMessage(
                groupId = group.id,
                memberIds = group.memberIds,
                senderName = senderName,
                type = MessageType.TEXT,
                text = text,
                replyTo = activeReply
            ).onFailure { _errorMessage.value = it.localizedMessage ?: "Failed to send message." }
        }
    }

    fun sendGroupMedia(
        groupId: String,
        groupSnapshot: GroupChat?,
        uri: Uri,
        type: MessageType,
        caption: String = "",
        replyTo: GroupMessage? = null
    ) {
        val activeReply = replyTo ?: _replyingTo.value
        _replyingTo.value = null
        _uploadProgress.value = 0.05f
        _uploadingPreviewUri.value = if (type == MessageType.IMAGE) uri else null
        viewModelScope.launch {
            val targetGroup = groupSnapshot ?: withTimeoutOrNull(4_000L) {
                groupRepository.observeGroup(groupId).filterNotNull().first()
            }
            if (targetGroup == null) {
                _uploadProgress.value = null
                _uploadingPreviewUri.value = null
                _errorMessage.value = "Group details are still loading. Please try sending again."
                return@launch
            }
            val senderName = currentUser.value?.displayName?.takeIf { it.isNotBlank() }
                ?: authRepository.currentUser()?.displayName?.takeIf { it.isNotBlank() }
                ?: "Member"

            storageRepository.uploadUri("group_media/$groupId", uri).collect { prog ->
                when (prog) {
                    is MediaUploadProgress.Uploading -> _uploadProgress.value = prog.fraction
                    is MediaUploadProgress.Completed -> {
                        _uploadProgress.value = null
                        _uploadingPreviewUri.value = null
                        groupRepository.sendGroupMessage(
                            groupId = targetGroup.id,
                            memberIds = targetGroup.memberIds,
                            senderName = senderName,
                            type = type,
                            text = caption,
                            mediaUrl = prog.downloadUrl,
                            mediaName = prog.fileName,
                            mediaSizeBytes = prog.sizeBytes,
                            replyTo = activeReply
                        ).onFailure {
                            _errorMessage.value = it.localizedMessage ?: "Failed to send photo to group."
                        }
                    }
                    is MediaUploadProgress.Failed -> {
                        _uploadProgress.value = null
                        _uploadingPreviewUri.value = null
                        _errorMessage.value = prog.message
                    }
                }
            }
        }
    }

    fun startVoiceRecording() {
        voiceRecorderPlayer.startRecording().onFailure {
            _errorMessage.value = it.localizedMessage ?: "Microphone unavailable."
        }
    }

    fun pauseVoiceRecording() {
        voiceRecorderPlayer.pauseRecording()
    }

    fun resumeVoiceRecording() {
        voiceRecorderPlayer.resumeRecording()
    }

    fun cancelVoiceRecording() {
        voiceRecorderPlayer.cancelRecording()
    }

    fun stopAndSendVoiceRecording(group: GroupChat, replyTo: GroupMessage? = null) {
        val activeReply = replyTo ?: _replyingTo.value
        _replyingTo.value = null
        voiceRecorderPlayer.stopRecording().fold(
            onSuccess = { (file, durationMs) ->
                sendGroupVoiceFile(group, file, durationMs, activeReply)
            },
            onFailure = { err ->
                _errorMessage.value = err.localizedMessage ?: "Voice recording was too short."
            }
        )
    }

    private fun sendGroupVoiceFile(
        group: GroupChat,
        file: File,
        durationMs: Long,
        replyTo: GroupMessage?
    ) {
        val senderName = currentUser.value?.displayName ?: "Member"
        viewModelScope.launch {
            storageRepository.uploadFile("group_media/${group.id}", file, "audio/mp4").collect { prog ->
                when (prog) {
                    is MediaUploadProgress.Uploading -> _uploadProgress.value = prog.fraction
                    is MediaUploadProgress.Completed -> {
                        _uploadProgress.value = null
                        groupRepository.sendGroupMessage(
                            groupId = group.id,
                            memberIds = group.memberIds,
                            senderName = senderName,
                            type = MessageType.VOICE,
                            text = "",
                            mediaUrl = prog.downloadUrl,
                            mediaName = prog.fileName,
                            mediaSizeBytes = prog.sizeBytes,
                            voiceDurationMs = durationMs,
                            replyTo = replyTo
                        ).onFailure {
                            _errorMessage.value = it.localizedMessage ?: "Failed to send group voice message."
                        }
                        file.delete()
                    }
                    is MediaUploadProgress.Failed -> {
                        _uploadProgress.value = null
                        _errorMessage.value = prog.message
                        file.delete()
                    }
                }
            }
        }
    }

    fun toggleVoicePlayback(message: GroupMessage) {
        val url = message.mediaUrl ?: return
        voiceRecorderPlayer.togglePlay(message.id, url)
    }

    fun seekVoicePlayback(message: GroupMessage, fraction: Float) {
        voiceRecorderPlayer.seekTo(message.id, fraction)
    }

    fun cycleVoicePlaybackSpeed() {
        voiceRecorderPlayer.cyclePlaybackSpeed()
    }

    fun clearVoicePlaybackError() {
        voiceRecorderPlayer.clearPlaybackError()
    }

    fun toggleReaction(groupId: String, message: GroupMessage, emoji: String) {
        viewModelScope.launch {
            groupRepository.toggleGroupReaction(groupId, message, emoji).onFailure {
                _errorMessage.value = it.localizedMessage ?: "Failed to update reaction."
            }
        }
    }

    fun deleteGroupMessageForEveryone(groupId: String, message: GroupMessage) {
        viewModelScope.launch {
            val groupName = withTimeoutOrNull(800L) {
                groupRepository.observeGroup(groupId).first()?.name
            }
            groupRepository.deleteGroupMessageForEveryone(
                groupId = groupId,
                messageId = message.id,
                deletedMessage = message,
                groupName = groupName
            ).onFailure {
                _errorMessage.value = it.localizedMessage ?: "Failed to delete message for everyone."
            }
        }
    }

    fun deleteGroupMessageForMe(groupId: String, message: GroupMessage) {
        viewModelScope.launch {
            val groupName = withTimeoutOrNull(800L) {
                groupRepository.observeGroup(groupId).first()?.name
            }
            groupRepository.deleteGroupMessageForMe(
                groupId = groupId,
                messageId = message.id,
                deletedMessage = message,
                groupName = groupName
            ).onFailure {
                _errorMessage.value = it.localizedMessage ?: "Failed to delete message."
            }
        }
    }

    fun markGroupMessagesAsRead(groupId: String, messages: List<GroupMessage>) {
        val readReceiptsEnabled = privateSettings.value?.readReceiptsEnabled ?: true
        val targetIds = DeliveryStatusPolicy.resolveGroupReadReceiptMessageIds(
            messages = messages,
            currentUserId = currentUserId,
            readReceiptsEnabled = readReceiptsEnabled
        )
        if (targetIds.isEmpty()) return
        viewModelScope.launch {
            groupRepository.markGroupMessagesRead(
                groupId = groupId,
                messages = messages,
                readReceiptsEnabled = readReceiptsEnabled
            )
        }
    }

    fun updateGroupInfo(groupId: String, name: String, description: String) {
        viewModelScope.launch {
            groupRepository.updateGroupInfo(groupId, name, description).onFailure {
                _errorMessage.value = it.localizedMessage
            }
        }
    }

    fun addMember(groupId: String, userId: String) {
        viewModelScope.launch {
            groupRepository.addMember(groupId, userId).onFailure { _errorMessage.value = it.localizedMessage }
        }
    }

    fun removeMember(groupId: String, userId: String) {
        viewModelScope.launch {
            groupRepository.removeMember(groupId, userId).onFailure { _errorMessage.value = it.localizedMessage }
        }
    }

    fun toggleAdmin(groupId: String, userId: String, makeAdmin: Boolean) {
        viewModelScope.launch {
            groupRepository.setAdmin(groupId, userId, makeAdmin).onFailure { _errorMessage.value = it.localizedMessage }
        }
    }

    fun leaveGroup(group: GroupChat, onLeft: () -> Unit) {
        viewModelScope.launch {
            groupRepository.leaveGroup(group.id, group.memberIds, group.adminIds).fold(
                onSuccess = { onLeft() },
                onFailure = { _errorMessage.value = it.localizedMessage }
            )
        }
    }

    fun deleteGroup(groupId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            groupRepository.deleteGroup(groupId).fold(
                onSuccess = { onDeleted() },
                onFailure = { _errorMessage.value = it.localizedMessage }
            )
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        typingControllers.values.forEach { it.clearTyping(detached = true) }
        voiceRecorderPlayer.cancelRecording()
        voiceRecorderPlayer.stopPlayback()
    }
}
