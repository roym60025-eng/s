package com.example.calls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.AuthAndUserRepository
import com.example.data.repository.CallRepository
import com.example.domain.model.CallSession
import com.example.domain.model.CallStatus
import com.example.domain.model.CallType
import com.example.domain.model.GroupCallSignal
import com.example.domain.model.GroupChat
import com.example.domain.model.UserProfile
import com.example.security.unwrapFirestoreError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer

class CallsViewModel(
    val currentUserId: String,
    private val authRepository: AuthAndUserRepository,
    private val callRepository: CallRepository,
    private val webRtcCallManager: WebRtcCallManager,
    private val groupCallWebRtcController: GroupCallWebRtcController,
    private val callRingtoneController: CallRingtoneController
) : ViewModel() {

    val isMuted: StateFlow<Boolean> = webRtcCallManager.isMuted
    val isSpeakerOn: StateFlow<Boolean> = webRtcCallManager.isSpeakerOn
    val connectionState: StateFlow<String> = webRtcCallManager.connectionState

    val isGroupMuted: StateFlow<Boolean> = groupCallWebRtcController.isMuted
    val isGroupCameraEnabled: StateFlow<Boolean> = groupCallWebRtcController.isCameraEnabled
    val isGroupSpeakerOn: StateFlow<Boolean> = groupCallWebRtcController.isSpeakerOn
    val groupConnectionState: StateFlow<String> = groupCallWebRtcController.connectionState
    val groupRemoteTrackAvailability: StateFlow<Map<String, Boolean>> = groupCallWebRtcController.remoteTrackAvailability

    val usersMap: StateFlow<Map<String, UserProfile>> = authRepository.observeDiscoverableUsers()
        .map { list -> list.associateBy { it.uid } }
        .catch { unwrapFirestoreError(it); emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private val _callError = MutableStateFlow<String?>(null)
    val callError: StateFlow<String?> = _callError.asStateFlow()

    private val _pendingAutoAcceptCallId = MutableStateFlow<String?>(null)
    val pendingAutoAcceptCallId: StateFlow<String?> = _pendingAutoAcceptCallId.asStateFlow()

    fun requestAutoAccept(callId: String) {
        if (callId.isNotBlank()) {
            _pendingAutoAcceptCallId.value = callId
        }
    }

    fun consumeAutoAccept(callId: String) {
        if (_pendingAutoAcceptCallId.value == callId) {
            _pendingAutoAcceptCallId.value = null
        }
    }

    fun clearCallError() {
        _callError.value = null
    }

    fun observeCall(callId: String): StateFlow<CallSession?> =
        callRepository.observeCall(callId)
            .catch { unwrapFirestoreError(it); emit(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    fun observeActiveGroupCall(groupId: String): StateFlow<CallSession?> =
        callRepository.observeActiveGroupCall(groupId)
            .catch { unwrapFirestoreError(it); emit(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    fun observeGroupSignals(callId: String): StateFlow<List<GroupCallSignal>> =
        callRepository.observeGroupSignals(callId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun startOutgoingCall(
        receiver: UserProfile,
        callType: CallType,
        onCallCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val me = authRepository.getUserProfileOnce(currentUserId)
            callRepository.initiateCall(
                callerName = me?.displayName ?: "Manoj & Sonali User",
                callerPhotoUrl = me?.photoUrl,
                receiverId = receiver.uid,
                receiverName = receiver.displayName,
                receiverPhotoUrl = receiver.photoUrl,
                callType = callType
            ).onSuccess { callId ->
                onCallCreated(callId)
            }.onFailure { err ->
                _callError.value = err.localizedMessage ?: "Failed to start call."
            }
        }
    }

    fun startOrJoinGroupCall(
        group: GroupChat,
        callType: CallType = CallType.VIDEO,
        onCallReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val me = authRepository.getUserProfileOnce(currentUserId)
            callRepository.initiateOrJoinGroupCall(
                groupId = group.id,
                groupName = group.name,
                groupPhotoUrl = group.imageUrl,
                callerName = me?.displayName ?: "Member",
                callerPhotoUrl = me?.photoUrl,
                memberIds = group.memberIds,
                callType = callType
            ).onSuccess { callId ->
                callRingtoneController.stopRinging(callId)
                onCallReady(callId)
            }.onFailure { err ->
                _callError.value = err.localizedMessage ?: "Unable to start group call."
            }
        }
    }

    fun stopIncomingRingtone(callId: String? = null) {
        callRingtoneController.stopRinging(callId)
    }

    fun startIncomingRingtone(callId: String) {
        callRingtoneController.startRinging(callId)
    }

    fun attachLocalRenderer(local: SurfaceViewRenderer) {
        webRtcCallManager.attachLocalRenderer(local)
    }

    fun attachRemoteRenderer(remote: SurfaceViewRenderer) {
        webRtcCallManager.attachRemoteRenderer(remote)
    }

    fun detachLocalRenderer(local: SurfaceViewRenderer?) {
        webRtcCallManager.detachLocalRenderer(local)
    }

    fun detachRemoteRenderer(remote: SurfaceViewRenderer?) {
        webRtcCallManager.detachRemoteRenderer(remote)
    }

    fun detachRenderers(local: SurfaceViewRenderer?, remote: SurfaceViewRenderer?) {
        webRtcCallManager.detachRenderers(local, remote)
    }

    fun attachGroupLocalRenderer(local: SurfaceViewRenderer) {
        groupCallWebRtcController.attachLocalRenderer(local)
    }

    fun detachGroupLocalRenderer(local: SurfaceViewRenderer?) {
        groupCallWebRtcController.detachLocalRenderer(local)
    }

    fun attachGroupPeerRenderer(remoteUid: String, renderer: SurfaceViewRenderer) {
        groupCallWebRtcController.attachPeerRenderer(remoteUid, renderer)
    }

    fun detachGroupPeerRenderer(remoteUid: String, renderer: SurfaceViewRenderer?) {
        groupCallWebRtcController.detachPeerRenderer(remoteUid, renderer)
    }

    fun startWebRtcIfReady(
        session: CallSession,
        hasAudioPermission: Boolean,
        hasCameraPermission: Boolean
    ) {
        if (session.groupCall) {
            val isJoined = currentUserId in session.activeParticipantIds
            if (isJoined || session.callerId == currentUserId) {
                callRingtoneController.stopRinging(session.id)
                val isVideo = session.typeEnum == CallType.VIDEO
                groupCallWebRtcController.startGroupMedia(
                    callId = session.id,
                    myUid = currentUserId,
                    isVideo = isVideo,
                    hasAudioPermission = hasAudioPermission,
                    hasCameraPermission = hasCameraPermission
                )
            }
            return
        }

        val isCaller = session.callerId == currentUserId
        val isVideo = session.typeEnum == CallType.VIDEO
        if (isCaller) {
            webRtcCallManager.startSession(session.id, true, isVideo, hasAudioPermission, hasCameraPermission)
            session.answerSdp?.let { webRtcCallManager.handleRemoteAnswer(it) }
            webRtcCallManager.addRemoteIceCandidates(session.receiverCandidates)
        } else if (session.statusEnum == CallStatus.ACCEPTED) {
            callRingtoneController.stopRinging(session.id)
            webRtcCallManager.startSession(session.id, false, isVideo, hasAudioPermission, hasCameraPermission)
            session.offerSdp?.let { webRtcCallManager.handleRemoteOfferAndCreateAnswer(session.id, it) }
            webRtcCallManager.addRemoteIceCandidates(session.callerCandidates)
        }
    }

    fun syncGroupMesh(
        session: CallSession,
        signals: List<GroupCallSignal>
    ) {
        if (!session.groupCall) return
        if (currentUserId !in session.activeParticipantIds && session.callerId != currentUserId) return
        val activeRemotes = session.activeParticipantIds.filter { it != currentUserId }
        groupCallWebRtcController.syncPeers(
            callId = session.id,
            myUid = currentUserId,
            activeRemoteUids = activeRemotes,
            signals = signals
        )
    }

    fun acceptIncomingCall(
        session: CallSession,
        hasAudioPermission: Boolean,
        hasCameraPermission: Boolean
    ) {
        callRingtoneController.stopRinging(session.id)
        if (session.groupCall) {
            val isVideo = session.typeEnum == CallType.VIDEO
            groupCallWebRtcController.startGroupMedia(
                callId = session.id,
                myUid = currentUserId,
                isVideo = isVideo,
                hasAudioPermission = hasAudioPermission,
                hasCameraPermission = hasCameraPermission
            )
            viewModelScope.launch {
                callRepository.joinGroupCall(session.id)
            }
            return
        }

        val isVideo = session.typeEnum == CallType.VIDEO
        webRtcCallManager.startSession(session.id, false, isVideo, hasAudioPermission, hasCameraPermission)
        val offer = session.offerSdp
        if (!offer.isNullOrBlank()) {
            webRtcCallManager.handleRemoteOfferAndCreateAnswer(session.id, offer)
        } else {
            viewModelScope.launch {
                callRepository.updateCallStatus(session.id, CallStatus.ACCEPTED)
            }
        }
    }

    fun rejectCall(callId: String, isGroupCall: Boolean = false) {
        callRingtoneController.stopRinging(callId)
        webRtcCallManager.endSession()
        groupCallWebRtcController.endSession()
        if (!isGroupCall) {
            viewModelScope.launch {
                callRepository.updateCallStatus(callId, CallStatus.REJECTED)
            }
        }
    }

    fun endCall(callId: String, isGroupCall: Boolean = false) {
        callRingtoneController.stopRinging(callId)
        webRtcCallManager.endSession()
        groupCallWebRtcController.endSession()
        viewModelScope.launch {
            if (isGroupCall) {
                callRepository.leaveGroupCall(callId)
            } else {
                callRepository.updateCallStatus(callId, CallStatus.ENDED)
            }
        }
    }

    fun closeLocalSession() {
        webRtcCallManager.endSession()
        groupCallWebRtcController.endSession()
    }

    fun toggleMute() = webRtcCallManager.toggleMute()
    fun toggleSpeaker() = webRtcCallManager.toggleSpeaker()
    fun switchCamera() = webRtcCallManager.switchCamera()

    fun toggleGroupMute() = groupCallWebRtcController.toggleMute()
    fun toggleGroupCamera() = groupCallWebRtcController.toggleCamera()
    fun toggleGroupSpeaker() = groupCallWebRtcController.toggleSpeaker()
    fun switchGroupCamera() = groupCallWebRtcController.switchCamera()

    override fun onCleared() {
        super.onCleared()
        callRingtoneController.stopRinging()
        webRtcCallManager.endSession()
        groupCallWebRtcController.endSession()
    }
}
