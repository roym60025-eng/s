package com.example.calls

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.util.Log
import com.example.data.repository.CallRepository
import com.example.domain.model.GroupCallSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SoftwareVideoDecoderFactory
import org.webrtc.SoftwareVideoEncoderFactory
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Multi-party WebRTC mesh controller for Group Video & Voice Calls.
 * Shares a single local camera/audio capture pipeline across N peer connections.
 */
class GroupCallWebRtcController(
    private val appContext: Context,
    private val callRepository: CallRepository,
    private val eglBase: EglBase
) {
    private data class PeerEntry(
        val remoteUid: String,
        val pairId: String,
        val isOfferer: Boolean,
        val pc: PeerConnection,
        var offerSent: Boolean = false,
        var answerSent: Boolean = false,
        var sentCandidatesCount: Int = 0,
        val appliedCandidates: MutableSet<String> = mutableSetOf(),
        var remoteVideoTrack: VideoTrack? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val rendererLock = Any()

    private val initializedRenderers: MutableSet<SurfaceViewRenderer> =
        Collections.newSetFromMap(IdentityHashMap())
    private val peerRenderers = mutableMapOf<String, SurfaceViewRenderer>()
    private var localRenderer: SurfaceViewRenderer? = null

    private var factory: PeerConnectionFactory? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var localVideoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private val peers = mutableMapOf<String, PeerEntry>()

    @Volatile
    private var activeCallId: String? = null
    @Volatile
    private var localUid: String? = null
    @Volatile
    private var isVideoSession: Boolean = true
    @Volatile
    private var isEnded: Boolean = true

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isCameraEnabled = MutableStateFlow(true)
    val isCameraEnabled: StateFlow<Boolean> = _isCameraEnabled.asStateFlow()

    private val _isSpeakerOn = MutableStateFlow(true)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _connectionState = MutableStateFlow("Connecting...")
    val connectionState: StateFlow<String> = _connectionState.asStateFlow()

    private val _remoteTrackVersion = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val remoteTrackAvailability: StateFlow<Map<String, Boolean>> = _remoteTrackVersion.asStateFlow()

    private fun isEmulatorDevice(): Boolean {
        val fp = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val hw = Build.HARDWARE.lowercase()
        val product = Build.PRODUCT.lowercase()
        return fp.startsWith("generic") ||
            fp.contains("emulator") ||
            fp.contains("vsoc") ||
            model.contains("emulator") ||
            model.contains("cuttlefish") ||
            model.contains("sdk_gphone") ||
            hw.contains("goldfish") ||
            hw.contains("ranchu") ||
            product.contains("sdk_gphone") ||
            product.contains("vsoc")
    }

    private fun ensureFactory() {
        if (factory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        val useSoftware = isEmulatorDevice()
        val encoderFactory = if (useSoftware) {
            SoftwareVideoEncoderFactory()
        } else {
            DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
        }
        val decoderFactory = if (useSoftware) {
            SoftwareVideoDecoderFactory()
        } else {
            DefaultVideoDecoderFactory(eglBase.eglBaseContext)
        }
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()
    }

    fun startGroupMedia(
        callId: String,
        myUid: String,
        isVideo: Boolean,
        hasAudioPermission: Boolean,
        hasCameraPermission: Boolean
    ) {
        synchronized(lock) {
            if (activeCallId == callId && !isEnded && localUid == myUid) return
            if (!isEnded) {
                endSession()
            }
            activeCallId = callId
            localUid = myUid
            isVideoSession = isVideo
            isEnded = false
            _isMuted.value = false
            _isCameraEnabled.value = isVideo && hasCameraPermission
            _connectionState.value = "In group call"

            try {
                ensureFactory()
                if (hasAudioPermission) {
                    localAudioSource = factory?.createAudioSource(MediaConstraints())
                    localAudioTrack = factory?.createAudioTrack("ARDAMSa_grp", localAudioSource)
                    localAudioTrack?.setEnabled(true)
                }
                if (isVideo && hasCameraPermission) {
                    val capturer = createCameraCapturer()
                    if (capturer != null) {
                        videoCapturer = capturer
                        surfaceTextureHelper = SurfaceTextureHelper.create("GroupCaptureThread", eglBase.eglBaseContext)
                        localVideoSource = factory?.createVideoSource(capturer.isScreencast)
                        capturer.initialize(surfaceTextureHelper, appContext, localVideoSource?.capturerObserver)
                        capturer.startCapture(640, 480, 24)
                        localVideoTrack = factory?.createVideoTrack("ARDAMSv_grp", localVideoSource)
                        localVideoTrack?.setEnabled(true)
                        synchronized(rendererLock) {
                            localRenderer?.takeIf { initializedRenderers.contains(it) }?.let { renderer ->
                                runCatching { localVideoTrack?.addSink(renderer) }
                            }
                        }
                    }
                }
                setSpeakerphone(isVideo)
            } catch (e: Exception) {
                Log.e("GroupWebRTC", "Error initializing group media", e)
            }
        }
    }

    fun syncPeers(
        callId: String,
        myUid: String,
        activeRemoteUids: List<String>,
        signals: List<GroupCallSignal>
    ) {
        synchronized(lock) {
            if (isEnded || activeCallId != callId) return
            val remoteSet = activeRemoteUids.filter { it.isNotBlank() && it != myUid }.toSet()

            // Remove peers who left
            val toRemove = peers.keys.filter { it !in remoteSet }
            toRemove.forEach { uid ->
                peers.remove(uid)?.let { entry ->
                    synchronized(rendererLock) {
                        peerRenderers[uid]?.let { renderer ->
                            runCatching { entry.remoteVideoTrack?.removeSink(renderer) }
                        }
                    }
                    runCatching { entry.pc.close() }
                    runCatching { entry.pc.dispose() }
                }
            }
            if (toRemove.isNotEmpty()) {
                publishTrackAvailability()
            }

            // Add new peers and initiate offers for pairs where myUid < remoteUid
            remoteSet.forEach { remoteUid ->
                val entry = peers.getOrPut(remoteUid) {
                    createPeerEntry(callId, myUid, remoteUid)
                }
                if (entry.isOfferer && !entry.offerSent) {
                    entry.offerSent = true
                    createAndSendOffer(callId, entry)
                }
            }

            // Apply Firestore pairwise signals
            signals.forEach { signal ->
                val remoteUid = signal.participantIds.firstOrNull { it != myUid } ?: return@forEach
                if (remoteUid !in remoteSet) return@forEach
                val entry = peers[remoteUid] ?: return@forEach

                if (signal.callerId == myUid) {
                    val ans = signal.answerSdp
                    if (!ans.isNullOrBlank() && entry.pc.remoteDescription == null) {
                        val desc = SessionDescription(SessionDescription.Type.ANSWER, ans)
                        entry.pc.setRemoteDescription(SimpleSdpObserver(), desc)
                    }
                    addRemoteIceCandidates(entry, signal.receiverCandidates)
                } else {
                    val offer = signal.offerSdp
                    if (!offer.isNullOrBlank() && entry.pc.remoteDescription == null && !entry.answerSent) {
                        entry.answerSent = true
                        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offer)
                        entry.pc.setRemoteDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                if (isEnded || activeCallId != callId) return
                                val constraints = MediaConstraints().apply {
                                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                                }
                                entry.pc.createAnswer(object : SimpleSdpObserver() {
                                    override fun onCreateSuccess(p0: SessionDescription?) {
                                        if (isEnded || activeCallId != callId) return
                                        val ansDesc = p0 ?: return
                                        entry.pc.setLocalDescription(SimpleSdpObserver(), ansDesc)
                                        scope.launch {
                                            callRepository.publishGroupAnswer(
                                                callId = callId,
                                                pairId = entry.pairId,
                                                answerSdp = ansDesc.description
                                            )
                                        }
                                    }
                                }, constraints)
                            }
                        }, remoteDesc)
                    }
                    addRemoteIceCandidates(entry, signal.callerCandidates)
                }
            }
        }
    }

    private fun createPeerEntry(callId: String, myUid: String, remoteUid: String): PeerEntry {
        ensureFactory()
        val pairId = listOf(myUid, remoteUid).sorted().joinToString("__")
        val isOfferer = myUid < remoteUid
        val rtcConfig = PeerConnection.RTCConfiguration(
            listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
            )
        ).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }

        lateinit var createdEntry: PeerEntry
        val pc = factory!!.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (isEnded || activeCallId != callId) return
                val cand = candidate ?: return
                if (createdEntry.sentCandidatesCount >= 180) return
                createdEntry.sentCandidatesCount++
                val serialized = JSONObject().apply {
                    put("sdpMid", cand.sdpMid)
                    put("sdpMLineIndex", cand.sdpMLineIndex)
                    put("sdp", cand.sdp)
                }.toString()
                scope.launch {
                    if (!isEnded && activeCallId == callId) {
                        callRepository.addGroupIceCandidate(
                            callId = callId,
                            pairId = pairId,
                            isOfferer = isOfferer,
                            candidateSerialized = serialized
                        )
                    }
                }
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                if (state == PeerConnection.IceConnectionState.CONNECTED ||
                    state == PeerConnection.IceConnectionState.COMPLETED
                ) {
                    _connectionState.value = "Connected"
                }
            }

            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    synchronized(rendererLock) {
                        if (!isEnded) {
                            createdEntry.remoteVideoTrack = track
                            peerRenderers[remoteUid]?.takeIf { initializedRenderers.contains(it) }?.let { renderer ->
                                runCatching { track.addSink(renderer) }
                            }
                            publishTrackAvailability()
                        }
                    }
                }
            }

            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
        })!!

        localAudioTrack?.let { pc.addTrack(it, listOf("ARDAMS_GRP")) }
        localVideoTrack?.let { pc.addTrack(it, listOf("ARDAMS_GRP")) }

        createdEntry = PeerEntry(
            remoteUid = remoteUid,
            pairId = pairId,
            isOfferer = isOfferer,
            pc = pc
        )
        return createdEntry
    }

    private fun createAndSendOffer(callId: String, entry: PeerEntry) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        entry.pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(p0: SessionDescription?) {
                if (isEnded || activeCallId != callId) return
                val desc = p0 ?: return
                entry.pc.setLocalDescription(SimpleSdpObserver(), desc)
                scope.launch {
                    if (!isEnded && activeCallId == callId) {
                        callRepository.publishGroupOffer(
                            callId = callId,
                            remoteUid = entry.remoteUid,
                            offerSdp = desc.description
                        )
                    }
                }
            }
        }, constraints)
    }

    private fun addRemoteIceCandidates(entry: PeerEntry, candidates: List<String>) {
        candidates.forEach { raw ->
            if (entry.appliedCandidates.add(raw)) {
                runCatching {
                    val json = JSONObject(raw)
                    val cand = IceCandidate(
                        json.getString("sdpMid"),
                        json.getInt("sdpMLineIndex"),
                        json.getString("sdp")
                    )
                    entry.pc.addIceCandidate(cand)
                }
            }
        }
    }

    private fun publishTrackAvailability() {
        _remoteTrackVersion.value = peers.mapValues { it.value.remoteVideoTrack != null }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        synchronized(rendererLock) {
            if (localRenderer !== renderer) {
                localRenderer?.let { prev -> runCatching { localVideoTrack?.removeSink(prev) } }
                localRenderer = renderer
            }
            if (initializedRenderers.add(renderer)) {
                runCatching {
                    renderer.init(eglBase.eglBaseContext, null)
                    renderer.setZOrderMediaOverlay(true)
                    renderer.setMirror(true)
                }
            }
            if (!isEnded) {
                runCatching { localVideoTrack?.addSink(renderer) }
            }
        }
    }

    fun detachLocalRenderer(renderer: SurfaceViewRenderer?) {
        val target = renderer ?: return
        synchronized(rendererLock) {
            runCatching { localVideoTrack?.removeSink(target) }
            if (localRenderer === target) localRenderer = null
            if (initializedRenderers.remove(target)) {
                runCatching { target.release() }
            }
        }
    }

    fun attachPeerRenderer(remoteUid: String, renderer: SurfaceViewRenderer) {
        synchronized(rendererLock) {
            val prev = peerRenderers[remoteUid]
            if (prev != null && prev !== renderer) {
                runCatching { peers[remoteUid]?.remoteVideoTrack?.removeSink(prev) }
            }
            peerRenderers[remoteUid] = renderer
            if (initializedRenderers.add(renderer)) {
                runCatching {
                    renderer.init(eglBase.eglBaseContext, null)
                }
            }
            if (!isEnded) {
                peers[remoteUid]?.remoteVideoTrack?.let { track ->
                    runCatching { track.addSink(renderer) }
                }
            }
        }
    }

    fun detachPeerRenderer(remoteUid: String, renderer: SurfaceViewRenderer?) {
        val target = renderer ?: return
        synchronized(rendererLock) {
            runCatching { peers[remoteUid]?.remoteVideoTrack?.removeSink(target) }
            if (peerRenderers[remoteUid] === target) {
                peerRenderers.remove(remoteUid)
            }
            if (initializedRenderers.remove(target)) {
                runCatching { target.release() }
            }
        }
    }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        localAudioTrack?.setEnabled(!next)
    }

    fun toggleCamera() {
        val next = !_isCameraEnabled.value
        _isCameraEnabled.value = next
        localVideoTrack?.setEnabled(next)
    }

    fun toggleSpeaker() {
        setSpeakerphone(!_isSpeakerOn.value)
    }

    fun switchCamera() {
        videoCapturer?.switchCamera(null)
    }

    private fun setSpeakerphone(enabled: Boolean) {
        _isSpeakerOn.value = enabled
        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            am?.isSpeakerphoneOn = enabled
        }
    }

    fun endSession() {
        synchronized(lock) {
            isEnded = true
            activeCallId = null
            synchronized(rendererLock) {
                localRenderer?.let { renderer ->
                    runCatching { localVideoTrack?.removeSink(renderer) }
                }
                peers.forEach { (uid, entry) ->
                    peerRenderers[uid]?.let { renderer ->
                        runCatching { entry.remoteVideoTrack?.removeSink(renderer) }
                    }
                    entry.remoteVideoTrack = null
                }
                _remoteTrackVersion.value = emptyMap()
            }

            peers.values.forEach { entry ->
                runCatching { entry.pc.close() }
                runCatching { entry.pc.dispose() }
            }
            peers.clear()

            runCatching { videoCapturer?.stopCapture() }
            runCatching { surfaceTextureHelper?.stopListening() }
            runCatching { videoCapturer?.dispose() }
            videoCapturer = null

            runCatching { localVideoTrack?.dispose() }
            localVideoTrack = null
            runCatching { localVideoSource?.dispose() }
            localVideoSource = null

            runCatching { localAudioTrack?.dispose() }
            localAudioTrack = null
            runCatching { localAudioSource?.dispose() }
            localAudioSource = null

            runCatching { surfaceTextureHelper?.dispose() }
            surfaceTextureHelper = null

            _isMuted.value = false
            _isCameraEnabled.value = true
            _connectionState.value = "Ended"
            runCatching {
                val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(appContext)
        val deviceNames = enumerator.deviceNames
        deviceNames.firstOrNull { enumerator.isFrontFacing(it) }?.let { front ->
            enumerator.createCapturer(front, null)?.let { return it }
        }
        deviceNames.firstOrNull { !enumerator.isFrontFacing(it) }?.let { back ->
            enumerator.createCapturer(back, null)?.let { return it }
        }
        return null
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(p0: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(p0: String?) {}
        override fun onSetFailure(p0: String?) {}
    }
}
